package com.sameerasw.essentials

import android.app.*
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.app.AppOpsManager
import android.content.*
import android.content.pm.PackageManager
import android.os.*
import android.provider.Settings
import android.util.Log
import android.widget.Toast

class SessionService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val policy = SessionPolicy()
    private lateinit var store: ShutUpStore
    private var running = false
    private var queryCount = 0
    // Foreground app tracked across polls, so each poll reads only new usage events.
    private var foreground: String? = null
    private var foregroundTime = Long.MIN_VALUE
    private var queriedUntil = 0L
    private var pendingLaunch: Runnable? = null
    companion object {
        fun begin(context: Context, packageName: String) {
            context.startForegroundService(Intent(context, SessionService::class.java).putExtra("target", packageName))
        }
        fun rehearse(context: Context, packageName: String) {
            context.startForegroundService(Intent(context, SessionService::class.java).setAction("rehearse").putExtra("target", packageName))
        }
        fun restore(context: Context) {
            context.startForegroundService(Intent(context, SessionService::class.java).setAction("restore"))
        }
        fun hasUsageAccess(context: Context): Boolean =
            (context.getSystemService(APP_OPS_SERVICE) as AppOpsManager).checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), context.packageName
            ) == AppOpsManager.MODE_ALLOWED
    }
    override fun onCreate() { super.onCreate(); store = ShutUpStore(this) }
    override fun onBind(intent: Intent?) = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startNotification()
        try {
            if (intent?.action == "restore") {
                pendingLaunch?.let(handler::removeCallbacks)
                pendingLaunch = null
                if (store.rehearsalToken() != null) store.testResult("CANCELLED: manual restoration")
                restoreSettings(); stopSelf(); return START_NOT_STICKY
            }
            val target = intent?.getStringExtra("target")
            if (target != null && store.rehearsalToken() != null) {
                Toast.makeText(this, "Wait for the rehearsal to finish", Toast.LENGTH_LONG).show()
                return START_STICKY
            }
            if (target != null && intent.action == "rehearse" && store.snapshot().isNotEmpty()) {
                Toast.makeText(this, "Restore the active session before rehearsing", Toast.LENGTH_LONG).show()
                return START_STICKY
            }
            if (target != null) prepareAndLaunch(target, intent.action == "rehearse")
            if (store.rehearsalToken() != null) return START_STICKY
            if (store.snapshot().isEmpty()) { stopSelf(); return START_NOT_STICKY }
            if (!running) { running = true; handler.postDelayed(poll, 1000) }
        } catch (e: Exception) {
            Log.e("ShutUpSession", "Session failed", e)
            Toast.makeText(this, e.message ?: "Unable to start protection", Toast.LENGTH_LONG).show()
            // The durable journal is kept if rollback cannot complete.
            runCatching { restoreSettings() }.onFailure { Log.e("ShutUpSession", "Rollback pending", it) }
            stopSelf()
        }
        return START_STICKY
    }
    private fun prepareAndLaunch(target: String, rehearsal: Boolean = false) {
        var armedToken: String? = null
        pendingLaunch?.let(handler::removeCallbacks)
        pendingLaunch = null
        policy.shouldRestore(false, SystemClock.elapsedRealtime())
        check(checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED) {
            "Grant Write Secure Settings via ADB first"
        }
        check(hasUsageAccess(this)) { "Grant Usage Access first" }
        val config = store.configs().singleOrNull { it.packageName == target && it.isEnabled }
            ?: error("No enabled rule for $target")
        check(!config.disableUsbDebugging && !config.disableWirelessDebugging) {
            "This build preserves ADB; turn off USB/wireless disabling in the rule"
        }
        val launch = packageManager.getLaunchIntentForPackage(target) ?: error("App is not installed")
        val desired = linkedMapOf<String, String>()
        if (config.disableDevOptions) desired["global:development_settings_enabled"] = "0"
        if (config.disableAccessibility) {
            desired["secure:enabled_accessibility_services"] = ""
            desired["secure:accessibility_enabled"] = "0"
        }
        check(desired.isNotEmpty()) { "Select a setting to disable" }
        if (rehearsal) {
            check(store.snapshot().isEmpty()) { "Restore the active session before rehearsing" }
            check(RehearsalRecovery.canSchedule(this)) { "Allow exact alarms before a rehearsal" }
            check(getSystemService(NotificationManager::class.java).areNotificationsEnabled()) { "Enable session notifications before rehearsing" }
        }
        check(RehearsalRecovery.canSchedule(this)) { "Allow exact alarms for independent recovery" }
        check(android.os.Build.VERSION.SDK_INT < 33 || checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) { "Allow session notifications for recovery controls" }
        check(getSystemService(NotificationManager::class.java).areNotificationsEnabled()) { "Enable session notifications" }
        val candidates = desired.keys.associateWith { read(it) ?: error("Cannot read $it") }
        val original = SnapshotPlan.merge(store.snapshot(), candidates)
        // Write-ahead journal: process death after this point still leaves recovery data.
        store.saveSnapshot(original, target)
        val sessionTransport = listOf("global:adb_enabled", "global:adb_wifi_enabled").associateWith {
            read(it) ?: error("Cannot back up debugging state")
        }
        store.saveSessionTransport(sessionTransport)
        if (!rehearsal) SessionDeadlineReceiver.arm(this)
        if (rehearsal) {
            val token = java.util.UUID.randomUUID().toString()
            armedToken = token
            val transport = listOf("global:adb_enabled", "global:adb_wifi_enabled").associateWith {
                read(it) ?: error("Cannot back up debugging state")
            }
            store.armRehearsal(token, transport)
            RehearsalRecovery.arm(this, token)
        }
        desired.forEach { (key, value) -> write(key, value); check(read(key) == value) { "Failed to apply $key" } }
        if (rehearsal) {
            store.markRehearsalApplied()
            handler.postDelayed({ if (RecoveryIdentity.matches(store.rehearsalToken(), armedToken)) {
                runCatching { SettingsRecovery.restore(this, "handler-fallback"); stopSelf() }.onFailure { Log.e("ShutUpSession", "Rehearsal recovery pending", it) }
            } }, 15_000)
            return
        }
        Log.i("ShutUpSession", "Prepared target=$target; launch after settings verification")
        // Service has been started from a visible activity. The delay allows settings observers to settle.
        val launchTask = Runnable {
            pendingLaunch = null
            try { startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (e: Exception) { Log.e("ShutUpSession", "Launch failed", e); runCatching { restoreSettings() }; stopSelf() }
        }
        pendingLaunch = launchTask
        handler.postDelayed(launchTask, 800)
    }
    private val poll = object : Runnable {
        override fun run() {
            if (!running) return
            try {
                val now = System.currentTimeMillis()
                // First poll looks back one hour; later polls overlap 5 s to catch late-delivered events.
                val from = if (queriedUntil == 0L) now - 3_600_000 else queriedUntil - 5_000
                val events = (getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager).queryEvents(from, now)
                queriedUntil = now
                var count = 0
                val event = UsageEvents.Event()
                while (events != null && events.hasNextEvent()) {
                    events.getNextEvent(event); count++
                    if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp >= foregroundTime) {
                        foregroundTime = event.timeStamp; foreground = event.packageName
                    }
                }
                val home = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
                val locked = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
                if (++queryCount % 4 == 0) Log.d("ShutUpSession", "events=$count foreground=$foreground home=$home locked=$locked target=${store.target()}")
                if (policy.shouldRestore(!locked && home != null && foreground == home, SystemClock.elapsedRealtime())) {
                    restoreSettings(); stopSelf(); return
                }
            } catch (e: Exception) { Log.e("ShutUpSession", "Polling/restore failed; journal retained", e) }
            handler.postDelayed(this, 500)
        }
    }
    private fun read(key: String): String? = SettingsRecovery.read(this, key)
    private fun write(key: String, value: String) = SettingsRecovery.write(this, key, value)
    private fun restoreSettings() {
        SettingsRecovery.restore(this)
        SessionDeadlineReceiver.cancel(this)
    }
    private fun startNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("shutup_session", "Shut-Up session", NotificationManager.IMPORTANCE_LOW))
        val restore = PendingIntent.getService(this, 0, Intent(this, SessionService::class.java).setAction("restore"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "shutup_session").setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Shut-Up session active").setContentText("HOME for 5 seconds to restore; maximum session 30 minutes")
            .addAction(Notification.Action.Builder(null, "Restore now", restore).build()).setOngoing(true).build()
        startForeground(41, notification)
    }
    override fun onDestroy() { running = false; handler.removeCallbacksAndMessages(null); super.onDestroy() }
}

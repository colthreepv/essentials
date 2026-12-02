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
    private var pendingLaunch: Runnable? = null
    companion object {
        fun begin(context: Context, packageName: String) {
            context.startForegroundService(Intent(context, SessionService::class.java).putExtra("target", packageName))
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
                restoreSettings(); stopSelf(); return START_NOT_STICKY
            }
            val target = intent?.getStringExtra("target")
            if (target != null) prepareAndLaunch(target)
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
    private fun prepareAndLaunch(target: String) {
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
        val original = store.snapshot().toMutableMap()
        check(original.keys.all { it in setOf("global:development_settings_enabled", "secure:enabled_accessibility_services", "secure:accessibility_enabled") }) {
            "Legacy recovery snapshot found; review it before starting"
        }
        desired.keys.forEach { key -> if (!original.containsKey(key)) original[key] = read(key) ?: error("Cannot read $key") }
        // Write-ahead journal: process death after this point still leaves recovery data.
        store.saveSnapshot(original, target)
        desired.forEach { (key, value) -> write(key, value); check(read(key) == value) { "Failed to apply $key" } }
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
                val events = (getSystemService(USAGE_STATS_SERVICE) as UsageStatsManager).queryEvents(now - 3_600_000, now)
                var lastPackage: String? = null
                var lastTime = Long.MIN_VALUE
                var count = 0
                val event = UsageEvents.Event()
                while (events != null && events.hasNextEvent()) {
                    events.getNextEvent(event); count++
                    if (event.eventType == UsageEvents.Event.ACTIVITY_RESUMED && event.timeStamp >= lastTime) {
                        lastTime = event.timeStamp; lastPackage = event.packageName
                    }
                }
                val home = packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)?.activityInfo?.packageName
                val locked = (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
                if (++queryCount % 4 == 0) Log.d("ShutUpSession", "events=$count foreground=$lastPackage home=$home locked=$locked target=${store.target()}")
                if (policy.shouldRestore(!locked && home != null && lastPackage == home, SystemClock.elapsedRealtime())) {
                    restoreSettings(); stopSelf(); return
                }
            } catch (e: Exception) { Log.e("ShutUpSession", "Polling/restore failed; journal retained", e) }
            handler.postDelayed(this, 500)
        }
    }
    private fun read(key: String): String? {
        val (table, name) = key.split(":", limit = 2)
        return when (table) {
            "global" -> Settings.Global.getString(contentResolver, name)
            "secure" -> Settings.Secure.getString(contentResolver, name)
            else -> error("Unsupported journal table $table")
        }
    }
    private fun write(key: String, value: String) {
        val (table, name) = key.split(":", limit = 2)
        check(when (table) {
            "global" -> Settings.Global.putString(contentResolver, name, value)
            "secure" -> Settings.Secure.putString(contentResolver, name, value)
            else -> error("Unsupported journal table $table")
        }) { "Cannot write $key" }
    }
    private fun restoreSettings() {
        // Only restore keys owned by this minimal build. Leave unknown legacy keys journaled.
        val backup = store.snapshot()
        check(backup.keys.all { it in setOf("global:development_settings_enabled", "secure:enabled_accessibility_services", "secure:accessibility_enabled") }) {
            "Legacy recovery snapshot found; review it before restoring"
        }
        backup.forEach { (key, value) -> write(key, value); check(read(key) == value) { "Restore verification failed: $key" } }
        store.clearSnapshot()
        Log.i("ShutUpSession", "Restored original settings")
    }
    private fun startNotification() {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel("shutup_session", "Shut-Up session", NotificationManager.IMPORTANCE_LOW))
        val restore = PendingIntent.getService(this, 0, Intent(this, SessionService::class.java).setAction("restore"), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = Notification.Builder(this, "shutup_session").setSmallIcon(android.R.drawable.ic_lock_lock)
            .setContentTitle("Shut-Up session active").setContentText("Return HOME for 5 seconds to restore settings")
            .addAction(Notification.Action.Builder(null, "Restore now", restore).build()).setOngoing(true).build()
        startForeground(41, notification)
    }
    override fun onDestroy() { running = false; handler.removeCallbacksAndMessages(null); super.onDestroy() }
}

package com.sameerasw.essentials

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.AppOpsManager
import android.app.NotificationManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class DiagnosticsActivity : Activity() {
    private lateinit var content: LinearLayout
    private val store by lazy { ShutUpStore(this) }
    private val shizuku = ShizukuDiagnostics { runOnUiThread { if (!isFinishing) render() } }
    private val handler = Handler(Looper.getMainLooper())
    private var resultView: TextView? = null
    private val refreshResult = object : Runnable {
        override fun run() {
            resultView?.text = "Last rehearsal (HISTORICAL, settings-only): " + runCatching { store.lastTestResult() }.getOrDefault("unavailable")
            handler.postDelayed(this, 1000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        setContentView(ScrollView(this).apply { addView(content); applySystemBarInsets() })
        shizuku.register()
    }
    override fun onResume() { super.onResume(); render(); handler.post(refreshResult) }
    override fun onPause() { handler.removeCallbacks(refreshResult); super.onPause() }
    override fun onDestroy() { shizuku.unregister(); super.onDestroy() }

    private fun render() {
        content.removeAllViews()
        line("Diagnostics", 24f)
        line("Read-only checks. A granted permission does not guarantee the device will permit every operation.")
        checkLine("Write secure settings") { if (secure()) "granted" else "not granted" }
        checkLine("Usage access") { if (usageAccess()) "granted" else "not granted" }
        checkLine("Battery optimization") {
            if (batteryExempt()) "exempt" else "optimized; HOME restore can stall until the 30-minute deadline"
        }
        button("Open battery optimization list") { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
        checkLine("Recent usage feed (last hour)") { usageFeed() }
        button("Open usage access settings") { open(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        checkLine("App notifications") { if (notifications()) "enabled" else "disabled or permission not granted" }
        line("Notifications are only for the session in this app; no notification listener or access to other apps notifications is required.")
        button("Open app notification settings") {
            open(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
        }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            button("Request notification permission") { requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1043) }
        }
        checkLine("Developer options") { global(Settings.Global.DEVELOPMENT_SETTINGS_ENABLED) }
        checkLine("USB debugging") { global(Settings.Global.ADB_ENABLED) }
        checkLine("Wireless debugging") { global("adb_wifi_enabled") }
        line("Accessibility snapshot", 18f)
        checkLine("Last Bitwarden repair") { AccessibilityRepair.lastResult(this) }
        line("Runtime list is an AOSP runtime/bound proxy; it does not prove autofill works. Package state may be unavailable due to visibility.")
        val accessibility = AccessibilityHealth.read(this)
        line("Accessibility enabled (setting): ${accessibility.enabled}")
        for (row in accessibility.rows) {
            line("${row.component}\n  configured: ${row.configured} / reported at runtime: ${row.runtime} / package stopped: ${row.stopped}")
        }
        checkLine("Pending recovery journal") { if (store.snapshot().isEmpty()) "none" else "present — restore before testing" }
        resultView = TextView(this).apply { text = "Last rehearsal (HISTORICAL, settings-only): ${runCatching { store.lastTestResult() }.getOrDefault("unavailable")}" }
        content.addView(resultView)
        checkLine("Exact alarm") { if (RehearsalRecovery.canSchedule(this)) "available" else "not available" }
        if (Build.VERSION.SDK_INT >= 31) button("Open exact alarm settings") {
            open(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
        }
        line(shizuku.status())
        button("Request Shizuku permission") { shizuku.request()?.let { toast(it) } }
        button("Refresh diagnostics") { render() }
        line("10-second rehearsal", 18f)
        line("A rehearsal changes the selected settings and schedules a restore. It does not launch the app.")
        val configs = store.configs()
        if (configs.isEmpty()) line("Add an app on the main screen to rehearse its rule.")
        for (config in configs) {
            val pkg = config.packageName
            val label = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
            } catch (_: PackageManager.NameNotFoundException) { pkg }
            val problem = readiness(config)
            if (problem != null) line("$label: $problem")
            val b = Button(this).apply {
                text = "Test $label for 10 seconds"
                isEnabled = problem == null
                setOnClickListener { confirm(pkg, label) }
            }
            content.addView(b)
        }
    }

    private fun readiness(config: ProtectedApp?): String? = try {
        when {
            !secure() -> "grant Write Secure Settings first"
            !usageAccess() -> "grant usage access first"
            !notifications() -> "enable app notifications first"
            store.snapshot().isNotEmpty() -> "a recovery journal is pending"
            !RehearsalRecovery.canSchedule(this) -> "allow exact alarms first"
            config == null || !config.isEnabled -> "enable its rule first"
            config.disableUsbDebugging || config.disableWirelessDebugging -> "clear USB/wireless disabling first"
            !config.disableDevOptions && !config.disableAccessibility -> "select a setting first"
            else -> null
        }
    } catch (e: Exception) { "check unavailable (${e.javaClass.simpleName})" }

    private fun confirm(pkg: String, label: String) {
        AlertDialog.Builder(this).setTitle("Test $label?")
            .setMessage("This will actually change the settings selected in this rule for 10 seconds, then attempt to restore them. Some devices may also change USB or wireless debugging when developer options are disabled, potentially disconnecting ADB. Continue?")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Start test") { _, _ ->
                val problem = try { readiness(store.configs().firstOrNull { it.packageName == pkg }) }
                    catch (e: Exception) { "check unavailable (${e.javaClass.simpleName})" }
                if (problem != null) { toast(problem); render() }
                else try { SessionService.rehearse(this, pkg); toast("Rehearsal requested"); render() }
                catch (e: Exception) { toast("Could not start rehearsal: ${e.javaClass.simpleName}") }
            }.show()
    }

    private fun secure() = checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
    private fun batteryExempt() = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
    @Suppress("DEPRECATION")
    private fun usageAccess() = getSystemService(AppOpsManager::class.java).checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
    private fun notifications() = (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) && getSystemService(NotificationManager::class.java).areNotificationsEnabled()
    private fun global(key: String) = Settings.Global.getString(contentResolver, key) ?: "unavailable"
    private fun usageFeed(): String {
        if (!usageAccess()) return "unavailable without usage access"
        val now = System.currentTimeMillis()
        val events = getSystemService(UsageStatsManager::class.java).queryEvents(now - 3_600_000, now) ?: return "unavailable"
        val event = UsageEvents.Event()
        var count = 0
        var latest: String? = null
        var latestTime = Long.MIN_VALUE
        while (events.hasNextEvent()) {
            events.getNextEvent(event); count++
            if (event.timeStamp >= latestTime && event.packageName != null) { latestTime = event.timeStamp; latest = event.packageName }
        }
        return if (count == 0) "0 events; feed not yet confirmed" else "$count events; latest package: $latest"
    }
    private fun checkLine(label: String, read: () -> String) {
        val value = try { read() } catch (e: Exception) { "unavailable (${e.javaClass.simpleName})" }
        line("$label: $value")
    }
    private fun line(value: String, size: Float = 14f) { content.addView(TextView(this).apply { text = value; textSize = size }) }
    private fun button(label: String, action: () -> Unit) { content.addView(Button(this).apply { text = label; setOnClickListener { action() } }) }
    private fun toast(message: String) { Toast.makeText(this, message, Toast.LENGTH_LONG).show() }
    private fun open(intent: Intent) { try { startActivity(intent) } catch (e: Exception) { toast("Settings unavailable: ${e.javaClass.simpleName}") } }
}


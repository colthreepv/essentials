package com.sameerasw.essentials

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private val apps = listOf("th.co.truemoney.wallet" to "TrueMoney", "com.shopee.th" to "Shopee")
    private lateinit var content: LinearLayout
    private val store by lazy { ShutUpStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        setContentView(ScrollView(this).apply { addView(content) })
    }

    override fun onResume() {
        super.onResume()
        render()

    }

    private fun render() {
        content.removeAllViews()
        text("Shut-Up!", 24f)
        text("Session limit: 30 minutes. Requires notifications and exact alarms. Settings restore after a continuous 5-second HOME visit, the deadline, or a reboot.")
        val secure = checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED
        text("Write secure settings: ${if (secure) "granted" else "not granted"}")
        if (!secure) text("Grant with: adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS")
        val ops = getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val usage = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
        text("Usage access: ${if (usage) "granted" else "not granted"}")
        val batteryExempt = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        text("Battery optimization: ${if (batteryExempt) "exempt" else "optimized — HOME restore may stall; exempt this app in Diagnostics"}")
        button("Open usage access settings") {
            try { startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
            catch (_: Exception) { toast("Unable to open usage access settings") }
        }
        button("Diagnostics and rehearsal") { startActivity(Intent(this, DiagnosticsActivity::class.java)) }
        button("Refresh shortcuts") { publishShortcuts(); render() }
        shortcutAudit()
        button("Restore now") { SessionService.restore(this) }
        val saved = store.configs().associateBy { it.packageName }
        for ((pkg, fallback) in apps) {
            var config = saved[pkg] ?: ProtectedApp(pkg, isEnabled = false)
            text("\n${appLabel(pkg, fallback)} ($pkg)", 18f)
            fun toggle(label: String, checked: Boolean, update: (Boolean) -> ProtectedApp) {
                content.addView(Switch(this).apply {
                    text = label
                    isChecked = checked
                    setOnCheckedChangeListener { _, value ->
                        config = update(value)
                        store.saveConfig(config)
                    }
                })
            }
            toggle("Enabled", config.isEnabled) { config.copy(isEnabled = it) }
            toggle("Disable developer options", config.disableDevOptions) { config.copy(disableDevOptions = it) }
            toggle("Disable accessibility", config.disableAccessibility) { config.copy(disableAccessibility = it) }
            if (config.disableUsbDebugging || config.disableWirelessDebugging) {
                text("This rule disables USB or wireless debugging and cannot start until cleared.")
                button("Clear USB/wireless disabling") {
                    config = config.copy(disableUsbDebugging = false, disableWirelessDebugging = false)
                    store.saveConfig(config)
                    render()
                }
            }
            button("Pin shortcut") { pinShortcut(pkg, fallback) }
        }
    }

    private fun shortcutAudit() {
        text("Pinned shortcut audit", 18f)
        text("Use the Essentials shortcut to start protection. The direct app icon opens the app without protection. Launcher positions and other apps’ icons are not visible here.")
        try {
            val pinned = getSystemService(ShortcutManager::class.java).pinnedShortcuts
            for ((pkg, label) in apps) {
                val shortcut = pinned.firstOrNull { it.id == pkg }
                val intent = shortcut?.intent
                val correct = intent?.component?.packageName == packageName &&
                    intent.component?.className == ShutUpShortcutActivity::class.java.name &&
                    intent.getStringExtra("package_name") == pkg
                text("$label: " + when {
                    shortcut == null -> "no pinned Essentials shortcut found"
                    correct -> "pinned route targets protection"
                    else -> "pinned route differs; refresh shortcuts"
                })
            }
        } catch (e: Exception) { text("Shortcut audit unavailable: ${e.javaClass.simpleName}") }
    }
    private fun shortcut(pkg: String, fallback: String): ShortcutInfo {
        val label = appLabel(pkg, fallback)
        val drawable = try { packageManager.getApplicationIcon(pkg) } catch (_: PackageManager.NameNotFoundException) { getDrawable(android.R.drawable.sym_def_app_icon)!! }
        val size = (48 * resources.displayMetrics.density).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(Canvas(bitmap))
        val intent = Intent(this, ShutUpShortcutActivity::class.java)
            .setAction(Intent.ACTION_VIEW).putExtra("package_name", pkg)
        return ShortcutInfo.Builder(this, pkg).setShortLabel(label).setIcon(Icon.createWithBitmap(bitmap)).setIntent(intent).build()
    }

    private fun publishShortcuts() {
        val manager = getSystemService(ShortcutManager::class.java)
        try {
            val shortcuts = apps.map { (pkg, label) -> shortcut(pkg, label) }
            manager.dynamicShortcuts = shortcuts
            manager.updateShortcuts(shortcuts)
        } catch (_: RuntimeException) {
            toast("Could not update shortcuts")
        }
    }

    private fun pinShortcut(pkg: String, label: String) {
        val manager = getSystemService(ShortcutManager::class.java)
        if (!manager.isRequestPinShortcutSupported) {
            toast("Your launcher does not support pinned shortcuts")
            return
        }
        try {
            if (!manager.requestPinShortcut(shortcut(pkg, label), null)) toast("Could not request shortcut")
        } catch (_: RuntimeException) { toast("Could not request shortcut") }
    }

    private fun appLabel(pkg: String, fallback: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
    } catch (_: PackageManager.NameNotFoundException) { fallback }

    private fun text(value: String, size: Float = 14f) {
        content.addView(TextView(this).apply { text = value; textSize = size })
    }
    private fun button(label: String, action: () -> Unit) {
        content.addView(Button(this).apply { text = label; setOnClickListener { action() } },
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
}

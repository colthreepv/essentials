package com.sameerasw.essentials

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.app.AlertDialog
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.PowerManager
import android.os.Process
import android.net.Uri
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {
    private lateinit var content: LinearLayout
    private val store by lazy { ShutUpStore(this) }
    private var appPicker: AlertDialog? = null
    private var appLoader: Thread? = null
    private var restorePicker = false
    private var pickerSearch = ""
    private var pickerPackage = ""
    private var repairOnResume = false
    private var repairStatus: TextView? = null

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("app_picker_open", appPicker?.isShowing == true)
        outState.putString("app_picker_search", pickerSearch)
        outState.putString("app_picker_package", pickerPackage)
        outState.putBoolean("repair_on_resume", repairOnResume)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        appLoader?.interrupt()
        appPicker?.dismiss()
        appPicker = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        setContentView(ScrollView(this).apply { addView(content); applySystemBarInsets() })
        restorePicker = savedInstanceState?.getBoolean("app_picker_open") == true
        pickerSearch = savedInstanceState?.getString("app_picker_search") ?: ""
        pickerPackage = savedInstanceState?.getString("app_picker_package") ?: ""
        repairOnResume = savedInstanceState?.getBoolean("repair_on_resume") == true
    }

    override fun onResume() {
        super.onResume()
        render()
        if (repairOnResume) {
            repairOnResume = false
            requestBitwardenRepair(fromTap = false)
        }
        if (restorePicker) { restorePicker = false; showAppPicker() }
    }

    private fun render() {
        content.removeAllViews()
        text("Shut-Up!", 24f)
        button("Ripristina Bitwarden") { requestBitwardenRepair(fromTap = true) }
        repairStatus = TextView(this).apply { text = AccessibilityRepair.lastResult(this@MainActivity) }
        content.addView(repairStatus)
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
        val configs = store.configs()
        shortcutAudit(configs)
        button("Restore now") { SessionService.restore(this) }
        text("Protected apps", 18f)
        button("Add app") { showAppPicker() }
        if (configs.isEmpty()) text("No protected apps yet. Add an app to create a rule.")
        for (savedConfig in configs) {
            var config = savedConfig
            val pkg = config.packageName
            text("\n${appLabel(pkg, pkg)} ($pkg)", 18f)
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
            button("Pin shortcut") { pinShortcut(pkg) }
            button("Remove app") { confirmRemoval(pkg) }
        }
    }

    private fun shortcutAudit(configs: List<ProtectedApp>) {
        text("Pinned shortcut audit", 18f)
        text("Use the Essentials shortcut to start protection. The direct app icon opens the app without protection. Launcher positions and other apps’ icons are not visible here.")
        try {
            val pinned = getSystemService(ShortcutManager::class.java).pinnedShortcuts
            if (configs.isEmpty()) text("No configured apps to audit.")
            for (config in configs) {
                val pkg = config.packageName
                val label = appLabel(pkg, pkg)
                val shortcut = pinned.firstOrNull { it.id == pkg }
                val intent = shortcut?.intent
                val correct = intent?.component?.packageName == packageName &&
                    intent.component?.className == ShutUpShortcutActivity::class.java.name &&
                    intent.getStringExtra("package_name") == pkg
                text("$label: " + when {
                    shortcut == null -> "no pinned Essentials shortcut found"
                    !shortcut.isEnabled -> "pinned shortcut disabled; refresh shortcuts"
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
            val configs = store.configs()
            val ids = configs.map { it.packageName }.toSet()
            val pinned = manager.pinnedShortcuts
            val obsolete = pinned.filter {
                it.id !in ids && it.intent?.component?.className == ShutUpShortcutActivity::class.java.name
            }.map { it.id }
            if (obsolete.isNotEmpty()) manager.disableShortcuts(obsolete, "App rule removed")
            val configuredPinned = pinned.filter { it.id in ids }.map { it.id }
            if (configuredPinned.isNotEmpty()) {
                manager.enableShortcuts(configuredPinned)
                if (!manager.updateShortcuts(configuredPinned.map { shortcut(it, it) })) {
                    toast("Could not refresh pinned shortcuts")
                    return
                }
            }
            val dynamic = configs.filter { it.isEnabled && canLaunch(it.packageName) }
                .take(manager.maxShortcutCountPerActivity)
                .map { shortcut(it.packageName, it.packageName) }
            if (!manager.setDynamicShortcuts(dynamic)) {
                toast("Pinned shortcuts refreshed; dynamic shortcuts could not be updated")
                return
            }
            toast("Shortcuts refreshed (${dynamic.size} dynamic, ${configuredPinned.size} pinned)")
        } catch (_: RuntimeException) {
            toast("Could not update shortcuts")
        }
    }

    private fun pinShortcut(pkg: String) {
        if (!canLaunch(pkg)) { toast("App is unavailable or has no launcher activity"); return }
        val manager = getSystemService(ShortcutManager::class.java)
        if (!manager.isRequestPinShortcutSupported) {
            toast("Your launcher does not support pinned shortcuts")
            return
        }
        try {
            if (manager.pinnedShortcuts.any { it.id == pkg }) manager.enableShortcuts(listOf(pkg))
            val callback = PendingIntent.getBroadcast(this, 0,
                Intent(this, ShortcutPinnedReceiver::class.java)
                    .setData(Uri.parse("essentials://shortcut/$pkg")).putExtra("package_name", pkg),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            if (manager.requestPinShortcut(shortcut(pkg, pkg), callback.intentSender)) toast("Shortcut request sent to launcher")
            else toast("Could not request shortcut")
        } catch (_: RuntimeException) { toast("Could not request shortcut") }
    }

    private fun confirmRemoval(pkg: String) {
        AlertDialog.Builder(this)
            .setTitle("Remove ${appLabel(pkg, pkg)}?")
            .setMessage("Remove the protection rule for $pkg? An active session can still restore its settings.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Remove") { _, _ ->
                try {
                    store.removeConfig(pkg)
                    try {
                        val manager = getSystemService(ShortcutManager::class.java)
                        manager.disableShortcuts(listOf(pkg), "App rule removed")
                    } catch (_: RuntimeException) { toast("Rule removed; shortcut could not be disabled") }
                    render()
                } catch (_: RuntimeException) { toast("Could not remove app rule") }
            }.show()
    }

    private fun addApp(packageName: String): Boolean {
        val pkg = packageName.trim()
        if (!pkg.matches(Regex("[A-Za-z_][A-Za-z0-9_]*(\\.[A-Za-z_][A-Za-z0-9_]*)+"))) {
            toast("Enter a valid package name")
            return false
        }
        if (store.configs().any { it.packageName == pkg }) {
            toast("This app already has a rule")
            return false
        }
        return try {
            store.saveConfig(ProtectedApp(pkg, isEnabled = true, disableDevOptions = true,
                disableAccessibility = false, disableUsbDebugging = false, disableWirelessDebugging = false))
            try {
                val manager = getSystemService(ShortcutManager::class.java)
                if (manager.pinnedShortcuts.any { it.id == pkg && !it.isEnabled }) {
                    manager.enableShortcuts(listOf(pkg))
                }
                toast("App added")
            } catch (_: RuntimeException) {
                toast("App added; refresh shortcuts to re-enable its pinned shortcut")
            }
            render()
            true
        } catch (_: RuntimeException) {
            toast("Could not save app rule")
            false
        }
    }

    private fun showAppPicker() {
        if (appPicker?.isShowing == true) return
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val padding = (16 * resources.displayMetrics.density).toInt()
            setPadding(padding, padding, padding, padding)
        }
        val search = EditText(this).apply { hint = "Search installed apps"; setSingleLine(); setText(pickerSearch) }
        val manual = EditText(this).apply { hint = "Package name, e.g. com.example.app"; setSingleLine(); setText(pickerPackage) }
        fun trackInput(view: EditText, update: (String) -> Unit) {
            view.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { update(s.toString()) }
                override fun afterTextChanged(s: Editable?) {}
            })
        }
        trackInput(search) { pickerSearch = it }
        trackInput(manual) { pickerPackage = it }
        val results = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply { addView(results) }
        layout.addView(search)
        layout.addView(manual)
        val add = Button(this).apply { text = "Add package" }
        layout.addView(add)
        layout.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            (300 * resources.displayMetrics.density).toInt()))
        val dialog = AlertDialog.Builder(this).setTitle("Add protected app").setView(layout)
            .setNegativeButton("Close", null).create()
        appPicker = dialog
        dialog.setOnDismissListener {
            appLoader?.interrupt()
            appLoader = null
            if (appPicker === dialog) appPicker = null
            pickerSearch = ""
            pickerPackage = ""
        }
        add.setOnClickListener { if (addApp(manual.text.toString())) dialog.dismiss() }
        val loading = TextView(this).apply { text = "Loading installed apps…" }
        results.addView(loading)
        dialog.show()
        appLoader = Thread {
            val apps = try {
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, 0)
                    .distinctBy { it.activityInfo.packageName }
                    .map { it.activityInfo.packageName to it.loadLabel(packageManager).toString().ifBlank { it.activityInfo.packageName } }
                    .sortedBy { it.second.lowercase() }
            } catch (_: RuntimeException) { emptyList() }
            if (Thread.currentThread().isInterrupted) return@Thread
            runOnUiThread {
                if (!dialog.isShowing || isFinishing || isDestroyed) return@runOnUiThread
                fun showResults(query: String) {
                    results.removeAllViews()
                    val matches = apps.filter { it.first.contains(query, true) || it.second.contains(query, true) }
                    if (matches.isEmpty()) results.addView(TextView(this).apply { text = "No matching launchable apps. You can enter a package above." })
                    for ((pkg, label) in matches) {
                        results.addView(Button(this).apply {
                            text = "$label\n$pkg"
                            setOnClickListener { if (addApp(pkg)) dialog.dismiss() }
                        })
                    }
                }
                search.addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { showResults(s.toString()) }
                    override fun afterTextChanged(s: Editable?) {}
                })
                showResults(search.text.toString())
            }
        }.also { it.start() }
    }

    private fun requestBitwardenRepair(fromTap: Boolean) {
        try {
            check(store.snapshot().isEmpty() && store.sessionTransportSnapshot().isEmpty() &&
                store.rehearsalToken() == null && SessionDeadlineReceiver.state(this).token == null) {
                "Restore the active protected session first"
            }
            val pkg = "com.x8bit.bitwarden"
            // An orphaned journal must be recoverable even after Bitwarden is uninstalled.
            val stopped = !AccessibilityRepair.pending(this) &&
                packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_STOPPED != 0
            if (stopped) {
                check(fromTap) { "Bitwarden is still stopped. Open Bitwarden then retry." }
                val launch = packageManager.getLaunchIntentForPackage(pkg) ?: error("Cannot open Bitwarden")
                repairOnResume = true
                startActivity(launch)
                toast("Bitwarden was force-stopped. Return here to complete recovery.")
                return
            }
            SessionService.repairBitwarden(this)
            val status = repairStatus ?: return
            status.text = "Ripristino Bitwarden…"
            status.postDelayed(object : Runnable {
                private var checks = 0
                override fun run() {
                    if (!status.isAttachedToWindow) return
                    status.text = AccessibilityRepair.lastResult(this@MainActivity)
                    if (++checks < 30) status.postDelayed(this, 500)
                }
            }, 500)
        } catch (e: Exception) {
            repairOnResume = false
            repairStatus?.text = e.message ?: "Unable to repair Bitwarden"
            toast(e.message ?: "Unable to repair Bitwarden")
        }
    }

    private fun canLaunch(pkg: String): Boolean = packageManager.getLaunchIntentForPackage(pkg) != null

    private fun appLabel(pkg: String, fallback: String): String = try {
        packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString().ifBlank { fallback }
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

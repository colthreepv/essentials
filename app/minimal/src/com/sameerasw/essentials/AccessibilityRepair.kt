package com.sameerasw.essentials

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import java.util.UUID

/** Service and receiver run on the main looper. Only the button may initiate removal. */
internal class AccessibilityRepair(private val context: Context) {
    companion object {
        private const val PACKAGE = "com.x8bit.bitwarden"
        private val known = ComponentName(PACKAGE, "$PACKAGE.Accessibility.AccessibilityService")
        private const val SERVICES = Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        private const val MASTER = Settings.Secure.ACCESSIBILITY_ENABLED
        private fun journal(context: Context) = context.getSharedPreferences("bitwarden_repair", Context.MODE_PRIVATE)
        private fun diagnostics(context: Context) = context.getSharedPreferences("bitwarden_result", Context.MODE_PRIVATE)
        fun activeToken(context: Context) = journal(context).getString("token", null)
        fun pending(context: Context) = activeToken(context) != null
        fun rejectActiveSession(context: Context) {
            diagnostics(context).edit().putString("result", "Restore the active session before repairing Bitwarden").commit()
        }
        fun lastResult(context: Context) = diagnostics(context).getString("result", null) ?: "No repair requested"
    }

    private val prefs = journal(context)
    private val resolver = context.contentResolver
    private val alarms = context.getSystemService(AlarmManager::class.java)

    private fun result(message: String) {
        diagnostics(context).edit().putString("result", message).commit()
    }

    private fun protectionPending(): Boolean {
        val store = ShutUpStore(context)
        return store.rehearsalToken() != null || store.snapshot().isNotEmpty() ||
            store.sessionTransportSnapshot().isNotEmpty() || store.transportSnapshot().isNotEmpty() ||
            SessionDeadlineReceiver.state(context).token != null
    }

    private fun resolveForStart(): ComponentName {
        val pm = context.packageManager
        val app = pm.getApplicationInfo(PACKAGE, 0)
        check(app.flags and ApplicationInfo.FLAG_STOPPED == 0) { "Open Bitwarden then retry" }
        check(app.enabled && app.flags and ApplicationInfo.FLAG_SUSPENDED == 0) { "Bitwarden unavailable" }
        val intent = Intent(AccessibilityService.SERVICE_INTERFACE).setPackage(PACKAGE)
        val candidates = pm.queryIntentServices(intent, 0).mapNotNull { it.serviceInfo }
            .filter { it.packageName == PACKAGE && it.exported && it.enabled &&
                it.permission == android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE }
            .map { ComponentName(it.packageName, it.name) }.distinct()
        return candidates.firstOrNull { it == known } ?: candidates.singleOrNull()
            ?: error("Missing or ambiguous Bitwarden accessibility service")
    }

    private fun alarm(token: String): PendingIntent {
        val intent = Intent(context, AccessibilityRepairReceiver::class.java)
            .setData(Uri.fromParts("bitwarden-repair", token, null))
        return PendingIntent.getBroadcast(context, 12, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    fun begin(handler: Handler, done: () -> Unit) {
        val token = UUID.randomUUID().toString()
        val end = SystemClock.elapsedRealtime() + 10_000L
        try {
            check(!protectionPending()) { "Restore the active session before repairing Bitwarden" }
            // The one-shot alarm may have been lost in either the armed or restoring phase.
            val existing = activeToken(context)
            if (existing != null) {
                recover(existing, explicitRetry = true)
                done()
                return
            }
            check(context.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") ==
                PackageManager.PERMISSION_GRANTED) { "Write Secure Settings required" }
            val target = resolveForStart().flattenToString()
            check(RehearsalRecovery.canSchedule(context)) { "Exact alarms required for repair" }
            alarms.setExactAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, end, alarm(token))
            if (!prefs.edit().putString("token", token).putString("component", target)
                    .putString("phase", "armed").commit()) {
                // SharedPreferences also updates its in-memory map on failed commits.
                prefs.edit().clear().commit()
                alarms.cancel(alarm(token))
                error("Cannot save repair journal")
            }
            result("Pending: Bitwarden repair")
            val removed = mergeTarget(target, false)
            handler.postDelayed({
                if (recover(token)) poll(handler, token, target, end, done) else done()
            }, if (removed) 750L else 0L)
        } catch (e: Exception) {
            if (RecoveryIdentity.matches(prefs.getString("token", null), token)) recover(token)
            else result("Repair rejected: ${e.message}")
            done()
        }
    }

    // Never replay a snapshot of other services, even after process death.
    private fun mergeTarget(target: String, enable: Boolean): Boolean {
        val current = Settings.Secure.getString(resolver, SERVICES).orEmpty()
        val updated = AccessibilityRepairPlan.merge(current, target, enable)
        if (updated == current) return false
        check(Settings.Secure.putString(resolver, SERVICES, updated)) { "Accessibility list write failed" }
        return true
    }

    /** Returns true only when the caller should poll for runtime confirmation. */
    fun recover(token: String?, explicitRetry: Boolean = false): Boolean {
        val active = activeToken(context) ?: return false
        if (active != token) return false
        try {
            check(AccessibilityRepairPlan.canRestore(active, token, protectionPending())) {
                "Restore the active session first"
            }
            val target = checkNotNull(prefs.getString("component", null))
            // A force-stop during the delay affects runtime eligibility, not the authorized component.
            val component = checkNotNull(ComponentName.unflattenFromString(target))
            check(component.packageName == PACKAGE)
            val service = try {
                context.packageManager.getServiceInfo(component, PackageManager.MATCH_DISABLED_COMPONENTS)
            } catch (_: PackageManager.NameNotFoundException) {
                null
            }
            if (service == null || ComponentName(service.packageName, service.name) != component ||
                !service.exported || service.permission != android.Manifest.permission.BIND_ACCESSIBILITY_SERVICE) {
                check(explicitRetry) { "Bitwarden service missing or changed" }
                result("Repair cancelled: Bitwarden service missing or changed. Install Bitwarden then retry.")
                clearJournal(active, target)
                return false
            }
            val stopped = service.applicationInfo.flags and ApplicationInfo.FLAG_STOPPED != 0
            check(prefs.edit().putString("phase", "restoring").commit())
            mergeTarget(target, true)
            if (Settings.Secure.getString(resolver, MASTER) != "1") {
                check(Settings.Secure.putInt(resolver, MASTER, 1)) { "Accessibility master write failed" }
            }
            val current = checkNotNull(Settings.Secure.getString(resolver, SERVICES))
            check(AccessibilityRepairPlan.merge(current, target, true) == current &&
                Settings.Secure.getString(resolver, MASTER) == "1") { "Settings verification failed" }
            diagnostics(context).edit().putString("token", token)
                .putString("result", AccessibilityRepairPlan.verifiedResult(stopped, reported = false)).commit()
            clearJournal(active, target)
            return !stopped
        } catch (e: Exception) {
            prefs.edit().putString("phase", "failed").commit()
            result("Repair pending: ${e.message}. Retry Bitwarden repair.")
            return false
        }
    }

    private fun clearJournal(active: String, target: String) {
        if (!prefs.edit().clear().commit()) {
            prefs.edit().putString("token", active).putString("component", target)
                .putString("phase", "failed").commit()
            error("Cannot clear repair journal")
        }
        runCatching { alarms.cancel(alarm(active)) }
    }

    private fun poll(handler: Handler, token: String, target: String, end: Long, done: () -> Unit) {
        val status = diagnostics(context)
        if (pending(context) || !RecoveryIdentity.matches(status.getString("token", null), token) ||
            SystemClock.elapsedRealtime() >= end) {
            done()
            return
        }
        val reported = runCatching {
            context.getSystemService(AccessibilityManager::class.java)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .any {
                    val service = it.resolveInfo.serviceInfo
                    ComponentName(service.packageName, service.name).flattenToString() == target
                }
        }.getOrDefault(false)
        val stopped = runCatching {
            context.packageManager.getApplicationInfo(PACKAGE, 0).flags and ApplicationInfo.FLAG_STOPPED != 0
        }.getOrDefault(false)
        if (stopped || reported) {
            result(AccessibilityRepairPlan.verifiedResult(stopped, reported))
            done()
        } else handler.postDelayed({ poll(handler, token, target, end, done) }, 500L)
    }
}

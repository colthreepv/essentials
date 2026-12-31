package com.sameerasw.essentials

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.provider.Settings
import android.view.accessibility.AccessibilityManager

internal object AccessibilityHealth {
    private val bitwarden = ComponentName("com.x8bit.bitwarden", "com.x8bit.bitwarden.Accessibility.AccessibilityService")

    private data class Services(val components: Set<ComponentName>, val complete: Boolean)
    data class Row(val component: String, val configured: String, val runtime: String, val stopped: String)
    data class Snapshot(val enabled: String, val rows: List<Row>)

    fun read(context: Context): Snapshot {
        val enabled = try {
            when (Settings.Secure.getString(context.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED)) {
                "1" -> "yes"
                "0" -> "no"
                else -> "unknown"
            }
        } catch (_: Exception) { "unknown" }
        val configured = try {
            val raw = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            if (raw == null) Services(emptySet(), false) else {
                val parts = raw.split(':').filter { it.isNotBlank() }
                val components = parts.mapNotNull { ComponentName.unflattenFromString(it) }
                Services(components.toSet(), components.size == parts.size)
            }
        } catch (_: Exception) { Services(emptySet(), false) }
        val runtime = try {
            val manager = context.getSystemService(AccessibilityManager::class.java)
            val components = manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .map { info ->
                    val service = info.resolveInfo.serviceInfo
                    ComponentName.unflattenFromString("${service.packageName}/${service.name}")
                        ?: throw IllegalStateException("Invalid service component")
                }
            Services(components.toSet(), true)
        } catch (_: Exception) { Services(emptySet(), false) }
        val components = (configured.components + runtime.components + bitwarden).sortedBy { it.flattenToString() }
        return Snapshot(enabled, components.map { component ->
            val stopped = try {
                val info = context.packageManager.getApplicationInfo(component.packageName, 0)
                if (info.flags and ApplicationInfo.FLAG_STOPPED != 0) "yes" else "no"
            } catch (_: Exception) { "unknown" }
            Row(component.flattenToString(), status(component, configured), status(component, runtime), stopped)
        })
    }

    private fun status(component: ComponentName, services: Services): String = when {
        component in services.components -> "yes"
        services.complete -> "no"
        else -> "unknown"
    }
}

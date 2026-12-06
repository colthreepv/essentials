package com.sameerasw.essentials

import org.json.JSONArray
import org.json.JSONObject

data class ProtectedApp(val packageName: String, val isEnabled: Boolean = true,
    val disableDevOptions: Boolean = true, val disableAccessibility: Boolean = true,
    val disableUsbDebugging: Boolean = false, val disableWirelessDebugging: Boolean = false)

/** Reads the existing fork/upstream preference format without changing saved rule options. */
object ProtectedApps {
    fun decode(raw: String?): List<ProtectedApp> {
        // Previously these appeared in the UI even before any rule had been saved.
        // An explicitly saved empty list must stay empty after removal/restart.
        if (raw == null) return listOf(
            ProtectedApp("th.co.truemoney.wallet", isEnabled = false),
            ProtectedApp("com.shopee.th", isEnabled = false),
        )
        val array = JSONArray(raw)
        return (0 until array.length()).map { i -> array.getJSONObject(i).let {
            ProtectedApp(it.getString("packageName"), it.optBoolean("isEnabled", true),
                it.optBoolean("disableDevOptions", true), it.optBoolean("disableAccessibility", true),
                it.optBoolean("disableUsbDebugging", false), it.optBoolean("disableWirelessDebugging", false))
        } }.distinctBy { it.packageName }
    }

    fun encode(configs: List<ProtectedApp>): String {
        val json = JSONArray()
        configs.forEach { c -> json.put(JSONObject().put("packageName", c.packageName)
            .put("isEnabled", c.isEnabled).put("disableDevOptions", c.disableDevOptions)
            .put("disableAccessibility", c.disableAccessibility)
            .put("disableUsbDebugging", c.disableUsbDebugging)
            .put("disableWirelessDebugging", c.disableWirelessDebugging)) }
        return json.toString()
    }

    fun update(configs: List<ProtectedApp>, config: ProtectedApp): List<ProtectedApp> =
        if (configs.any { it.packageName == config.packageName })
            configs.map { if (it.packageName == config.packageName) config else it }
        else configs + config
}

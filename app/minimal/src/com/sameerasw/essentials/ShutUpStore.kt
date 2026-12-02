package com.sameerasw.essentials

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class ProtectedApp(val packageName: String, val isEnabled: Boolean = true,
    val disableDevOptions: Boolean = true, val disableAccessibility: Boolean = true,
    val disableUsbDebugging: Boolean = false, val disableWirelessDebugging: Boolean = false)

class ShutUpStore(context: Context) {
    private val prefs = context.getSharedPreferences("essentials_prefs", Context.MODE_PRIVATE)
    fun configs(): List<ProtectedApp> {
        val raw = prefs.getString("shut_up_selected_apps", null) ?: return emptyList()
        val array = JSONArray(raw)
        return (0 until array.length()).map { i -> array.getJSONObject(i).let {
            ProtectedApp(it.getString("packageName"), it.optBoolean("isEnabled", true),
                it.optBoolean("disableDevOptions", true), it.optBoolean("disableAccessibility", false),
                it.optBoolean("disableUsbDebugging", true), it.optBoolean("disableWirelessDebugging", true))
        } }
    }
    fun saveConfig(config: ProtectedApp) {
        val configs = configs().filterNot { it.packageName == config.packageName } + config
        val json = JSONArray()
        configs.forEach { c -> json.put(JSONObject().put("packageName", c.packageName)
            .put("isEnabled", c.isEnabled).put("disableDevOptions", c.disableDevOptions)
            .put("disableAccessibility", c.disableAccessibility)
            .put("disableUsbDebugging", c.disableUsbDebugging)
            .put("disableWirelessDebugging", c.disableWirelessDebugging)) }
        check(prefs.edit().putString("shut_up_selected_apps", json.toString()).commit())
    }
    fun snapshot(): Map<String, String> {
        val json = JSONObject(prefs.getString("shut_up_original_settings", "{}") ?: "{}")
        return json.keys().asSequence().associateWith { json.getString(it) }
    }
    fun saveSnapshot(values: Map<String, String>, target: String) {
        check(prefs.edit().putString("shut_up_original_settings", JSONObject(values).toString())
            .putString("minimal_session_target", target).commit())
    }
    fun target(): String? = prefs.getString("minimal_session_target", null)
    fun clearSnapshot() {
        check(prefs.edit().remove("shut_up_original_settings").remove("minimal_session_target").commit())
    }
}

package com.sameerasw.essentials

import android.content.Context
import org.json.JSONObject

class ShutUpStore(context: Context) {
    private val prefs = context.getSharedPreferences("essentials_prefs", Context.MODE_PRIVATE)
    fun configs(): List<ProtectedApp> = ProtectedApps.decode(prefs.getString("shut_up_selected_apps", null))
    fun saveConfig(config: ProtectedApp) {
        saveConfigs(ProtectedApps.update(configs(), config))
    }
    fun removeConfig(packageName: String) {
        saveConfigs(configs().filterNot { it.packageName == packageName })
    }
    private fun saveConfigs(configs: List<ProtectedApp>) {
        check(prefs.edit().putString("shut_up_selected_apps", ProtectedApps.encode(configs)).commit())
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
    fun saveSessionTransport(values: Map<String, String>) {
        val merged = SessionTransportPlan.mergeFirst(sessionTransportSnapshot(), values)
        check(prefs.edit().putString("minimal_session_transport", JSONObject(merged).toString()).commit())
    }
    fun sessionTransportSnapshot(): Map<String, String> {
        val json = JSONObject(prefs.getString("minimal_session_transport", "{}") ?: "{}")
        return json.keys().asSequence().associateWith { json.getString(it) }
    }
    fun lastTestResult(): String = prefs.getString("minimal_test_result", "No rehearsal completed")!!
    fun testResult(value: String) { check(prefs.edit().putString("minimal_test_result", value).commit()) }
    fun rehearsalToken(): String? = prefs.getString("minimal_test_token", null)
    fun rehearsalApplied(): Boolean = prefs.getBoolean("minimal_test_applied", false)
    fun markRehearsalApplied() {
        check(prefs.edit().putBoolean("minimal_test_applied", true)
            .putString("minimal_test_result", "APPLIED: selected settings verified; waiting for recovery").commit())
    }
    fun lastRecoverySource(): String = prefs.getString("minimal_last_recovery_source", "") ?: ""
    fun recordRecoverySource(source: String) {
        check(prefs.edit().putString("minimal_last_recovery_source", source).commit())
    }
    fun transportSnapshot(): Map<String, String> {
        val json = JSONObject(prefs.getString("minimal_test_transport", "{}") ?: "{}")
        return json.keys().asSequence().associateWith { json.getString(it) }
    }
    fun armRehearsal(token: String, transport: Map<String, String>) {
        check(prefs.edit().putString("minimal_test_token", token)
            .putString("minimal_test_transport", JSONObject(transport).toString())
            .putBoolean("minimal_test_applied", false)
            .putString("minimal_test_result", "Pending: recovery armed").commit())
    }
    fun finishRehearsal(result: String) {
        check(prefs.edit().remove("minimal_test_token").remove("minimal_test_transport")
            .remove("minimal_test_applied").putString("minimal_test_result", result).commit())
    }
    fun clearSnapshot() {
        check(prefs.edit().remove("shut_up_original_settings").remove("minimal_session_target")
            .remove("minimal_session_transport").commit())
    }
}

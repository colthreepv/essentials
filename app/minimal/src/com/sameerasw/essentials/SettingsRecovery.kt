package com.sameerasw.essentials

import android.content.Context
import android.provider.Settings

object SettingsRecovery {
    fun read(context: Context, key: String): String? {
        val (table, name) = key.split(":", limit = 2)
        return when (table) {
            "global" -> Settings.Global.getString(context.contentResolver, name)
            "secure" -> Settings.Secure.getString(context.contentResolver, name)
            else -> error("Unsupported settings table")
        }
    }
    fun write(context: Context, key: String, value: String) {
        val (table, name) = key.split(":", limit = 2)
        check(when (table) {
            "global" -> Settings.Global.putString(context.contentResolver, name, value)
            "secure" -> Settings.Secure.putString(context.contentResolver, name, value)
            else -> error("Unsupported settings table")
        }) { "Write failed: $key" }
        check(read(context, key) == value) { "Verification failed: $key" }
    }
    fun restore(context: Context) {
        val store = ShutUpStore(context)
        val snapshot = store.snapshot()
        check(snapshot.keys.all { it in SnapshotPlan.ownedKeys }) { "Legacy journal needs review" }
        val transport = if (store.rehearsalToken() != null) store.transportSnapshot() else emptyMap()
        check(transport.keys.all { it in setOf("global:adb_enabled", "global:adb_wifi_enabled") }) { "Invalid transport recovery journal" }
        val complete = snapshot + transport
        complete.forEach { (key, value) -> if (read(context, key) != value) write(context, key, value) }
        // Never delete the journal until every value has been read back successfully.
        complete.forEach { (key, value) -> check(read(context, key) == value) { "Recovery incomplete: $key" } }
        store.clearSnapshot()
        if (store.rehearsalToken() != null) {
            val applied = store.lastTestResult().startsWith("APPLIED:")
            RehearsalRecovery.cancel(context)
            store.finishRehearsal("${if (applied) "PASS" else "ABORTED"}: original settings restored and verified at ${System.currentTimeMillis()}")
        }
    }
}

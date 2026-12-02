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
    fun restore(context: Context, source: String = "manual") {
        val store = ShutUpStore(context)
        val snapshot = store.snapshot()
        check(snapshot.keys.all { it in SnapshotPlan.ownedKeys }) { "Legacy journal needs review" }
        val sessionTransport = SessionTransportPlan.normalize(store.sessionTransportSnapshot())
        val testTransport = if (store.rehearsalToken() != null)
            SessionTransportPlan.normalize(store.transportSnapshot()) else emptyMap()
        val complete = snapshot + sessionTransport + testTransport
        complete.forEach { (key, value) -> if (read(context, key) != value) write(context, key, value) }
        // Never delete the journal until every value has been read back successfully.
        complete.forEach { (key, value) -> check(read(context, key) == value) { "Recovery incomplete: $key" } }
        store.recordRecoverySource(source)
        store.clearSnapshot()
        if (store.rehearsalToken() != null) {
            val applied = store.rehearsalApplied()
            RehearsalRecovery.cancel(context)
            store.finishRehearsal(RecoveryVerdict.classify(applied, source))
        }
    }
}

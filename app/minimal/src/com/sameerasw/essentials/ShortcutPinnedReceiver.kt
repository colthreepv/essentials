package com.sameerasw.essentials

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutManager
import android.util.Log

/** A launcher can approve a pending pin request after the user removes its rule. */
class ShortcutPinnedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra("package_name") ?: return
        try {
            if (ShutUpStore(context).configs().none { it.packageName == pkg }) {
                context.getSystemService(ShortcutManager::class.java)
                    .disableShortcuts(listOf(pkg), "App rule removed")
            }
        } catch (e: RuntimeException) {
            Log.w("ShutUpShortcuts", "Could not reconcile pinned shortcut", e)
        }
    }
}

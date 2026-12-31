package com.sameerasw.essentials

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AccessibilityRepairReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val token = when {
            intent.action == Intent.ACTION_BOOT_COMPLETED ->
                AccessibilityRepair.activeToken(context)
            intent.data?.scheme == "bitwarden-repair" -> intent.data?.schemeSpecificPart
            else -> return
        }
        AccessibilityRepair(context).recover(token)
    }
}

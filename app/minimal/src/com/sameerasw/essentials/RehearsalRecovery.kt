package com.sameerasw.essentials

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log

/** Alarm receiver runs independently of SessionService and any ADB/Shizuku connection. */
class RehearsalRecovery : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = ShutUpStore(context)
        val boot = intent.action == Intent.ACTION_BOOT_COMPLETED
        if (boot) {
            if (store.rehearsalToken() == null) return
            store.testResult("ABORTED: reboot during rehearsal")
        } else if (!accepts(store.rehearsalToken(), intent.getStringExtra("token"))) return
        try {
            SettingsRecovery.restore(context, if (boot) "boot" else "alarm")
            context.stopService(Intent(context, SessionService::class.java))
        } catch (e: Exception) {
            store.testResult("FAIL: recovery incomplete; journal retained: ${e.message}")
            Log.e("ShutUpSession", "Independent rehearsal recovery failed", e)
        }
    }
    companion object {
        fun accepts(active: String?, incoming: String?): Boolean = RecoveryIdentity.matches(active, incoming)
        fun canSchedule(context: Context): Boolean = Build.VERSION.SDK_INT < 31 ||
            context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()
        private fun pending(context: Context, token: String = ""): PendingIntent = PendingIntent.getBroadcast(
            context, 10, Intent(context, RehearsalRecovery::class.java).putExtra("token", token),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        fun arm(context: Context, token: String) {
            check(canSchedule(context)) { "Allow exact alarms before a rehearsal" }
            context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + 10_000, pending(context, token))
        }
        fun cancel(context: Context) { context.getSystemService(AlarmManager::class.java).cancel(pending(context)) }
    }
}

package com.sameerasw.essentials

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.SystemClock
import android.util.Log

/** Bounded recovery even if HOME events stop arriving or the service dies. */
class SessionDeadlineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val store = ShutUpStore(context)
        val prefs = context.getSharedPreferences("essentials_prefs", Context.MODE_PRIVATE)
        val boot = intent.action == Intent.ACTION_BOOT_COMPLETED
        val active = prefs.getString(KEY, null)
        if (boot) {
            if (store.snapshot().isEmpty() && store.sessionTransportSnapshot().isEmpty()) {
                if (active != null || prefs.getInt(ATTEMPTS, 0) != 0) cancel(context)
                return
            }
            // Elapsed time restarts at boot and recovery runs immediately, so reboot grants a fresh attempt budget.
            prefs.edit().putInt(ATTEMPTS, 0).remove(DEADLINE_ELAPSED).commit()
        } else if (!RecoveryIdentity.matches(active, intent.getStringExtra("token"))) return

        val token = active ?: java.util.UUID.randomUUID().toString().also {
            check(prefs.edit().putString(KEY, it).putInt(ATTEMPTS, 0).commit())
        }
        val attempt = prefs.getInt(ATTEMPTS, 0) + 1
        prefs.edit().putInt(ATTEMPTS, attempt).commit()
        if (DeadlineRetryPlan.shouldRetry(attempt)) {
            // Arm before restoring so process death during recovery still leaves another attempt.
            runCatching { schedule(context, token, SystemClock.elapsedRealtime() + RETRY_DELAY_MS) }
                .onFailure { Log.e("ShutUpSession", "Deadline retry alarm failed; attempting restore now", it) }
        }
        try {
            SettingsRecovery.restore(context, if (boot) "boot" else "session-deadline")
            cancel(context)
            context.stopService(Intent(context, SessionService::class.java))
        } catch (e: Exception) {
            if (!DeadlineRetryPlan.shouldRetry(attempt)) {
                // Keep the journal for manual recovery. Drop the exhausted alarm state so a later session can arm again.
                clearState(prefs)
                Log.e("ShutUpSession", "Deadline recovery failed after $attempt attempts; journal retained", e)
            } else {
                Log.e("ShutUpSession", "Deadline recovery incomplete; retry $attempt/${DeadlineRetryPlan.MAX_ATTEMPTS}", e)
            }
        }
    }

    companion object {
        private const val KEY = "minimal_session_deadline_token"
        private const val DEADLINE_ELAPSED = "minimal_session_deadline_elapsed"
        private const val ATTEMPTS = "minimal_session_deadline_attempts"
        const val MAX_DURATION_MS = 30 * 60 * 1000L
        const val RETRY_DELAY_MS = 60 * 1000L

        private fun pending(context: Context, token: String = "") = PendingIntent.getBroadcast(
            context, 11, Intent(context, SessionDeadlineReceiver::class.java).putExtra("token", token),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        private fun schedule(context: Context, token: String, triggerElapsed: Long) {
            context.getSystemService(AlarmManager::class.java).setExactAndAllowWhileIdle(
                AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerElapsed, pending(context, token))
        }

        private fun clearState(prefs: SharedPreferences) {
            prefs.edit().remove(KEY).remove(DEADLINE_ELAPSED).remove(ATTEMPTS).commit()
        }

        fun arm(context: Context) {
            val prefs = context.getSharedPreferences("essentials_prefs", Context.MODE_PRIVATE)
            val existing = prefs.getString(KEY, null)
            val attempts = prefs.getInt(ATTEMPTS, 0)
            // A retry owns recovery. Re-arm defensively in case the previous retry alarm could not be scheduled.
            if (existing != null && attempts in 1 until DeadlineRetryPlan.MAX_ATTEMPTS) {
                schedule(context, existing, SystemClock.elapsedRealtime() + 1_000L)
                return
            }
            check(RehearsalRecovery.canSchedule(context)) { "Allow exact alarms for bounded recovery" }
            if (existing != null && attempts == 0) {
                // Re-entry preserves the original 30-minute deadline.
                val deadline = prefs.getLong(DEADLINE_ELAPSED, 0L)
                val now = SystemClock.elapsedRealtime()
                val trigger = if (deadline <= 0L) now + MAX_DURATION_MS else maxOf(deadline, now + 1_000L)
                schedule(context, existing, trigger)
                return
            }
            val token = java.util.UUID.randomUUID().toString()
            val deadline = SystemClock.elapsedRealtime() + MAX_DURATION_MS
            check(prefs.edit().putString(KEY, token).putLong(DEADLINE_ELAPSED, deadline)
                .putInt(ATTEMPTS, 0).commit())
            try {
                schedule(context, token, deadline)
            } catch (e: Exception) {
                clearState(prefs)
                throw e
            }
        }

        fun cancel(context: Context) {
            context.getSystemService(AlarmManager::class.java).cancel(pending(context))
            clearState(context.getSharedPreferences("essentials_prefs", Context.MODE_PRIVATE))
        }
    }
}

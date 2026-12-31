package com.sameerasw.essentials

/** Pure recovery decisions, kept free of Android state for direct unit tests. */
object RecoveryVerdict {
    fun classify(applied: Boolean, source: String): String = when {
        applied && source == "alarm" ->
            "PASS: original settings restored and verified by independent alarm"
        applied ->
            "DEGRADED: original settings restored by $source; not independent alarm proof"
        source == "boot" ->
            "ABORTED: reboot during rehearsal"
        else ->
            "ABORTED: original settings restored without an applied rehearsal"
    }
}

/** The only transport values this journal may capture or restore. */
object SessionTransportPlan {
    val allowedKeys = setOf("global:adb_enabled", "global:adb_wifi_enabled")

    fun normalize(values: Map<String, String>): Map<String, String> {
        require(values.keys.all { it in allowedKeys }) { "Unsupported session transport key" }
        return values.toMap()
    }

    /** Keeps the first captured baseline when the same journal is written again. */
    fun mergeFirst(existing: Map<String, String>, incoming: Map<String, String>): Map<String, String> =
        normalize(incoming) + normalize(existing)
}

/** Finite retry budget for the independent session deadline. */
object DeadlineRetryPlan {
    const val MAX_ATTEMPTS = 3

    fun shouldRetry(attempt: Int): Boolean = attempt in 1 until MAX_ATTEMPTS
}

data class SessionDeadline(val token: String?, val elapsed: Long, val attempts: Int) {
    fun permitsLaunch(now: Long, expectedToken: String? = null): Boolean {
        if (attempts != 0 || (expectedToken != null && token != expectedToken)) return false
        return token == null || now < elapsed
    }
}

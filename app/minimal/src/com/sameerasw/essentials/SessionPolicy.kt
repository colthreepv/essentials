package com.sameerasw.essentials

/** Only a confirmed, continuous return to HOME ends protection automatically. */
class SessionPolicy(private val graceMs: Long = 5000) {
    private var homeSince: Long? = null
    fun shouldRestore(isHome: Boolean, now: Long): Boolean {
        if (!isHome) { homeSince = null; return false }
        val since = homeSince
        if (since == null || now < since) { homeSince = now; return false }
        return now - since >= graceMs
    }
}

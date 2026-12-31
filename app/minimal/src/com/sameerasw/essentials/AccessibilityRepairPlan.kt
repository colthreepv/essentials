package com.sameerasw.essentials

/** Android also accepts the short package/.Class spelling in the secure list. */
internal object AccessibilityRepairPlan {
    fun merge(current: String, target: String, enable: Boolean): String {
        val pkg = target.substringBefore('/')
        val name = target.substringAfter('/')
        val short = if (name.startsWith("$pkg.")) "$pkg/${name.removePrefix(pkg)}" else target
        val entries = current.split(':')
        fun matches(entry: String) = entry == target || entry == short
        if (!enable) return entries.filterNot(::matches).joinToString(":")
        if (entries.any(::matches)) return current
        return if (current.isEmpty()) target else "$current:$target"
    }

    fun verifiedResult(stopped: Boolean, reported: Boolean): String = when {
        stopped -> "DEGRADED: settings verified. Open Bitwarden then retry"
        reported -> "Bitwarden settings verified and service reported by Android runtime"
        else -> "DEGRADED: settings verified, runtime unconfirmed"
    }

    fun canRestore(active: String?, incoming: String?, protectionPending: Boolean): Boolean =
        !protectionPending && RecoveryIdentity.matches(active, incoming)
}

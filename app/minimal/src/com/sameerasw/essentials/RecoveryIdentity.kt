package com.sameerasw.essentials

object RecoveryIdentity {
    fun matches(active: String?, incoming: String?): Boolean = active != null && active == incoming
}

package com.sameerasw.essentials

object SnapshotPlan {
    val ownedKeys = setOf("global:development_settings_enabled", "secure:enabled_accessibility_services", "secure:accessibility_enabled")
    fun merge(existing: Map<String, String>, candidates: Map<String, String>): Map<String, String> {
        require((existing.keys + candidates.keys).all { it in ownedKeys }) { "Unsupported recovery keys" }
        return candidates + existing
    }
}

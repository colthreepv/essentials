package com.sameerasw.essentials
import org.junit.Assert.*
import org.junit.Test

class SnapshotPlanTest {
    @Test fun repeatedLaunchKeepsPreSessionState() {
        val key = "global:development_settings_enabled"
        assertEquals("1", SnapshotPlan.merge(mapOf(key to "1"), mapOf(key to "0"))[key])
    }
    @Test fun additionalProtectedAppCanCaptureMissingKeys() {
        val before = mapOf("global:development_settings_enabled" to "1")
        val merged = SnapshotPlan.merge(before, mapOf("secure:accessibility_enabled" to "1"))
        assertEquals(2, merged.size)
        assertEquals("1", merged["secure:accessibility_enabled"])
    }
    @Test(expected = IllegalArgumentException::class) fun adbCanNeverBePartOfThisRecoveryPlan() {
        SnapshotPlan.merge(emptyMap(), mapOf("global:adb_enabled" to "0"))
    }
    @Test(expected = IllegalArgumentException::class) fun legacyUnknownSnapshotCannotBeSilentlyDiscarded() {
        SnapshotPlan.merge(mapOf("secure:unknown" to "1"), emptyMap())
    }
}

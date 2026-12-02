package com.sameerasw.essentials

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RecoveryModelTest {
    @Test fun passRequiresAppliedAndAlarmSource() {
        assertTrue(RecoveryVerdict.classify(true, "alarm").startsWith("PASS:"))
    }

    @Test fun handlerFallbackIsDegraded() {
        val verdict = RecoveryVerdict.classify(true, "handler-fallback")
        assertTrue(verdict.startsWith("DEGRADED:"))
        assertTrue(verdict.contains("not independent alarm proof"))
    }

    @Test fun manualRestoreIsDegraded() {
        assertTrue(RecoveryVerdict.classify(true, "manual").startsWith("DEGRADED:"))
    }

    @Test fun unappliedRehearsalIsAborted() {
        assertTrue(RecoveryVerdict.classify(false, "alarm").startsWith("ABORTED:"))
        assertTrue(RecoveryVerdict.classify(false, "boot").startsWith("ABORTED:"))
    }

    @Test fun sessionTransportSnapshotKeepsExactObservedValues() {
        val observed = mapOf("global:adb_enabled" to "0", "global:adb_wifi_enabled" to "1")
        assertEquals(observed, SessionTransportPlan.normalize(observed))
    }

    @Test fun sessionTransportSnapshotHasNoAdbOffIntent() {
        val allowed = SessionTransportPlan.allowedKeys
        assertTrue("global:adb_enabled" in allowed)
        assertTrue("global:adb_wifi_enabled" in allowed)
        assertFalse("global:development_settings_enabled" in allowed)
        assertEquals("1", SessionTransportPlan.mergeFirst(emptyMap(), mapOf("global:adb_enabled" to "1"))["global:adb_enabled"])
    }

    @Test fun sessionTransportKeepsFirstBaselineOnReentry() {
        val first = mapOf("global:adb_enabled" to "1", "global:adb_wifi_enabled" to "0")
        val later = mapOf("global:adb_enabled" to "0", "global:adb_wifi_enabled" to "1")
        assertEquals(first, SessionTransportPlan.mergeFirst(first, later))
    }

    @Test(expected = IllegalArgumentException::class)
    fun sessionTransportRejectsUnknownKeys() {
        SessionTransportPlan.normalize(mapOf("global:some_other_setting" to "0"))
    }

    @Test fun deadlineRetryBudgetIsFinite() {
        assertTrue(DeadlineRetryPlan.shouldRetry(1))
        assertTrue(DeadlineRetryPlan.shouldRetry(2))
        assertFalse(DeadlineRetryPlan.shouldRetry(3))
        assertFalse(DeadlineRetryPlan.shouldRetry(4))
    }
}

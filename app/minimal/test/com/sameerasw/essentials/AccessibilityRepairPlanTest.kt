package com.sameerasw.essentials

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessibilityRepairPlanTest {
    private val target = "com.x8bit.bitwarden/com.x8bit.bitwarden.Accessibility.AccessibilityService"
    private val short = "com.x8bit.bitwarden/.Accessibility.AccessibilityService"

    @Test fun removalRecognizesBothSpellingsAndPreservesOtherEntries() {
        val others = "reader/.Speak:com.x8bit.bitwarden/.Other:reader/.Speak"
        assertEquals(others, AccessibilityRepairPlan.merge("$target:$others:$short", target, false))
        assertEquals("", AccessibilityRepairPlan.merge(short, target, false))
    }

    @Test fun fallbackMergesIntoCurrentListAfterAnotherServiceChanged() {
        val removed = AccessibilityRepairPlan.merge("old/.Reader:$target:keep/.Reader", target, false)
        val edited = removed.replace("old/.Reader", "new/.Reader")
        val restored = AccessibilityRepairPlan.merge(edited, target, true)
        assertEquals("new/.Reader:keep/.Reader:$target", restored)
        assertEquals(restored, AccessibilityRepairPlan.merge(restored, target, true))
    }

    @Test fun explicitEnableWorksFromEmptyAndRespectsConcurrentReenable() {
        assertEquals(target, AccessibilityRepairPlan.merge("", target, true))
        assertEquals("other/.A:$short", AccessibilityRepairPlan.merge("other/.A:$short", target, true))
    }

    @Test fun stopDuringDelayRestoresConfigurationAndOverridesStaleRuntimeReport() {
        val removed = AccessibilityRepairPlan.merge(target, target, false)
        assertTrue(AccessibilityRepairPlan.canRestore("armed", "armed", false))
        assertEquals(target, AccessibilityRepairPlan.merge(removed, target, true))
        assertEquals("DEGRADED: settings verified. Open Bitwarden then retry",
            AccessibilityRepairPlan.verifiedResult(stopped = true, reported = true))
    }

    @Test fun settingsVerificationAloneLeavesRuntimeUnconfirmed() {
        assertTrue(AccessibilityRepairPlan.verifiedResult(false, false).contains("runtime unconfirmed"))
        assertTrue(AccessibilityRepairPlan.verifiedResult(false, true).contains("reported by Android runtime"))
    }

    @Test fun onlyCurrentRepairCanRestoreOutsideProtection() {
        assertTrue(AccessibilityRepairPlan.canRestore("current", "current", false))
        assertFalse(AccessibilityRepairPlan.canRestore("current", "old", false))
        assertFalse(AccessibilityRepairPlan.canRestore(null, "old", false))
        assertFalse(AccessibilityRepairPlan.canRestore(null, null, false))
        assertFalse(AccessibilityRepairPlan.canRestore("current", "current", true))
    }
}

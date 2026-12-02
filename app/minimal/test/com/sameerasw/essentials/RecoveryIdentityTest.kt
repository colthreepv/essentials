package com.sameerasw.essentials
import org.junit.Assert.*
import org.junit.Test

class RecoveryIdentityTest {
    @Test fun earlierAlarmCannotRestoreNewRehearsal() {
        assertFalse(RecoveryIdentity.matches("rehearsal-B", "rehearsal-A"))
    }
    @Test fun cancelledRehearsalIgnoresPendingCallbacks() {
        assertFalse(RecoveryIdentity.matches(null, "rehearsal-A"))
        assertFalse(RecoveryIdentity.matches(null, null))
    }
    @Test fun matchingRehearsalCanRecover() {
        assertTrue(RecoveryIdentity.matches("rehearsal-A", "rehearsal-A"))
    }
}

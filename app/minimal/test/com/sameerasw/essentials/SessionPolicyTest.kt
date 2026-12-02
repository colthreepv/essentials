package com.sameerasw.essentials
import org.junit.Assert.*
import org.junit.Test

class SessionPolicyTest {
    @Test fun homeNeedsContinuousGrace() {
        val p = SessionPolicy()
        assertFalse(p.shouldRestore(true, 0)); assertFalse(p.shouldRestore(true, 4999))
        assertTrue(p.shouldRestore(true, 5000))
    }
    @Test fun quickReentryCancelsRestore() {
        val p = SessionPolicy()
        p.shouldRestore(true, 0); p.shouldRestore(false, 4000)
        assertFalse(p.shouldRestore(true, 5000)); assertFalse(p.shouldRestore(true, 9999))
        assertTrue(p.shouldRestore(true, 10000))
    }
    @Test fun authenticationDoesNotCountAsHome() {
        val p = SessionPolicy()
        assertFalse(p.shouldRestore(false, 0)); assertFalse(p.shouldRestore(false, 60000))
    }
    @Test fun clockRollbackRestartsGrace() {
        val p = SessionPolicy()
        p.shouldRestore(true, 10000); assertFalse(p.shouldRestore(true, 100))
        assertFalse(p.shouldRestore(true, 5000)); assertTrue(p.shouldRestore(true, 5100))
    }
}

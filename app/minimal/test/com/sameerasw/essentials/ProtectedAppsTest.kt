package com.sameerasw.essentials

import org.junit.Assert.*
import org.junit.Test

class ProtectedAppsTest {
    @Test fun existingRulesKeepEveryOption() {
        val raw = """[{"packageName":"th.co.truemoney.wallet","isEnabled":true,"disableDevOptions":false,"disableAccessibility":true,"disableUsbDebugging":true,"disableWirelessDebugging":false},{"packageName":"com.shopee.th","isEnabled":false,"disableDevOptions":true,"disableAccessibility":false}]"""
        val configs = ProtectedApps.decode(raw)
        assertEquals(ProtectedApp("th.co.truemoney.wallet", true, false, true, true, false), configs[0])
        assertEquals(ProtectedApp("com.shopee.th", false, true, false), configs[1])
        assertEquals(configs, ProtectedApps.decode(ProtectedApps.encode(configs)))
    }

    @Test fun arbitraryNumberOfAppsHasIndependentOptions() {
        val configs = (1..20).map { ProtectedApp("example.app$it", disableDevOptions = it % 2 == 0,
            disableAccessibility = it % 3 == 0) }
        assertEquals(configs, ProtectedApps.decode(ProtectedApps.encode(configs)))
    }

    @Test fun updateKeepsOtherRulesAndDisplayOrder() {
        val first = ProtectedApp("example.first")
        val second = ProtectedApp("example.second")
        val edited = first.copy(disableAccessibility = false)
        assertEquals(listOf(edited, second), ProtectedApps.update(listOf(first, second), edited))
    }

    @Test fun addingThirdAppPreservesExistingRules() {
        val existing = ProtectedApps.decode(null)
        val third = ProtectedApp("example.third", disableAccessibility = false)
        assertEquals(existing + third, ProtectedApps.update(existing, third))
    }

    @Test fun removedRulesStayRemovedAfterReload() {
        val remaining = ProtectedApps.decode(null).filterNot { it.packageName == "com.shopee.th" }
        assertEquals(remaining, ProtectedApps.decode(ProtectedApps.encode(remaining)))
        assertTrue(ProtectedApps.decode(ProtectedApps.encode(emptyList())).isEmpty())
    }

    @Test fun absentPreferencesRetainLegacyDisabledEntries() {
        val defaults = ProtectedApps.decode(null)
        assertEquals(listOf("th.co.truemoney.wallet", "com.shopee.th"), defaults.map { it.packageName })
        assertTrue(defaults.none { it.isEnabled })
    }

    @Test fun savedRulesAreNotLimitedToLegacyPackages() {
        val config = ProtectedApp("com.newapp.wallet", disableAccessibility = false)
        assertEquals(listOf(config), ProtectedApps.decode(ProtectedApps.encode(listOf(config))))
    }

    @Test fun olderRulesRetainHistoricalOptionDefaults() {
        assertEquals(listOf(ProtectedApp("example.legacy")),
            ProtectedApps.decode("""[{"packageName":"example.legacy"}]"""))
    }

    @Test fun duplicateLegacyEntriesResolveToOneRule() {
        val raw = """[{"packageName":"example.duplicate","disableAccessibility":false},{"packageName":"example.duplicate","disableAccessibility":true}]"""
        assertEquals(listOf(ProtectedApp("example.duplicate", disableAccessibility = false)), ProtectedApps.decode(raw))
    }
}

package com.music.bitchord.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSecurityParityTest {

    @Test
    fun `PartyPseudonyms stays stable across URL case, trailing slash, and default port`() {
        val first = PartyPseudonyms.derive("secret", "https://parties.example", "user:a:profile")
        val second = PartyPseudonyms.derive("secret", "HTTPS://Parties.Example:443/", "user:a:profile")
        assertEquals(first, second)
        assertEquals(
            "b2b8f7dd5b94cf2615d5854709a70a30",
            first,
        )
        assertEquals(32, first.length)
        assertTrue(first.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `PartyPseudonyms isolates servers, accounts, and prevents boundary shift collisions`() {
        val serverA = PartyPseudonyms.derive("secret", "https://a.example", "user:a:profile")
        val serverB = PartyPseudonyms.derive("secret", "https://b.example", "user:a:profile")
        assertNotEquals(serverA, serverB)

        val accountA = PartyPseudonyms.derive("secret", "https://a.example", "user:a:profile")
        val accountB = PartyPseudonyms.derive("secret", "https://a.example", "user:b:profile")
        assertNotEquals(accountA, accountB)

        val shift1 = PartyPseudonyms.derive("secret", "https://a.example/x", "y")
        val shift2 = PartyPseudonyms.derive("secret", "https://a.example", "xy")
        assertNotEquals(shift1, shift2)
    }

    @Test
    fun `PartySecretStore migrates legacy key only after secure write verifies`() {
        var secureValue: String? = null
        var legacyValue: String? = "legacy-secret"
        var legacyRemoved = false

        val failedStore = PartySecretStore(
            readSecure = { secureValue },
            writeSecureVerified = { false },
            readLegacy = { legacyValue },
            removeLegacy = { legacyRemoved = true },
        )
        assertNull(failedStore.secretOrNull())
        assertFalse(legacyRemoved)
        assertEquals("legacy-secret", legacyValue)

        val workingStore = PartySecretStore(
            readSecure = { secureValue },
            writeSecureVerified = { candidate ->
                secureValue = candidate
                true
            },
            readLegacy = { legacyValue },
            removeLegacy = {
                legacyRemoved = true
                legacyValue = null
            },
        )
        assertEquals("legacy-secret", workingStore.secretOrNull())
        assertTrue(legacyRemoved)
        assertEquals("legacy-secret", secureValue)
    }

    @Test
    fun `DesktopSettingsBackup excludes scrobble, proxy, and Listen Together secrets`() {
        val secretKeys = listOf(
            "resonance_api_key",
            "custom_scrobble_token",
            "proxy_global_config_v1",
            "proxy_global_config_v1.0",
            "listen_together_token",
            "listen_together_pseudonym_secret",
            "listen_together_device",
            "listen_together_code",
        )
        secretKeys.forEach { key ->
            assertTrue("Expected backup to exclude $key", DesktopSettingsBackup.isExcludedKey(key))
        }
        assertFalse(DesktopSettingsBackup.isExcludedKey("listen_together_nickname"))
        assertFalse(DesktopSettingsBackup.isExcludedKey("listen_together_server"))
    }
}

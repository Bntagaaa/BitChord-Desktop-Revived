package com.music.bitchord.desktop

import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.util.Locale
import java.util.UUID
import java.util.prefs.Preferences

class DesktopDriveTokenStoreTest {
    private class FakeBackend : DesktopDriveTokenStore.Backend {
        val stored = mutableMapOf<String, String>()
        var available = true
        override fun put(key: String, token: String): Boolean {
            if (!available) return false
            stored[key] = token
            return true
        }
        override fun get(key: String): String? = stored[key]
        override fun remove(key: String): Boolean {
            if (!available) return false
            stored.remove(key)
            return true
        }
    }

    @Test
    fun `missing secure storage only remembers token in current session`() {
        val store = DesktopDriveTokenStore(null)
        store.put("account-a", "test-refresh-token")
        assertEquals("test-refresh-token", store.get("account-a"))
        assertTrue(store.isSessionOnly("account-a"))
        assertNull(store.get("account-b"))
        assertNull(DesktopDriveTokenStore(null).get("account-a"))
        store.remove("account-a")
        assertNull(store.get("account-a"))
        assertFalse(store.isSessionOnly("account-a"))
    }

    @Test
    fun `successful secure write survives new store instance and removal`() {
        val backend = FakeBackend()
        val store = DesktopDriveTokenStore(backend)
        store.put("account-a", "test-refresh-token")
        assertFalse(store.isSessionOnly("account-a"))
        assertEquals("test-refresh-token", DesktopDriveTokenStore(backend).get("account-a"))
        store.remove("account-a")
        assertNull(DesktopDriveTokenStore(backend).get("account-a"))
    }

    @Test
    fun `failed write and delete never resurrect old token in current session`() {
        val backend = FakeBackend()
        val store = DesktopDriveTokenStore(backend)
        store.put("account-a", "old-token")
        backend.available = false
        store.put("account-a", "new-token")
        assertTrue(store.isSessionOnly("account-a"))
        assertEquals("new-token", store.get("account-a"))
        store.remove("account-a")
        assertNull(store.get("account-a"))
        backend.available = true
        store.put("account-a", "replacement-token")
        assertEquals("replacement-token", store.get("account-a"))
        assertFalse(store.isSessionOnly("account-a"))
    }

    @Test
    fun `account and OAuth client keys are isolated and length bounded`() {
        val first = DesktopDriveTokenStore.key("client-a", "alice@example.com")
        assertEquals(64, first.length)
        assertEquals(first, DesktopDriveTokenStore.key("client-a", "ALICE@example.com"))
        assertNotEquals(first, DesktopDriveTokenStore.key("client-a", "bob@example.com"))
        assertNotEquals(first, DesktopDriveTokenStore.key("client-b", "alice@example.com"))
    }

    @Test
    fun `purge removes all legacy fallback values but preserves unrelated settings`() {
        val prefs = Preferences.userRoot().node("bitchord-drive-test/" + UUID.randomUUID())
        try {
            prefs.put("drive_refresh_token_fallback_default", "fake-default")
            prefs.put("drive_refresh_token_fallback_alice@example.com", "fake-alice")
            prefs.put("drive_refresh_token_fallback_bob@example.com", "fake-bob")
            prefs.put("unrelated", "keep")
            prefs.flush()
            assertTrue(DesktopDriveTokenStore.purgeLegacy(prefs))
            assertTrue(DesktopDriveTokenStore.purgeLegacy(prefs))
            assertEquals(setOf("unrelated"), prefs.keys().toSet())
            assertEquals("keep", prefs.get("unrelated", null))
        } finally {
            prefs.removeNode()
        }
    }

    @Test
    fun `Windows DPAPI writes ciphertext and supports account-bound round trip`() {
        assumeTrue(System.getProperty("os.name").lowercase(Locale.ROOT).startsWith("windows"))
        val prefs = Preferences.userRoot().node("bitchord-drive-test/" + UUID.randomUUID())
        try {
            val key = DesktopDriveTokenStore.key("client", "alice@example.com")
            val other = DesktopDriveTokenStore.key("client", "bob@example.com")
            val token = "fake-refresh-token-for-dpapi-test"
            val backend = WindowsDpapiBackend(prefs)
            assertTrue(backend.put(key, token))
            val encrypted = prefs.getByteArray(key, null)
            assertNotNull(encrypted)
            assertFalse(encrypted.contentEquals(token.toByteArray()))
            assertFalse(encrypted.toString(Charsets.UTF_8).contains(token))
            assertFalse(prefs.get(key, "").contains(token))
            assertEquals(token, WindowsDpapiBackend(prefs).get(key))
            prefs.putByteArray(other, encrypted)
            assertTrue(runCatching { backend.get(other) }.isFailure)
            assertTrue(backend.remove(key))
            assertNull(backend.get(key))
        } finally {
            prefs.removeNode()
        }
    }
}

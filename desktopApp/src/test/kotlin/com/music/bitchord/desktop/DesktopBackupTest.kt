package com.music.bitchord.desktop

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class DesktopBackupTest {

    @Test
    fun `PrefValue preserves exact primitive types across JSON`() {
        assertEquals(true, DesktopSettingsBackup.PrefValue.of(true)?.decoded())
        assertEquals(42, DesktopSettingsBackup.PrefValue.of(42)?.decoded())
        assertEquals(99L, DesktopSettingsBackup.PrefValue.of(99L)?.decoded())
        assertEquals(0.75f, DesktopSettingsBackup.PrefValue.of(0.75f)?.decoded())
        assertEquals("hello", DesktopSettingsBackup.PrefValue.of("hello")?.decoded())
    }

    @Test
    fun `isExcludedKey protects credentials and device-local state`() {
        assertTrue(DesktopSettingsBackup.isExcludedKey("google_accounts_v1"))
        assertTrue(DesktopSettingsBackup.isExcludedKey("google_cookie_abc"))
        assertTrue(DesktopSettingsBackup.isExcludedKey("lastfm_session_key"))
        assertTrue(DesktopSettingsBackup.isExcludedKey("connect_paired_clients"))
        assertTrue(DesktopSettingsBackup.isExcludedKey("drive_backup_account"))
        assertFalse(DesktopSettingsBackup.isExcludedKey("autoplay"))
        assertFalse(DesktopSettingsBackup.isExcludedKey("replay_genres"))
    }

    @Test
    fun `readFrom rejects non-bitchord or newer schema backups`() = runBlocking {
        val wrongApp = """{"app":"other","version":1}"""
        val wrongResult = runCatching { DesktopBackup.readFrom(ByteArrayInputStream(wrongApp.toByteArray())) }
        assertTrue(wrongResult.isFailure)

        val newerVersion = """{"app":"bitchord","version":999}"""
        val newerResult = runCatching { DesktopBackup.readFrom(ByteArrayInputStream(newerVersion.toByteArray())) }
        assertTrue(newerResult.isFailure)
    }
}

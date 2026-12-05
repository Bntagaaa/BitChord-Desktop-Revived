package com.music.bitchord.desktop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DesktopSyncPlannerTest {

    @Test
    fun `push uploads changed or missing months and deletes pruned ones`() {
        val local = mapOf("2026-10" to "h1", "2026-11" to "h2-new", "2026-12" to "h3")
        val synced = mapOf("2026-10" to "h1", "2026-11" to "h2-old", "2026-09" to "h0")
        val remote = setOf("2026-09", "2026-10", "2026-11")

        val plan = DesktopSyncPlanner.push(local, synced, remote)

        assertEquals(listOf("2026-11", "2026-12"), plan.upload)
        assertEquals(listOf("2026-09"), plan.delete)
    }

    @Test
    fun `pull downloads changed or missing months and drops unlisted ones`() {
        val listed = setOf("2026-10", "2026-11", "2026-12")
        val remoteMd5 = mapOf("2026-10" to "m1", "2026-11" to "m2-new")
        val held = mapOf("2026-09" to "m0", "2026-10" to "m1", "2026-11" to "m2-old")

        val plan = DesktopSyncPlanner.pull(listed, remoteMd5, held)

        assertEquals(listOf("2026-11"), plan.download)
        assertEquals(listOf("2026-09"), plan.drop)
    }

    @Test
    fun `supersededBy detects when another install adopts this device`() {
        val identity = DesktopDeviceIdentity(
            installId = "install-a",
            deviceId = "dev-1",
            deviceName = "PC",
            adoptedManifestAt = "2026-12-01T00:00:00Z",
        )
        val sameOwner = DesktopDeviceManifest(deviceId = "dev-1", ownerInstall = "install-a")
        val otherOwnerNewStamp = DesktopDeviceManifest(deviceId = "dev-1", ownerInstall = "install-b")

        assertFalse(DesktopSyncPlanner.supersededBy(identity, sameOwner, "2026-12-02T00:00:00Z"))
        assertFalse(DesktopSyncPlanner.supersededBy(identity, otherOwnerNewStamp, "2026-12-01T00:00:00Z"))
        assertTrue(DesktopSyncPlanner.supersededBy(identity, otherOwnerNewStamp, "2026-12-02T00:00:00Z"))
    }
}

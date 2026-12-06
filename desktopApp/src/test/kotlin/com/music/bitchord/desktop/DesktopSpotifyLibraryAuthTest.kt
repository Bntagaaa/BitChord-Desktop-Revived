package com.music.bitchord.desktop

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopSpotifyLibraryAuthTest {

    private val defaultChromiumHarvester = DesktopSpotifyLibraryAuth.chromiumHarvester

    @AfterTest
    fun restoreProviders() {
        DesktopSpotifyLibraryAuth.invalidate()
        DesktopSpotifyLibraryAuth.fxAvailableProvider = { DesktopPoTokenWebView.available }
        DesktopSpotifyLibraryAuth.fxStartedProvider = { DesktopPoTokenWebView.isStarted }
        DesktopSpotifyLibraryAuth.chromiumAvailableProvider = { DesktopSpotifyChromiumToken.isAvailable() }
        DesktopSpotifyLibraryAuth.webEngineHarvester = { DesktopSpotifyLibraryAuth.harvestViaWebEngine(it) }
        DesktopSpotifyLibraryAuth.chromiumHarvester = defaultChromiumHarvester
    }

    @Test
    fun harvestViaWebEngineChecksFxAvailabilityBeforePlatformRunLater() = runBlocking {
        val checked = AtomicBoolean(false)
        DesktopSpotifyLibraryAuth.fxAvailableProvider = {
            checked.set(true)
            false
        }

        val result = DesktopSpotifyLibraryAuth.harvestViaWebEngine("dummy-sp-dc")

        assertTrue(checked.get())
        assertNull(result)
    }

    @Test
    fun harvestTokenPrefersChromiumWhenFxNotStartedAndChromiumAvailable() = runBlocking {
        val order = mutableListOf<String>()
        val expected = DesktopSpotifyLibraryAuth.HarvestedToken("tok-chr", Long.MAX_VALUE, null)
        DesktopSpotifyLibraryAuth.fxStartedProvider = { false }
        DesktopSpotifyLibraryAuth.chromiumAvailableProvider = { true }
        DesktopSpotifyLibraryAuth.chromiumHarvester = {
            order += "chromium"
            expected
        }
        DesktopSpotifyLibraryAuth.webEngineHarvester = {
            order += "webengine"
            null
        }

        val actual = DesktopSpotifyLibraryAuth.harvestToken("dummy-sp-dc")

        assertEquals(expected, actual)
        assertEquals(listOf("chromium"), order)
    }

    @Test
    fun harvestTokenFallsBackToWebEngineWhenChromiumFails() = runBlocking {
        val order = mutableListOf<String>()
        val expected = DesktopSpotifyLibraryAuth.HarvestedToken("tok-fx", Long.MAX_VALUE, null)
        DesktopSpotifyLibraryAuth.fxStartedProvider = { false }
        DesktopSpotifyLibraryAuth.chromiumAvailableProvider = { true }
        DesktopSpotifyLibraryAuth.chromiumHarvester = {
            order += "chromium"
            null
        }
        DesktopSpotifyLibraryAuth.webEngineHarvester = {
            order += "webengine"
            expected
        }

        val actual = DesktopSpotifyLibraryAuth.harvestToken("dummy-sp-dc")

        assertEquals(expected, actual)
        assertEquals(listOf("chromium", "webengine"), order)
    }

    @Test
    fun harvestTokenPrefersWebEngineWhenFxAlreadyStarted() = runBlocking {
        val order = mutableListOf<String>()
        val expected = DesktopSpotifyLibraryAuth.HarvestedToken("tok-fx", Long.MAX_VALUE, null)
        DesktopSpotifyLibraryAuth.fxStartedProvider = { true }
        DesktopSpotifyLibraryAuth.chromiumAvailableProvider = { true }
        DesktopSpotifyLibraryAuth.webEngineHarvester = {
            order += "webengine"
            expected
        }
        DesktopSpotifyLibraryAuth.chromiumHarvester = {
            order += "chromium"
            null
        }

        val actual = DesktopSpotifyLibraryAuth.harvestToken("dummy-sp-dc")

        assertEquals(expected, actual)
        assertEquals(listOf("webengine"), order)
    }

    @Test
    fun accessTokenHarvestSurvivesCallerCancellationAndCachesForNextCaller() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<DesktopSpotifyLibraryAuth.HarvestedToken>()
        val harvestCount = AtomicInteger(0)
        DesktopSpotifyLibraryAuth.fxStartedProvider = { false }
        DesktopSpotifyLibraryAuth.chromiumAvailableProvider = { true }
        DesktopSpotifyLibraryAuth.chromiumHarvester = {
            harvestCount.incrementAndGet()
            started.complete(Unit)
            release.await()
        }

        val firstCaller = launch {
            DesktopSpotifyLibraryAuth.accessToken("sp-dc-cancel-test")
        }
        started.await()
        // Simulate Now Playing Details LaunchedEffect cancelling mid-harvest.
        firstCaller.cancel()
        firstCaller.join()

        release.complete(
            DesktopSpotifyLibraryAuth.HarvestedToken("tok-survived", System.currentTimeMillis() + 600_000L, "cid"),
        )

        val secondCallerToken = DesktopSpotifyLibraryAuth.accessToken("sp-dc-cancel-test")
        assertEquals("tok-survived", secondCallerToken)
        assertEquals(1, harvestCount.get(), "Cancelled caller must not force a duplicate harvest")
    }

    @Test
    fun concurrentAccessTokenCallersShareSingleFlightHarvest() = runBlocking {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<DesktopSpotifyLibraryAuth.HarvestedToken>()
        val harvestCount = AtomicInteger(0)
        DesktopSpotifyLibraryAuth.fxStartedProvider = { false }
        DesktopSpotifyLibraryAuth.chromiumAvailableProvider = { true }
        DesktopSpotifyLibraryAuth.chromiumHarvester = {
            harvestCount.incrementAndGet()
            started.complete(Unit)
            release.await()
        }

        val callerA = async { DesktopSpotifyLibraryAuth.accessToken("sp-dc-shared-test") }
        started.await()
        val callerB = async { DesktopSpotifyLibraryAuth.accessToken("sp-dc-shared-test") }

        release.complete(
            DesktopSpotifyLibraryAuth.HarvestedToken("tok-shared", System.currentTimeMillis() + 600_000L, "cid"),
        )

        assertEquals("tok-shared", callerA.await())
        assertEquals("tok-shared", callerB.await())
        assertEquals(1, harvestCount.get())
    }

    @Test
    fun harvestTokenRemembersWebEngineFailureInSession() = runBlocking {
        val order = mutableListOf<String>()
        val expected = DesktopSpotifyLibraryAuth.HarvestedToken("tok-chr", Long.MAX_VALUE, null)
        DesktopSpotifyLibraryAuth.fxStartedProvider = { true }
        DesktopSpotifyLibraryAuth.chromiumAvailableProvider = { true }
        DesktopSpotifyLibraryAuth.webEngineHarvester = {
            order += "webengine"
            null
        }
        DesktopSpotifyLibraryAuth.chromiumHarvester = {
            order += "chromium"
            expected
        }

        assertEquals(expected, DesktopSpotifyLibraryAuth.harvestToken("dummy-sp-dc"))
        assertEquals(expected, DesktopSpotifyLibraryAuth.harvestToken("dummy-sp-dc"))
        assertEquals(listOf("webengine", "chromium", "chromium"), order)
    }
}

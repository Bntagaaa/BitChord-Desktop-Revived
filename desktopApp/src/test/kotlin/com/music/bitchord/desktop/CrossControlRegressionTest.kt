package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectClientFrame
import com.music.bitchord.data.connect.ConnectPairRequest
import com.music.bitchord.data.connect.ConnectPairResponse
import com.music.bitchord.data.connect.ConnectPlaybackState
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.ConnectQueueState
import com.music.bitchord.data.connect.ConnectServerFrame
import com.music.bitchord.data.connect.ConnectTrack
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class CrossControlRegressionTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private class FakeDelegate : ConnectPlaybackDelegate {
        val actions = mutableListOf<String>()
        var state = ConnectPlaybackState(
            queueIndex = 0,
            track = ConnectTrack(videoId = "track1", title = "Song A", artist = "Artist", durationMs = 210_000L),
            isPlaying = true,
            positionMs = 45_000L,
            durationMs = 210_000L,
            volume = 0.8f,
        )
        var queue = ConnectQueueState(index = 0, items = listOfNotNull(state.track))

        override fun currentPlaybackState(): ConnectPlaybackState = state
        override fun currentQueueState(): ConnectQueueState = queue
        override fun play() { actions += "play"; state = state.copy(isPlaying = true) }
        override fun pause() { actions += "pause"; state = state.copy(isPlaying = false) }
        override fun togglePlayPause() { actions += "toggle"; state = state.copy(isPlaying = !state.isPlaying) }
        override fun seek(positionMs: Long) { actions += "seek:$positionMs"; state = state.copy(positionMs = positionMs) }
        override fun next() { actions += "next" }
        override fun previous() { actions += "previous" }
        override fun setVolume(volume: Float) { actions += "volume:$volume"; state = state.copy(volume = volume) }
        override fun setRepeat(repeatMode: String) { actions += "repeat:$repeatMode"; state = state.copy(repeatMode = repeatMode) }
        override fun setShuffle(shuffle: Boolean) { actions += "shuffle:$shuffle"; state = state.copy(shuffle = shuffle) }
        override fun loadQueue(tracks: List<ConnectTrack>, index: Int, positionMs: Long, play: Boolean, repeatMode: String?) {
            actions += "loadQueue"
        }
        override fun updateUpcoming(tracks: List<ConnectTrack>) { actions += "updateUpcoming" }
        override fun jumpTo(videoId: String, index: Int?, positionMs: Long, play: Boolean) { actions += "jumpTo:$videoId" }
    }

    private class FakeCommandRunner(
        private val existingCommands: Set<String>,
        private val handler: (List<String>) -> CommandExecutionResult,
    ) : DiagnosticCommandRunner {
        override suspend fun run(command: List<String>, timeoutMs: Long): CommandExecutionResult = handler(command)
        override fun commandExists(name: String): Boolean = name in existingCommands
    }

    @Test
    fun reopeningOnlyRestoresTheSelectedIdleRoute() {
        val disconnected = com.music.bitchord.data.connect.CrossControlConnectionState.DISCONNECTED
        fun restore(id: String? = "selected", enabled: Boolean = true, busy: Boolean = false, incoming: Boolean = false) =
            com.music.bitchord.data.connect.canRestoreRemoteOutput(id, enabled, disconnected, busy, incoming)
        assertTrue(restore())
        assertFalse(restore(id = null))
        assertFalse(restore(enabled = false))
        assertFalse(restore(busy = true))
        assertFalse(restore(incoming = true))
        assertFalse(com.music.bitchord.data.connect.canRestoreRemoteOutput(
            "selected", true, com.music.bitchord.data.connect.CrossControlConnectionState.CONNECTING, false, false,
        ))
    }

    @Test
    fun brokenSocketInvalidatesRouteBeforeTheCommandReturns() = kotlinx.coroutines.runBlocking {
        for (action in listOf("play", "pause", "seek")) {
            var connected = true
            com.music.bitchord.data.connect.sendOnSession(
                send = { throw java.io.IOException("closed during $action") },
                onFailure = { connected = false },
            )
            assertFalse(connected)
        }
    }

    @Test
    fun repeatedReconnectsDoNotLeakSessionsAndPreserveDesktopPlayback() = runBlocking {
        val delegate = FakeDelegate()
        val server = DesktopConnectServer(
            deviceId = "pc-reg-1",
            initialDeviceName = "Desktop Reg",
            appVersion = "1.10.2",
            preferredPort = 0,
            enableMdns = false,
            initialPin = "654321",
            delegate = delegate,
        )
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            server.start()
            val port = server.snapshot.value.port
            val pairRes = client.post("http://127.0.0.1:$port/connect/pair") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ConnectPairRequest(pin = "654321", clientId = "pixel-7", clientName = "Pixel 7")))
            }
            assertEquals(HttpStatusCode.OK, pairRes.status)
            val token = json.decodeFromString<ConnectPairResponse>(pairRes.bodyAsText()).token

            // Scenario D: 20 connect / disconnect cycles
            repeat(20) { cycle ->
                client.webSocket(
                    urlString = "ws://127.0.0.1:$port/connect/ws",
                    request = { header(HttpHeaders.Authorization, "Bearer $token") },
                ) {
                    val welcomeText = withTimeout(3_000L) { (incoming.receive() as Frame.Text).readText() }
                    val welcome = json.decodeFromString<ConnectServerFrame>(welcomeText)
                    assertEquals(ConnectProtocol.FRAME_WELCOME, welcome.type)
                    assertNotNull(welcome.sessionId)
                    // Without a return listener, the requested move fails on the existing
                    // session; play and pause below must still reach the original owner.
                    val move = ConnectClientFrame.control(ConnectProtocol.ACTION_PLAY_ON_CONTROLLER)
                        .copy(sessionId = welcome.sessionId, sessionEpoch = welcome.sessionEpoch, commandId = "move-$cycle")
                    send(Frame.Text(json.encodeToString(move)))
                    withTimeout(3_000L) {
                        var response: ConnectServerFrame
                        do {
                            response = json.decodeFromString((incoming.receive() as Frame.Text).readText())
                        } while (response.commandId != move.commandId)
                        assertEquals("no_return_route", response.error)
                    }
                    for (action in listOf(ConnectProtocol.ACTION_PAUSE, ConnectProtocol.ACTION_PLAY)) {
                        val id = "$cycle-$action"
                        val control = ConnectClientFrame.control(action).copy(
                            sessionId = welcome.sessionId, sessionEpoch = welcome.sessionEpoch,
                            commandId = id, clientMs = cycle.toLong(),
                        )
                        send(Frame.Text(json.encodeToString(control)))
                        withTimeout(3_000L) {
                            var receipt: ConnectServerFrame
                            do {
                                receipt = json.decodeFromString((incoming.receive() as Frame.Text).readText())
                            } while (receipt.commandId != id)
                            if (action == ConnectProtocol.ACTION_PAUSE) assertEquals(ConnectProtocol.FRAME_PAUSED, receipt.type)
                            else assertEquals(true, receipt.state?.isPlaying)
                        }
                    }
                    assertTrue(welcome.sessionEpoch >= cycle + 1)
                    assertEquals(210_000L, welcome.state?.effectiveDurationMs())
                }
                // Wait briefly for server cleanup
                var cleared = false
                for (i in 0 until 20) {
                    if (server.snapshot.value.connectedClients.isEmpty()) {
                        cleared = true
                        break
                    }
                    delay(25L)
                }
                assertTrue(cleared, "Session leaked on cycle $cycle")
            }

            // Scenario A: desktop playback remains intact and valid after client closes
            assertTrue(delegate.state.isPlaying)
            assertEquals(210_000L, delegate.state.durationMs)
            assertEquals(45_000L, delegate.state.positionMs)
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun movingOutputKeepsAControlConnectionAndDesktopPlayTargetsOnlyThePhone() = runBlocking {
        val pcPlayer = FakeDelegate().apply { state = state.copy(isPlaying = false) }
        val phonePlayer = FakeDelegate().apply { state = state.copy(isPlaying = false) }
        val token = "pair-for-output-switch"
        val reverse = java.security.MessageDigest.getInstance("SHA-256")
            .digest(("BitChord reverse route v1/" + token).toByteArray()).joinToString("") { "%02x".format(it) }
        val phoneId = "phone-switch-" + java.util.UUID.randomUUID()
        val pc = DesktopConnectServer("pc-switch", "PC", "test", preferredPort = 0, enableMdns = false,
            initialPairedClients = listOf(ConnectPairedClient("phone-client", "Phone", token = token)), delegate = pcPlayer)
        val phone = DesktopConnectServer(phoneId, "Phone", "test", preferredPort = 0, enableMdns = false,
            initialPairedClients = listOf(ConnectPairedClient("pc-client", "PC", token = reverse)), delegate = phonePlayer,
            controlledDeviceId = { null })
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            phone.start()
            pc.start()
            client.webSocket(urlString = "ws://127.0.0.1:${pc.snapshot.value.port}/connect/ws", request = {
                header(HttpHeaders.Authorization, "Bearer $token")
                header("X-BitChord-Receiver-Id", phoneId)
                header("X-BitChord-Receiver-Port", phone.snapshot.value.port.toString())
            }) {
                val welcome = json.decodeFromString<ConnectServerFrame>((incoming.receive() as Frame.Text).readText())
                assertTrue(welcome.canReturnOutput)
                send(Frame.Text(json.encodeToString(ConnectClientFrame.control(ConnectProtocol.ACTION_PLAY_ON_CONTROLLER)
                    .copy(sessionId = welcome.sessionId, sessionEpoch = welcome.sessionEpoch, commandId = "switch"))))
                withTimeout(5000L) { while (PhoneConnectController.state.value.connectedDeviceId != phoneId) delay(10L) }
                assertEquals(1, pc.snapshot.value.connectedClients.size)
                assertEquals(1, phone.snapshot.value.connectedClients.size)

                // A play still in flight on the previous link cannot reactivate the laptop.
                send(Frame.Text(json.encodeToString(ConnectClientFrame.control(ConnectProtocol.ACTION_PLAY).copy(commandId = "late-play"))))
                withTimeout(3000L) {
                    var response: ConnectServerFrame
                    do { response = json.decodeFromString((incoming.receive() as Frame.Text).readText()) }
                    while (response.commandId != "late-play")
                    assertEquals("owner_changed", response.error)
                }
                PhoneConnectController.play()
                withTimeout(3000L) { while (!PhoneConnectController.remote.value.isPlaying) delay(10L) }
                assertTrue(phonePlayer.state.isPlaying)
                assertFalse(pcPlayer.state.isPlaying)
                phonePlayer.pause()
                phone.notifyPlaybackChanged()
                withTimeout(3000L) { while (PhoneConnectController.remote.value.isPlaying) delay(10L) }
                assertTrue(pcPlayer.actions.isEmpty())
            }
        } finally {
            PhoneConnectController.disconnect(false)
            PhoneConnectController.forgetDevice(phoneId)
            client.close()
            pc.stop()
            phone.stop()
        }
    }

    @Test
    fun staleSessionEpochAndDuplicateCommandIdsAreRejected() = runBlocking {
        val delegate = FakeDelegate()
        val server = DesktopConnectServer(
            deviceId = "pc-reg-2",
            initialDeviceName = "Desktop Reg 2",
            appVersion = "1.10.2",
            preferredPort = 0,
            enableMdns = false,
            initialPin = "112233",
            delegate = delegate,
        )
        val client = HttpClient(CIO) { install(WebSockets) }
        try {
            server.start()
            val port = server.snapshot.value.port
            val pairRes = client.post("http://127.0.0.1:$port/connect/pair") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(ConnectPairRequest(pin = "112233", clientId = "pixel-8", clientName = "Pixel 8")))
            }
            val token = json.decodeFromString<ConnectPairResponse>(pairRes.bodyAsText()).token

            client.webSocket(
                urlString = "ws://127.0.0.1:$port/connect/ws",
                request = { header(HttpHeaders.Authorization, "Bearer $token") },
            ) {
                val welcome = json.decodeFromString<ConnectServerFrame>(
                    withTimeout(3_000L) { (incoming.receive() as Frame.Text).readText() },
                )
                val sid = welcome.sessionId!!
                val epoch = welcome.sessionEpoch

                // Stale epoch command must be ignored
                send(
                    Frame.Text(
                        json.encodeToString(
                            ConnectClientFrame.control(ConnectProtocol.ACTION_PAUSE)
                                .copy(sessionId = sid, sessionEpoch = epoch - 1, commandId = "cmd-stale"),
                        ),
                    ),
                )
                // Duplicate commandId must execute only once
                val seekFrame = ConnectClientFrame.control(ConnectProtocol.ACTION_SEEK, positionMs = 99_000L)
                    .copy(sessionId = sid, sessionEpoch = epoch, commandId = "cmd-dup-1")
                send(Frame.Text(json.encodeToString(seekFrame)))
                send(Frame.Text(json.encodeToString(seekFrame)))

                // Sync to ensure server processed prior frames
                send(Frame.Text(json.encodeToString(ConnectClientFrame.sync())))
                withTimeout(3_000L) { incoming.receive() }
            }
            assertEquals(listOf("seek:99000"), delegate.actions)
            assertTrue(delegate.state.isPlaying)
        } finally {
            client.close()
            server.stop()
        }
    }

    @Test
    fun unknownDiagnosticsAndChangedPortsAlwaysTriggerAnotherInspection() {
        val ok = NetworkDiagnosticResult(
            osName = "Windows", interfaceAvailable = true, localAddresses = listOf("192.168.1.2"),
            listenerRunning = true, listeningPort = 17420, mdnsActive = true, discoveryAvailable = true,
            firewall = FirewallDiagnosticResult(FirewallOutcome.ALLOWED, true, "Windows", summary = "Allowed"),
            failureCategory = com.music.bitchord.data.connect.ConnectFailureReason.NONE, checkedAtMs = 1000L,
        )
        fun reusable(result: NetworkDiagnosticResult, port: Int = 17420) =
            result.canReuse(port, true, true, ok.localAddresses, ok.failureCategory, 1001L)
        assertTrue(reusable(ok))
        assertFalse(reusable(ok.copy(firewall = ok.firewall.copy(outcome = FirewallOutcome.UNKNOWN))))
        assertFalse(reusable(ok, port = 17422))
    }

    @Test
    fun windowsRunnerCanReadItsActiveFirewallPolicy() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Windows")) return@runBlocking
        val netsh = SystemDiagnosticCommandRunner.run(
            listOf("netsh", "advfirewall", "firewall", "show", "rule", "name=all", "dir=in"), 20_000L,
        )
        assertEquals(0, netsh.exitCode, netsh.stderr)
        val result = PlatformCrossControlDiagnostics().inspectWindowsFirewall(17420, 17421)
        assertTrue(result.outcome != FirewallOutcome.UNKNOWN, result.summary + " " + result.details.joinToString())
        assertFalse(result.activeProfileOrZone.isNullOrBlank())
    }

    @Test
    fun windowsRuleInspectionUsesPhysicalProfilesAndNumericRuleValues() = runBlocking {
        if (!System.getProperty("os.name").startsWith("Windows")) return@runBlocking
        suspend fun inspect(enabled: Int, protocol: Int, action: Int): FirewallOutcome {
            val fixture = $$"""
                function Get-NetAdapter { [pscustomobject]@{Status='Up';ifIndex=5} }
                function Get-NetConnectionProfile {
                    [pscustomobject]@{InterfaceIndex=9;NetworkCategory=0}
                    [pscustomobject]@{InterfaceIndex=5;NetworkCategory=1}
                }
                $policy = [pscustomobject]@{CurrentProfileTypes=6;Rules=@(
                    [pscustomobject]@{Direction=1;Profiles=4;Enabled=1;Action=0;Protocol=256;Name='BitChord VPN'},
                    [pscustomobject]@{Direction=1;Profiles=2;Enabled=$$enabled;Action=$$action;Protocol=$$protocol;Name='BitChord'}
                )}
                $policy | Add-Member ScriptMethod FirewallEnabled { param($profile) $true }
                $policy | Add-Member ScriptMethod DefaultInboundAction { param($profile) 0 }
            """.trimIndent()
            val runner = object : DiagnosticCommandRunner {
                override fun commandExists(name: String) = true
                override suspend fun run(command: List<String>, timeoutMs: Long): CommandExecutionResult {
                    val script = command.last().replace("New-Object -ComObject HNetCfg.FwPolicy2", "New-Object PSObject")
                        .replace("\$mask = \$policy.CurrentProfileTypes", fixture + "\n\$mask = \$policy.CurrentProfileTypes")
                    val result = SystemDiagnosticCommandRunner.run(command.dropLast(1) + script, timeoutMs)
                    assertEquals(0, result.exitCode, result.stderr)
                    return result
                }
            }
            return PlatformCrossControlDiagnostics(runner = runner).inspectWindowsFirewall(17420, 17421).outcome
        }
        assertEquals(FirewallOutcome.BLOCKED, inspect(0, 256, 1))
        assertEquals(FirewallOutcome.BLOCKED, inspect(1, 256, 0))
        assertEquals(FirewallOutcome.ALLOWED, inspect(1, 256, 1))
        assertEquals(FirewallOutcome.POTENTIALLY_BLOCKED, inspect(1, 6, 1))
    }

    @Test
    fun windowsFirewallDiagnosticsClassifiesAllowedBlockedPotentiallyBlockedAndRepair() = runBlocking {
        // 1. Allowed
        val allowedDiag = PlatformCrossControlDiagnostics(
            runner = FakeCommandRunner(emptySet()) {
                CommandExecutionResult(
                    0,
                    """{"profileName":"Private","firewallEnabled":true,"defaultInboundAction":"Block","hasBlockRule":false,"hasAllowRule":true,"matchedRules":["BitChord [Allow]"]}""",
                    "",
                )
            },
            osNameProvider = { "Windows 11" },
            executablePathProvider = { """C:\Program Files\BitChord\BitChord.exe""" },
        )
        assertEquals(FirewallOutcome.ALLOWED, allowedDiag.inspectFirewall(17420, 17421).outcome)

        // 2. Explicit block rule
        val blockedDiag = PlatformCrossControlDiagnostics(
            runner = FakeCommandRunner(emptySet()) {
                CommandExecutionResult(
                    0,
                    """{"profileName":"Private","firewallEnabled":true,"defaultInboundAction":"Block","hasBlockRule":true,"hasAllowRule":false,"matchedRules":["Block BitChord [Block]"]}""",
                    "",
                )
            },
            osNameProvider = { "Windows 11" },
            executablePathProvider = { """C:\Program Files\BitChord\BitChord.exe""" },
        )
        val blockedRes = blockedDiag.inspectFirewall(17420, 17421)
        assertEquals(FirewallOutcome.BLOCKED, blockedRes.outcome)
        assertTrue(blockedRes.repairSupported)

        // 3. Potentially blocked
        val potDiag = PlatformCrossControlDiagnostics(
            runner = FakeCommandRunner(emptySet()) {
                CommandExecutionResult(
                    0,
                    """{"profileName":"Public","firewallEnabled":true,"defaultInboundAction":"Block","hasBlockRule":false,"hasAllowRule":false,"matchedRules":[]}""",
                    "",
                )
            },
            osNameProvider = { "Windows 11" },
            executablePathProvider = { null },
        )
        assertEquals(FirewallOutcome.POTENTIALLY_BLOCKED, potDiag.inspectFirewall(17420, 17421).outcome)

        // 4. UAC cancelled repair
        val cancelDiag = PlatformCrossControlDiagnostics(
            runner = FakeCommandRunner(emptySet()) {
                CommandExecutionResult(1, "", "The operation was canceled by the user.")
            },
            osNameProvider = { "Windows 11" },
            executablePathProvider = { null },
        )
        val repairCancel = cancelDiag.repairFirewall(17420, 17421)
        assertFalse(repairCancel.success)
        assertTrue(repairCancel.cancelled)
    }

    @Test
    fun linuxFirewallDiagnosticsHandlesUfwFirewalldNftablesAndPermissionDenied() = runBlocking {
        // 1. UFW active without rules -> POTENTIALLY_BLOCKED
        val ufwPot = PlatformCrossControlDiagnostics(
            runner = FakeCommandRunner(setOf("ufw", "pkexec")) {
                CommandExecutionResult(0, "Status: active\n\nTo Action From\n-- ------ ----\n22/tcp ALLOW Anywhere", "")
            },
            osNameProvider = { "Linux" },
        )
        val ufwRes = ufwPot.inspectFirewall(17420, 17421)
        assertEquals(FirewallOutcome.POTENTIALLY_BLOCKED, ufwRes.outcome)
        assertEquals("UFW", ufwRes.managerName)
        assertTrue(ufwRes.repairSupported)

        // 2. firewalld active with ports allowed -> ALLOWED
        val fwAllowed = PlatformCrossControlDiagnostics(
            runner = FakeCommandRunner(setOf("firewall-cmd", "pkexec")) { cmd ->
                when {
                    "--state" in cmd -> CommandExecutionResult(0, "running\n", "")
                    "--get-active-zones" in cmd -> CommandExecutionResult(0, "home\n  interfaces: wlan0\n", "")
                    "--list-ports" in cmd -> CommandExecutionResult(0, "17420/tcp 17421/udp\n", "")
                    else -> CommandExecutionResult(1, "", "")
                }
            },
            osNameProvider = { "Linux" },
        )
        assertEquals(FirewallOutcome.ALLOWED, fwAllowed.inspectFirewall(17420, 17421).outcome)

        // 3. nftables drop policy without port -> POTENTIALLY_BLOCKED (manual)
        val nftDiag = PlatformCrossControlDiagnostics(
            runner = FakeCommandRunner(setOf("ufw", "nft")) { cmd ->
                if (cmd.first() == "ufw") return@FakeCommandRunner CommandExecutionResult(0, "Status: inactive", "")
                CommandExecutionResult(0, "table inet filter {\n chain input {\n type filter hook input priority 0; policy drop;\n }\n}", "")
            },
            osNameProvider = { "Linux" },
        )
        val nftRes = nftDiag.inspectFirewall(17420, 17421)
        assertEquals(FirewallOutcome.POTENTIALLY_BLOCKED, nftRes.outcome)
        assertFalse(nftRes.repairSupported)

        // 4. Permission denied -> PERMISSION_REQUIRED
        val permDiag = PlatformCrossControlDiagnostics(
            runner = FakeCommandRunner(setOf("ufw")) {
                CommandExecutionResult(1, "", "ERROR: You need to be root to run this script")
            },
            osNameProvider = { "Linux" },
        )
        assertEquals(FirewallOutcome.PERMISSION_REQUIRED, permDiag.inspectFirewall(17420, 17421).outcome)
    }
}

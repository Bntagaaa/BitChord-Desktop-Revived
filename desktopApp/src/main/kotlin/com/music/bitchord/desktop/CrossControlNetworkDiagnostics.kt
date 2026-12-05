package com.music.bitchord.desktop

import com.music.bitchord.data.connect.ConnectFailureReason
import com.music.bitchord.data.connect.ConnectProtocol
import com.music.bitchord.data.connect.CrossControlConnectionState
import com.music.bitchord.data.connect.CrossControlLog
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.concurrent.TimeUnit

internal enum class FirewallOutcome {
    ALLOWED,
    BLOCKED,
    POTENTIALLY_BLOCKED,
    UNKNOWN,
    NOT_SUPPORTED,
    PERMISSION_REQUIRED;

    fun label(): String = when (this) {
        ALLOWED -> "Allowed"
        BLOCKED -> "Blocked"
        POTENTIALLY_BLOCKED -> "Potentially blocked"
        UNKNOWN -> "Unknown"
        NOT_SUPPORTED -> "Not supported"
        PERMISSION_REQUIRED -> "Permission required"
    }
}

internal data class FirewallDiagnosticResult(
    val outcome: FirewallOutcome,
    val firewallEnabled: Boolean?,
    val managerName: String,
    val activeProfileOrZone: String? = null,
    val summary: String,
    val details: List<String> = emptyList(),
    val repairSupported: Boolean = false,
    val repairLabel: String = "Allow BitChord",
    val manualInstructions: String? = null,
    val checkedAtMs: Long = System.currentTimeMillis(),
)

internal data class NetworkDiagnosticResult(
    val osName: String,
    val interfaceAvailable: Boolean,
    val localAddresses: List<String>,
    val listenerRunning: Boolean,
    val listeningPort: Int,
    val mdnsActive: Boolean,
    val discoveryAvailable: Boolean,
    val firewall: FirewallDiagnosticResult,
    val failureCategory: ConnectFailureReason,
    val checkedAtMs: Long = System.currentTimeMillis(),
)

internal data class FirewallRepairResult(
    val success: Boolean,
    val cancelled: Boolean = false,
    val requiresManual: Boolean = false,
    val message: String,
    val updatedDiagnostic: FirewallDiagnosticResult? = null,
)

internal data class CommandExecutionResult(
    val exitCode: Int,
    val stdout: String,
    val stderr: String,
    val timedOut: Boolean = false,
)

internal interface DiagnosticCommandRunner {
    suspend fun run(command: List<String>, timeoutMs: Long = 7_000L): CommandExecutionResult
    fun commandExists(name: String): Boolean
}

internal object SystemDiagnosticCommandRunner : DiagnosticCommandRunner {
    override suspend fun run(command: List<String>, timeoutMs: Long): CommandExecutionResult =
        withContext(Dispatchers.IO) {
            runCatching {
                // Windows PowerShell reparses -Command text from the native command line.
                // Pass UTF-16LE to preserve quotes in rule names, paths and JSON expressions.
                val args = if (command.firstOrNull().equals("powershell.exe", ignoreCase = true) &&
                    command.getOrNull(command.lastIndex - 1) == "-Command"
                ) {
                    val encoded = java.util.Base64.getEncoder().encodeToString(command.last().toByteArray(Charsets.UTF_16LE))
                    command.dropLast(2) + listOf("-EncodedCommand", encoded)
                } else command
                val process = ProcessBuilder(args)
                    .redirectErrorStream(false)
                    .start()
                val stdoutRead = async { process.inputStream.bufferedReader().use { it.readText() } }
                val stderrRead = async { process.errorStream.bufferedReader().use { it.readText() } }
                val finished = process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                if (!finished) {
                    process.destroyForcibly()
                    return@runCatching CommandExecutionResult(
                        exitCode = -1,
                        stdout = "",
                        stderr = "Command timed out after ${timeoutMs}ms",
                        timedOut = true,
                    )
                }
                val stdout = stdoutRead.await()
                val stderr = stderrRead.await()
                CommandExecutionResult(
                    exitCode = process.exitValue(),
                    stdout = stdout,
                    stderr = stderr,
                )
            }.getOrElse { err ->
                CommandExecutionResult(
                    exitCode = -1,
                    stdout = "",
                    stderr = err.message ?: err.javaClass.simpleName,
                )
            }
        }

    override fun commandExists(name: String): Boolean {
        val path = System.getenv("PATH").orEmpty()
        val sep = File.pathSeparatorChar
        return path.split(sep).any { dir ->
            dir.isNotBlank() && File(dir, name).let { it.exists() && it.canExecute() }
        }
    }
}

internal interface CrossControlNetworkDiagnostics {
    suspend fun inspect(
        tcpPort: Int,
        udpDiscoveryPort: Int = ConnectProtocol.DISCOVERY_PORT,
        listenerRunning: Boolean,
        mdnsActive: Boolean,
        localAddresses: List<String>,
        failureCategory: ConnectFailureReason,
    ): NetworkDiagnosticResult

    suspend fun inspectFirewall(
        tcpPort: Int,
        udpDiscoveryPort: Int = ConnectProtocol.DISCOVERY_PORT,
    ): FirewallDiagnosticResult

    suspend fun repairFirewall(
        tcpPort: Int,
        udpDiscoveryPort: Int = ConnectProtocol.DISCOVERY_PORT,
        allowPublicProfile: Boolean = false,
    ): FirewallRepairResult
}

internal class PlatformCrossControlDiagnostics(
    private val runner: DiagnosticCommandRunner = SystemDiagnosticCommandRunner,
    private val osNameProvider: () -> String = { System.getProperty("os.name").orEmpty() },
    private val executablePathProvider: () -> String? = {
        ProcessHandle.current().info().command().orElse(null)
    },
) : CrossControlNetworkDiagnostics {

    @Serializable
    private data class WindowsFwInspectJson(
        val profileName: String = "",
        val firewallEnabled: Boolean = false,
        val defaultInboundAction: String = "",
        val hasBlockRule: Boolean = false,
        val hasAllowRule: Boolean = false,
        val matchedRules: List<String> = emptyList(),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    override suspend fun inspect(
        tcpPort: Int,
        udpDiscoveryPort: Int,
        listenerRunning: Boolean,
        mdnsActive: Boolean,
        localAddresses: List<String>,
        failureCategory: ConnectFailureReason,
    ): NetworkDiagnosticResult {
        val fw = inspectFirewall(tcpPort = tcpPort, udpDiscoveryPort = udpDiscoveryPort)
        val os = osNameProvider()
        CrossControlLog.record(
            CrossControlLog.CAT_FIREWALL,
            "Diagnostics inspected ($os): firewall=${fw.outcome.name}, manager=${fw.managerName}, listener=$listenerRunning:$tcpPort",
        )
        return NetworkDiagnosticResult(
            osName = os,
            interfaceAvailable = localAddresses.isNotEmpty(),
            localAddresses = localAddresses,
            listenerRunning = listenerRunning,
            listeningPort = tcpPort,
            mdnsActive = mdnsActive,
            discoveryAvailable = mdnsActive || listenerRunning,
            firewall = fw,
            failureCategory = failureCategory,
        )
    }

    override suspend fun inspectFirewall(tcpPort: Int, udpDiscoveryPort: Int): FirewallDiagnosticResult {
        val os = osNameProvider().lowercase()
        return when {
            "win" in os -> inspectWindowsFirewall(tcpPort, udpDiscoveryPort)
            "linux" in os -> inspectLinuxFirewall(tcpPort, udpDiscoveryPort)
            else -> FirewallDiagnosticResult(
                outcome = FirewallOutcome.NOT_SUPPORTED,
                firewallEnabled = null,
                managerName = osNameProvider().ifBlank { "Unsupported OS" },
                summary = "Automatic firewall inspection is not required or supported on this OS.",
            )
        }
    }

    override suspend fun repairFirewall(
        tcpPort: Int,
        udpDiscoveryPort: Int,
        allowPublicProfile: Boolean,
    ): FirewallRepairResult {
        if (tcpPort !in 1..65535 || udpDiscoveryPort !in 1..65535) {
            return FirewallRepairResult(
                success = false,
                requiresManual = true,
                message = "Invalid port number for firewall repair.",
            )
        }
        val os = osNameProvider().lowercase()
        return when {
            "win" in os -> repairWindowsFirewall(tcpPort, udpDiscoveryPort, allowPublicProfile)
            "linux" in os -> repairLinuxFirewall(tcpPort, udpDiscoveryPort)
            else -> FirewallRepairResult(
                success = false,
                requiresManual = true,
                message = "Automatic firewall repair is only supported on Windows and Linux.",
            )
        }
    }

    // ---- Windows Defender Firewall ---------------------------------------------

    internal suspend fun inspectWindowsFirewall(tcpPort: Int, udpDiscoveryPort: Int): FirewallDiagnosticResult {
        val exePath = executablePathProvider().orEmpty().replace("'", "''")
        val physicalProfiles = $$"""
            $physical = @(Get-NetAdapter -Physical -ErrorAction SilentlyContinue | Where-Object Status -eq 'Up' | ForEach-Object ifIndex)
            $lanMask = 0
            Get-NetConnectionProfile -ErrorAction SilentlyContinue | Where-Object { $physical -contains $_.InterfaceIndex } | ForEach-Object {
                $lanMask = $lanMask -bor @(4,2,1)[[int]$_.NetworkCategory]
            }
            if (($lanMask -band $mask) -ne 0) { $mask = $lanMask -band $mask }
        """.trimIndent()
        val script = $$"""
            $ErrorActionPreference = 'Stop'
            $policy = New-Object -ComObject HNetCfg.FwPolicy2
            $mask = $policy.CurrentProfileTypes
            $$physicalProfiles
            $exe = '$$exePath'
            $rules = @($policy.Rules | Where-Object { $_.Direction -eq 1 })
            $matched = @()
            $names = @()
            $blocked = $false
            $enabled = $false
            $allAllowed = $true
            foreach ($profile in @(1,2,4)) {
                if (-not ($mask -band $profile)) { continue }
                $names += @{1='Domain';2='Private';4='Public'}[$profile]
                if (-not $policy.FirewallEnabled($profile)) { continue }
                $enabled = $true
                $tcp = $false
                $udp = $false
                $disabled = $false
                foreach ($r in $rules) {
                    if (-not ($r.Profiles -band $profile)) { continue }
                    if ($r.Protocol -notin @(6,17,256)) { continue }
                    $program = [Environment]::ExpandEnvironmentVariables([string]$r.ApplicationName)
                    $app = ($exe -and $program -eq $exe) -or ([IO.Path]::GetFileName($program) -ieq 'BitChord.exe')
                    if ($program -and -not $app) { continue }
                    if ($r.ServiceName -and $r.ServiceName -ne '*') { continue }
                    $named = $app -or $r.Name -like '*BitChord*'
                    $ports = ([string]$r.LocalPorts) -split ','
                    $any = $named -and (!$r.LocalPorts -or $ports -contains '*')
                    $t = ($r.Protocol -in @(6,256)) -and ($any -or $ports -contains '$$tcpPort')
                    $u = ($r.Protocol -in @(17,256)) -and ($any -or $ports -contains '$$udpDiscoveryPort')
                    if (!$t -and !$u) { continue }
                    $matched += "$($r.Name) [enabled=$($r.Enabled), action=$($r.Action)]"
                    if (!$r.Enabled) { if ($named -and $r.Action -eq 1) { $disabled = $true }; continue }
                    $remote = [string]$r.RemoteAddresses
                    if ($remote -and $remote -ne '*' -and $remote -notmatch '(?i)LocalSubnet') { continue }
                    if ($r.Action -eq 0) { $blocked = $true; continue }
                    $tcp = $tcp -or $t
                    $udp = $udp -or $u
                }
                if ($disabled -and !($tcp -and $udp)) { $blocked = $true }
                if (!($tcp -and $udp) -and $policy.DefaultInboundAction($profile) -ne 1) { $allAllowed = $false }
            }
            if (!$names.Count) { throw 'No active firewall profile' }
            [PSCustomObject]@{
                profileName = $names -join ','
                firewallEnabled = $enabled
                defaultInboundAction = 'NotConfigured'
                hasBlockRule = $blocked
                hasAllowRule = $allAllowed
                matchedRules = @($matched | Select-Object -Unique)
            } | ConvertTo-Json -Compress
        """.trimIndent()

        suspend fun query(policyScript: String) = runner.run(
            listOf("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", policyScript),
            timeoutMs = 15_000L,
        )
        val preferred = query(script)
        // NetAdapter / NetConnectionProfile can stall during CIM provider startup. FwPolicy2
        // still exposes the effective mask, including every active profile.
        val result = if (preferred.timedOut || preferred.exitCode != 0) query(script.replace(physicalProfiles, "")) else preferred
        if (result.timedOut || result.exitCode != 0 || result.stdout.isBlank()) {
            return FirewallDiagnosticResult(
                outcome = FirewallOutcome.UNKNOWN,
                firewallEnabled = null,
                managerName = "Windows Defender Firewall",
                summary = "Unable to query Windows Firewall rules automatically.",
                details = listOfNotNull(result.stderr.trim().takeIf { it.isNotEmpty() }),
                repairSupported = true,
                manualInstructions = windowsManualInstructions(tcpPort, udpDiscoveryPort),
            )
        }
        val parsed = runCatching { json.decodeFromString<WindowsFwInspectJson>(result.stdout.trim()) }.getOrNull()
            ?: return FirewallDiagnosticResult(
                outcome = FirewallOutcome.UNKNOWN,
                firewallEnabled = null,
                managerName = "Windows Defender Firewall",
                summary = "Could not parse Windows Firewall status.",
                repairSupported = true,
                manualInstructions = windowsManualInstructions(tcpPort, udpDiscoveryPort),
            )

        val outcome = when {
            !parsed.firewallEnabled -> FirewallOutcome.ALLOWED
            parsed.hasBlockRule -> FirewallOutcome.BLOCKED
            parsed.hasAllowRule -> FirewallOutcome.ALLOWED
            parsed.defaultInboundAction.equals("Allow", ignoreCase = true) -> FirewallOutcome.ALLOWED
            else -> FirewallOutcome.POTENTIALLY_BLOCKED
        }
        val summary = when (outcome) {
            FirewallOutcome.ALLOWED ->
                if (!parsed.firewallEnabled) "Windows Firewall is disabled for ${parsed.profileName} network."
                else "Windows Firewall allows BitChord Cross Control on ${parsed.profileName} network."
            FirewallOutcome.BLOCKED ->
                "Windows Firewall blocks BitChord or its inbound allowance is disabled on ${parsed.profileName} network."
            FirewallOutcome.POTENTIALLY_BLOCKED ->
                "Windows Firewall is enabled (${parsed.profileName} profile) and no inbound allow rule was found for port $tcpPort."
            else -> "Windows Firewall status is unknown."
        }
        return FirewallDiagnosticResult(
            outcome = outcome,
            firewallEnabled = parsed.firewallEnabled,
            managerName = "Windows Defender Firewall",
            activeProfileOrZone = parsed.profileName,
            summary = summary,
            details = parsed.matchedRules,
            repairSupported = outcome == FirewallOutcome.BLOCKED || outcome == FirewallOutcome.POTENTIALLY_BLOCKED,
            manualInstructions = windowsManualInstructions(tcpPort, udpDiscoveryPort),
        )
    }

    internal suspend fun repairWindowsFirewall(
        tcpPort: Int,
        udpDiscoveryPort: Int,
        allowPublicProfile: Boolean = false,
    ): FirewallRepairResult {
        val profiles = if (allowPublicProfile) {
            "Private,Domain,Public"
        } else {
            "Private,Domain"
        }
        val exePath = executablePathProvider()?.takeIf {
            it.endsWith(".exe", ignoreCase = true) && !it.endsWith("java.exe", ignoreCase = true) && !it.endsWith("javaw.exe", ignoreCase = true)
        }
        val programClause = if (exePath != null) {
            "-Program '${exePath.replace("'", "''")}'"
        } else {
            ""
        }
        val innerCmd = buildString {
            append("\$ErrorActionPreference = 'Stop'; ")
            append("Remove-NetFirewallRule -DisplayName 'BitChord Cross Control TCP' -ErrorAction SilentlyContinue; ")
            append("Remove-NetFirewallRule -DisplayName 'BitChord Cross Control UDP' -ErrorAction SilentlyContinue; ")
            append("New-NetFirewallRule -DisplayName 'BitChord Cross Control TCP' -Direction Inbound -Action Allow -Protocol TCP -LocalPort $tcpPort -Profile $profiles -RemoteAddress LocalSubnet $programClause | Out-Null; ")
            append("New-NetFirewallRule -DisplayName 'BitChord Cross Control UDP' -Direction Inbound -Action Allow -Protocol UDP -LocalPort $udpDiscoveryPort -Profile $profiles -RemoteAddress LocalSubnet $programClause | Out-Null")
        }
        val encoded = java.util.Base64.getEncoder().encodeToString(innerCmd.toByteArray(Charsets.UTF_16LE))
        val elevatedLauncher = "exit (Start-Process powershell.exe -Verb RunAs -PassThru -Wait -ArgumentList '-NoProfile -NonInteractive -EncodedCommand $encoded').ExitCode"
        val res = runner.run(
            listOf("powershell.exe", "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-Command", elevatedLauncher),
            timeoutMs = 30_000L,
        )
        if (res.timedOut) {
            return FirewallRepairResult(
                success = false,
                requiresManual = true,
                message = "Firewall repair timed out waiting for administrator confirmation.",
            )
        }
        if (res.exitCode != 0) {
            val cancelled = "canceled" in res.stderr.lowercase() || "cancelled" in res.stderr.lowercase()
            return FirewallRepairResult(
                success = false,
                cancelled = cancelled,
                requiresManual = !cancelled,
                message = if (cancelled) "Administrator permission was cancelled." else "Could not update Windows Firewall rules automatically.",
            )
        }
        val updated = inspectWindowsFirewall(tcpPort, udpDiscoveryPort)
        val ok = updated.outcome == FirewallOutcome.ALLOWED
        CrossControlLog.record(CrossControlLog.CAT_FIREWALL, "Windows firewall repair completed (outcome=${updated.outcome.name})")
        return FirewallRepairResult(
            success = ok,
            requiresManual = !ok,
            message = if (ok) "Windows Firewall rules added for Cross Control (Private network)." else "Rules were applied, but firewall status is ${updated.outcome.label()}.",
            updatedDiagnostic = updated,
        )
    }

    // ---- Linux Firewall (firewalld / UFW / nftables / iptables) -----------------

    internal suspend fun inspectLinuxFirewall(tcpPort: Int, udpDiscoveryPort: Int): FirewallDiagnosticResult {
        // 1. Check firewalld
        if (runner.commandExists("firewall-cmd")) {
            val stateRes = runner.run(listOf("firewall-cmd", "--state"), timeoutMs = 4_000L)
            if (stateRes.exitCode == 0 && stateRes.stdout.trim().equals("running", ignoreCase = true)) {
                return inspectFirewalld(tcpPort, udpDiscoveryPort)
            }
            if (isPermissionDenied(stateRes)) {
                return permissionRequiredLinux("firewalld", tcpPort, udpDiscoveryPort)
            }
        }

        // 2. Check UFW
        if (runner.commandExists("ufw")) {
            val ufwRes = runner.run(listOf("ufw", "status"), timeoutMs = 4_000L)
            if (ufwRes.exitCode == 0) {
                val out = ufwRes.stdout.lowercase()
                if ("status: active" in out) {
                    return parseUfwStatus(ufwRes.stdout, tcpPort, udpDiscoveryPort)
                }
            } else if (isPermissionDenied(ufwRes)) {
                return permissionRequiredLinux("UFW", tcpPort, udpDiscoveryPort)
            }
        }

        // 3. Check nftables
        if (runner.commandExists("nft")) {
            val nftRes = runner.run(listOf("nft", "list", "ruleset"), timeoutMs = 4_000L)
            if (nftRes.exitCode == 0) {
                return parseNftablesRuleset(nftRes.stdout, tcpPort, udpDiscoveryPort)
            }
            if (isPermissionDenied(nftRes)) {
                return permissionRequiredLinux("nftables", tcpPort, udpDiscoveryPort)
            }
        }

        // 4. Check iptables
        if (runner.commandExists("iptables")) {
            val iptRes = runner.run(listOf("iptables", "-S", "INPUT"), timeoutMs = 4_000L)
            if (iptRes.exitCode == 0) {
                return parseIptablesInput(iptRes.stdout, tcpPort, udpDiscoveryPort)
            }
            if (isPermissionDenied(iptRes)) {
                return permissionRequiredLinux("iptables", tcpPort, udpDiscoveryPort)
            }
        }

        return FirewallDiagnosticResult(
            outcome = FirewallOutcome.NOT_SUPPORTED,
            firewallEnabled = null,
            managerName = "No active firewall manager detected",
            summary = "No active firewall manager (firewalld, UFW, nftables, iptables) was detected.",
            manualInstructions = linuxGenericManualInstructions(tcpPort, udpDiscoveryPort),
        )
    }

    private suspend fun inspectFirewalld(tcpPort: Int, udpDiscoveryPort: Int): FirewallDiagnosticResult {
        val zoneRes = runner.run(listOf("firewall-cmd", "--get-active-zones"), timeoutMs = 4_000L)
        val activeZone = zoneRes.stdout.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith(" ") }?.trim()
            ?: "public"
        val portsRes = runner.run(listOf("firewall-cmd", "--zone=$activeZone", "--list-ports"), timeoutMs = 4_000L)
        if (isPermissionDenied(zoneRes) || isPermissionDenied(portsRes)) return permissionRequiredLinux("firewalld", tcpPort, udpDiscoveryPort)
        if (zoneRes.exitCode != 0 || portsRes.exitCode != 0) return FirewallDiagnosticResult(
            outcome = FirewallOutcome.UNKNOWN, firewallEnabled = true, managerName = "firewalld",
            summary = "Could not read active firewalld zone or ports.",
        )
        val ports = portsRes.stdout.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val hasTcp = "$tcpPort/tcp" in ports
        val hasUdp = "$udpDiscoveryPort/udp" in ports
        val outcome = if (hasTcp && hasUdp) FirewallOutcome.ALLOWED else FirewallOutcome.POTENTIALLY_BLOCKED
        return FirewallDiagnosticResult(
            outcome = outcome,
            firewallEnabled = true,
            managerName = "firewalld",
            activeProfileOrZone = activeZone,
            summary = if (outcome == FirewallOutcome.ALLOWED) {
                "firewalld zone '$activeZone' allows Cross Control ports $tcpPort/tcp and $udpDiscoveryPort/udp."
            } else {
                "firewalld is active (zone '$activeZone') and does not list $tcpPort/tcp and $udpDiscoveryPort/udp."
            },
            details = ports,
            repairSupported = outcome != FirewallOutcome.ALLOWED && runner.commandExists("pkexec"),
            manualInstructions = "sudo firewall-cmd --zone=$activeZone --add-port=$tcpPort/tcp --add-port=$udpDiscoveryPort/udp --permanent && sudo firewall-cmd --reload",
        )
    }

    internal fun parseUfwStatus(stdout: String, tcpPort: Int, udpDiscoveryPort: Int): FirewallDiagnosticResult {
        val lines = stdout.lines()
        val hasTcpDeny = lines.any { ("$tcpPort/tcp" in it || "$udpDiscoveryPort/udp" in it) && ("DENY" in it || "REJECT" in it) }
        val hasTcpAllow = lines.any { "$tcpPort/tcp" in it && "ALLOW" in it }
        val hasUdpAllow = lines.any { "$udpDiscoveryPort/udp" in it && "ALLOW" in it }
        val outcome = when {
            hasTcpDeny -> FirewallOutcome.BLOCKED
            hasTcpAllow && hasUdpAllow -> FirewallOutcome.ALLOWED
            else -> FirewallOutcome.POTENTIALLY_BLOCKED
        }
        return FirewallDiagnosticResult(
            outcome = outcome,
            firewallEnabled = true,
            managerName = "UFW",
            summary = when (outcome) {
                FirewallOutcome.ALLOWED -> "UFW allows Cross Control ports $tcpPort/tcp and $udpDiscoveryPort/udp."
                FirewallOutcome.BLOCKED -> "UFW has a rule blocking port $tcpPort."
                else -> "UFW is active and does not appear to allow $tcpPort/tcp and $udpDiscoveryPort/udp."
            },
            details = lines.filter { "$tcpPort" in it || "$udpDiscoveryPort" in it },
            repairSupported = outcome != FirewallOutcome.ALLOWED && runner.commandExists("pkexec"),
            manualInstructions = "sudo ufw allow from 192.168.0.0/16 to any port $tcpPort proto tcp && sudo ufw allow from 192.168.0.0/16 to any port $udpDiscoveryPort proto udp",
        )
    }

    internal fun parseNftablesRuleset(stdout: String, tcpPort: Int, udpDiscoveryPort: Int): FirewallDiagnosticResult {
        val trimmed = stdout.trim()
        if (trimmed.isEmpty()) {
            return FirewallDiagnosticResult(
                outcome = FirewallOutcome.ALLOWED,
                firewallEnabled = false,
                managerName = "nftables",
                summary = "nftables has no active ruleset.",
            )
        }
        val hasDropPolicy = Regex("""hook\s+input\b[^}]*policy\s+(drop|reject)""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        val hasTcpAccept = Regex("""tcp\s+dport\s+$tcpPort\b[^;\n]*accept""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        val hasUdpAccept = Regex("""udp\s+dport\s+$udpDiscoveryPort\b[^;\n]*accept""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        val hasDrop = Regex("""(?:tcp\s+dport\s+$tcpPort|udp\s+dport\s+$udpDiscoveryPort)\b[^;\n]*(drop|reject)""", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
        val outcome = when {
            hasDrop -> FirewallOutcome.BLOCKED
            !hasDropPolicy -> FirewallOutcome.ALLOWED
            hasTcpAccept && hasUdpAccept -> FirewallOutcome.ALLOWED
            else -> FirewallOutcome.POTENTIALLY_BLOCKED
        }
        return FirewallDiagnosticResult(
            outcome = outcome,
            firewallEnabled = true,
            managerName = "nftables",
            summary = if (outcome == FirewallOutcome.ALLOWED) {
                "nftables input policy appears to allow Cross Control traffic."
            } else {
                "nftables has a restrictive input policy; ensure TCP $tcpPort and UDP $udpDiscoveryPort are accepted on your LAN interface."
            },
            repairSupported = false,
            manualInstructions = "Replace LAN_IF, TABLE and INPUT_CHAIN with the interface, inet table and input chain from sudo nft list ruleset:\n" +
                "sudo nft insert rule inet TABLE INPUT_CHAIN iifname \\\"LAN_IF\\\" tcp dport $tcpPort accept\n" +
                "sudo nft insert rule inet TABLE INPUT_CHAIN iifname \\\"LAN_IF\\\" udp dport { $udpDiscoveryPort, 5353 } accept",
        )
    }

    internal fun parseIptablesInput(stdout: String, tcpPort: Int, udpDiscoveryPort: Int): FirewallDiagnosticResult {
        val lines = stdout.lines()
        val dropDefault = lines.any { it.startsWith("-P INPUT DROP") || it.startsWith("-P INPUT REJECT") }
        fun matches(line: String, protocol: String, port: Int) = "-p $protocol " in "$line " && "--dport $port " in "$line "
        val explicitDrop = lines.any { (matches(it, "tcp", tcpPort) || matches(it, "udp", udpDiscoveryPort)) && ("-j DROP" in it || "-j REJECT" in it) }
        val explicitAllow = lines.any { matches(it, "tcp", tcpPort) && "-j ACCEPT" in it } &&
            lines.any { matches(it, "udp", udpDiscoveryPort) && "-j ACCEPT" in it }
        val outcome = when {
            explicitDrop -> FirewallOutcome.BLOCKED
            explicitAllow -> FirewallOutcome.ALLOWED
            dropDefault -> FirewallOutcome.POTENTIALLY_BLOCKED
            else -> FirewallOutcome.ALLOWED
        }
        return FirewallDiagnosticResult(
            outcome = outcome,
            firewallEnabled = dropDefault || explicitDrop || explicitAllow,
            managerName = "iptables",
            summary = when (outcome) {
                FirewallOutcome.BLOCKED -> "iptables has a rule dropping TCP port $tcpPort."
                FirewallOutcome.POTENTIALLY_BLOCKED -> "iptables INPUT default policy drops packets and no allow rule for TCP $tcpPort was found."
                else -> "iptables INPUT policy appears to allow Cross Control."
            },
            repairSupported = false,
            manualInstructions = "Replace LAN_IF with the trusted LAN interface:\n" +
                "sudo iptables -I INPUT -i LAN_IF -p tcp --dport $tcpPort -j ACCEPT\n" +
                "sudo iptables -I INPUT -i LAN_IF -p udp -m multiport --dports $udpDiscoveryPort,5353 -j ACCEPT",
        )
    }

    private suspend fun repairLinuxFirewall(tcpPort: Int, udpDiscoveryPort: Int): FirewallRepairResult {
        if (!runner.commandExists("pkexec")) {
            return FirewallRepairResult(
                success = false,
                requiresManual = true,
                message = "Polkit (pkexec) is not available for graphical elevation. Apply the manual firewall command instead.",
            )
        }
        if (runner.commandExists("firewall-cmd")) {
            val stateRes = runner.run(listOf("firewall-cmd", "--state"), timeoutMs = 4_000L)
            if (stateRes.exitCode == 0 && stateRes.stdout.trim().equals("running", ignoreCase = true)) {
                val zoneRes = runner.run(listOf("firewall-cmd", "--get-active-zones"), timeoutMs = 4_000L)
                val rawZone = zoneRes.stdout.lineSequence()
                    .firstOrNull { it.isNotBlank() && !it.startsWith(" ") }
                    ?.trim()
                val zone = sanitizeFirewalldZone(rawZone)
                val res = runner.run(
                    listOf(
                        "pkexec",
                        "sh",
                        "-c",
                        "firewall-cmd --zone=\"\$1\" --add-port=\"\$2/tcp\" --add-port=\"\$3/udp\" --permanent && firewall-cmd --reload",
                        "--",
                        zone,
                        tcpPort.toString(),
                        udpDiscoveryPort.toString(),
                    ),
                    timeoutMs = 30_000L,
                )
                return finishLinuxRepair(res, tcpPort, udpDiscoveryPort, "firewalld (zone $zone)")
            }
        }
        if (runner.commandExists("ufw") && runner.run(listOf("ufw", "status")).stdout.contains("Status: active", ignoreCase = true)) {
            val cmd = "ufw allow from 192.168.0.0/16 to any port $tcpPort proto tcp comment 'BitChord Cross Control' && " +
                "ufw allow from 10.0.0.0/8 to any port $tcpPort proto tcp comment 'BitChord Cross Control' && " +
                "ufw allow from 172.16.0.0/12 to any port $tcpPort proto tcp comment 'BitChord Cross Control' && " +
                listOf("192.168.0.0/16", "10.0.0.0/8", "172.16.0.0/12").joinToString(" && ") { lan ->
                    "ufw allow from $lan to any port $udpDiscoveryPort proto udp comment 'BitChord Cross Control Discovery'"
                }
            val res = runner.run(listOf("pkexec", "sh", "-c", cmd), timeoutMs = 30_000L)
            return finishLinuxRepair(res, tcpPort, udpDiscoveryPort, "UFW")
        }
        return FirewallRepairResult(
            success = false,
            requiresManual = true,
            message = "Automatic repair is only supported for firewalld and UFW. Use the manual instructions for your firewall.",
        )
    }

    private suspend fun finishLinuxRepair(
        res: CommandExecutionResult,
        tcpPort: Int,
        udpDiscoveryPort: Int,
        manager: String,
    ): FirewallRepairResult {
        if (res.exitCode == 126 || res.exitCode == 127) {
            return FirewallRepairResult(
                success = false,
                cancelled = true,
                message = "Authentication was cancelled.",
            )
        }
        if (res.exitCode != 0) {
            return FirewallRepairResult(
                success = false,
                requiresManual = true,
                message = "Failed to update $manager rules: ${res.stderr.trim().ifBlank { "exit code ${res.exitCode}" }}",
            )
        }
        val updated = inspectLinuxFirewall(tcpPort, udpDiscoveryPort)
        CrossControlLog.record(CrossControlLog.CAT_FIREWALL, "Linux firewall repair completed via $manager (outcome=${updated.outcome.name})")
        return FirewallRepairResult(
            success = updated.outcome == FirewallOutcome.ALLOWED,
            requiresManual = updated.outcome != FirewallOutcome.ALLOWED,
            message = if (updated.outcome == FirewallOutcome.ALLOWED) {
                "$manager updated to allow BitChord Cross Control."
            } else {
                "$manager rules were added, but status is ${updated.outcome.label()}."
            },
            updatedDiagnostic = updated,
        )
    }

    private fun permissionRequiredLinux(manager: String, tcpPort: Int, udpDiscoveryPort: Int) =
        FirewallDiagnosticResult(
            outcome = FirewallOutcome.PERMISSION_REQUIRED,
            firewallEnabled = true,
            managerName = manager,
            summary = "Reading $manager rules requires elevated permissions.",
            repairSupported = runner.commandExists("pkexec") && (manager == "firewalld" || manager == "UFW"),
            manualInstructions = linuxGenericManualInstructions(tcpPort, udpDiscoveryPort),
        )

    private fun isPermissionDenied(res: CommandExecutionResult): Boolean {
        val err = res.stderr.lowercase()
        return res.exitCode != 0 && ("permission denied" in err || "root" in err || "not authorized" in err || "authorization" in err)
    }

    private fun windowsManualInstructions(tcpPort: Int, udpDiscoveryPort: Int): String =
        "Allow inbound TCP port $tcpPort and UDP port $udpDiscoveryPort for BitChord on your Private network in Windows Defender Firewall."

    private fun linuxGenericManualInstructions(tcpPort: Int, udpDiscoveryPort: Int): String =
        "Allow inbound TCP port $tcpPort (HTTP/WebSocket) and UDP port $udpDiscoveryPort (LAN discovery) on your local network interface."

    internal companion object {
        private val FIREWALLD_ZONE_REGEX = Regex("^[A-Za-z0-9_.-]{1,64}$")

        fun sanitizeFirewalldZone(raw: String?): String {
            val trimmed = raw?.trim().orEmpty()
            return if (FIREWALLD_ZONE_REGEX.matches(trimmed)) trimmed else "public"
        }
    }
}

internal fun NetworkDiagnosticResult.canReuse(
    port: Int, running: Boolean, mdns: Boolean, addresses: List<String>, failure: ConnectFailureReason, now: Long,
): Boolean = firewall.outcome != FirewallOutcome.UNKNOWN && listeningPort == port &&
    listenerRunning == running && mdnsActive == mdns && localAddresses == addresses &&
    failureCategory == failure && now - checkedAtMs in 0L until 30_000L

internal object CrossControlDiagnosticsManager {
    private val inspectMutex = Mutex()
    private val provider: CrossControlNetworkDiagnostics = PlatformCrossControlDiagnostics()

    private val _result = MutableStateFlow<NetworkDiagnosticResult?>(null)
    val result: StateFlow<NetworkDiagnosticResult?> = _result.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    private val _repairMessage = MutableStateFlow<String?>(null)
    val repairMessage: StateFlow<String?> = _repairMessage.asStateFlow()

    suspend fun runDiagnostics(force: Boolean = false): NetworkDiagnosticResult = inspectMutex.withLock {
        val host = DesktopConnectHost.state.value
        val phone = PhoneConnectController.state.value
        val cached = _result.value
        if (!force && cached != null && cached.canReuse(
                host.port, host.running, host.mdnsActive, host.addresses, phone.failureReason, System.currentTimeMillis(),
            )
        ) return cached
        _busy.value = true
        return try {
            val inspected = provider.inspect(
                tcpPort = host.port,
                udpDiscoveryPort = ConnectProtocol.DISCOVERY_PORT,
                listenerRunning = host.running,
                mdnsActive = host.mdnsActive,
                localAddresses = host.addresses,
                failureCategory = phone.failureReason,
            )
            _result.value = inspected
            inspected
        } finally {
            _busy.value = false
        }
    }

    suspend fun repairFirewall(allowPublicProfile: Boolean = false): FirewallRepairResult = inspectMutex.withLock {
        val host = DesktopConnectHost.state.value
        _busy.value = true
        return try {
            val repair = provider.repairFirewall(
                tcpPort = host.port,
                udpDiscoveryPort = ConnectProtocol.DISCOVERY_PORT,
                allowPublicProfile = allowPublicProfile,
            )
            if (repair.updatedDiagnostic == null) invalidate()
            _repairMessage.value = repair.message
            if (repair.updatedDiagnostic != null) {
                _result.value = _result.value?.copy(
                    firewall = repair.updatedDiagnostic,
                    checkedAtMs = System.currentTimeMillis(),
                )
            }
            repair
        } finally {
            _busy.value = false
        }
    }

    fun invalidate() { _result.value = null }

    fun clearRepairMessage() {
        _repairMessage.value = null
    }

    fun formatDiagnosticExport(): String {
        val host = DesktopConnectHost.state.value
        val phone = PhoneConnectController.state.value
        val diag = _result.value
        val appVersion = System.getProperty("bitchord.version").orEmpty().ifBlank { "unknown" }
        val os = "${System.getProperty("os.name").orEmpty()} ${System.getProperty("os.version").orEmpty()}".trim()
        val ownership = when {
            phone.connected -> "Remote (${phone.connectedName ?: "Phone"})"
            host.connectedClients.isNotEmpty() -> "Desktop (serving ${host.connectedClients.size} remote controller(s))"
            else -> "Local (Desktop)"
        }
        return buildString {
            appendLine("=== BitChord Cross Control Diagnostics ===")
            appendLine("App version: $appVersion")
            appendLine("OS: $os")
            appendLine("Protocol version: ${ConnectProtocol.VERSION}")
            appendLine("Connection state: ${phone.connectionState.name}")
            appendLine("Playback ownership: $ownership")
            appendLine("Host listener: ${if (host.running) "Running on port ${host.port}" else "Stopped"}")
            appendLine("Discovery (mDNS): ${if (host.mdnsActive) "Active" else "Inactive"}")
            appendLine("Local interfaces: ${if (host.addresses.isEmpty()) "None" else "${host.addresses.size} detected"}")
            appendLine("Last failure category: ${phone.failureReason.name}")
            if (diag != null) {
                appendLine("Firewall manager: ${diag.firewall.managerName}")
                appendLine("Firewall outcome: ${diag.firewall.outcome.label()}")
                diag.firewall.activeProfileOrZone?.let { appendLine("Firewall profile/zone: $it") }
            } else {
                appendLine("Firewall outcome: Not yet inspected")
            }
            appendLine("--- Recent Cross Control Events ---")
            val recent = CrossControlLog.recentEvents(25)
            if (recent.isEmpty()) {
                appendLine("(none)")
            } else {
                recent.forEach { appendLine(it) }
            }
        }
    }
}

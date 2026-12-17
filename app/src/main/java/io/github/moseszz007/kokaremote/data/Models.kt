package io.github.moseszz007.kokaremote.data

import kotlinx.serialization.Serializable
import java.io.IOException
import kotlin.math.roundToInt

@Serializable
data class RouterProfile(
	val id: String,
	val name: String,
	val host: String,
	val port: Int = 80,
	val https: Boolean = false,
	val username: String = "root",
	val allowSelfSigned: Boolean = true,
	val updateCommand: String = "",
	val avatar: String = "",
	/** Свободная категория: «Дом», «Работа», «Дача» и т. п. Пусто — без категории. */
	val category: String = ""
) {
	val baseUrl: String
		get() {
			val scheme = if (https) "https" else "http"
			val defaultPort = if (https) 443 else 80
			val p = if (port == defaultPort || port <= 0) "" else ":$port"
			return "$scheme://$host$p"
		}

	val displayAddress: String
		get() = "$host${if (port == 80 || port == 443) "" else ":$port"}"
}

@Serializable
data class SessionData(
	val cookie: String,
	val sessionId: String,
	val csrf: String
)

data class Dashboard(
	val hostname: String,
	val model: String?,
	val wanUp: Boolean,
	val wanIp: String?,
	val wanProto: String?,
	val wanDevice: String?,
	val lanIp: String?,
	val uptime: Long,
	val cpuLoad: Double,
	val cpuCores: Int = 1,
	val memTotal: Long,
	val memAvailable: Long,
	val temperature: Double?,
	val clients: Int?,
	val updatedAt: Long = System.currentTimeMillis(),
	val openWrtRelease: String? = null,
	val kernel: String? = null,
	val architecture: String? = null,
	val cpuModel: String? = null,
	val load1: Double = 0.0,
	val load5: Double = 0.0,
	val load15: Double = 0.0,
	val dns: List<String> = emptyList(),
	val gateway: String? = null,
	val rxBytes: Long = 0L,
	val txBytes: Long = 0L,
	val rxSpeed: Long = 0L,
	val txSpeed: Long = 0L
) {
	val memUsed: Long get() = (memTotal - memAvailable).coerceAtLeast(0)
	val memUsedRatio: Float get() = if (memTotal <= 0) 0f else (memUsed.toFloat() / memTotal).coerceIn(0f, 1f)
	val cpuPercent: Int get() = ((cpuLoad / cpuCores.coerceAtLeast(1)) * 100).coerceIn(0.0, 100.0).roundToInt()
}

data class IfaceInfo(
	val name: String,
	val up: Boolean,
	val proto: String?,
	val device: String?,
	val ipv4: String?,
	val rxBytes: Long,
	val txBytes: Long,
	val uptime: Long
)

data class RadioInfo(
	val device: String,
	val ssid: String,
	val channel: Int?,
	val signal: Int?,
	val mode: String?,
	val sectionId: String?,
	val guest: Boolean,
	val guestSectionId: String?,
	val guestEnabled: Boolean
)

data class WifiStation(
	val mac: String,
	val hostname: String?,
	val ip: String?,
	val signal: Int?,
	val connectedSeconds: Long?,
	val rxMbps: Int?,
	val txMbps: Int?
)

data class WifiScanNetwork(
	val ssid: String,
	val bssid: String,
	val channel: Int?,
	val band: String,        // "2.4 ГГц" / "5 ГГц" / "6 ГГц" / ""
	val signal: Int?,
	val encryption: String   // "открыта" / "WPA2/WPA3" / "WPA2" / "WPA" / "защищена"
)

data class ServiceInfo(
	val name: String,
	val running: Boolean,
	val instances: Int = 0
)

data class ClientInfo(
	val mac: String,
	val ip: String,
	val hostname: String?
)

data class DhcpLease(
	val mac: String,
	val ip: String,
	val hostname: String?,
	/** Остаток аренды в секундах; null для статического резерва без активной аренды. */
	val expires: Long?,
	val isStatic: Boolean,
	/** UCI-секция резерва (для снятия). */
	val section: String?,
	val reservationName: String?
)

data class LogEntry(
	val time: Long,
	val priority: Int,
	val message: String
) {
	/** Syslog severity: 0 emerg … 7 debug. logd отдаёт priority как 80 + severity. */
	val severity: Int get() = if (priority >= 80) priority - 80 else priority

	val severityLabel: String
		get() = when (severity) {
			0 -> "emerg"
			1 -> "alert"
			2 -> "crit"
			3 -> "err"
			4 -> "warning"
			5 -> "notice"
			6 -> "info"
			else -> "debug"
		}
}

data class ZapretStatus(
	val installed: Boolean,
	val running: Boolean,
	val version: String?,
	val strategy: String?,
	val packageManager: String?,
	val boot: Boolean = false,
	val flowseal: String? = null,
	val youtubeQuic: Boolean = false,
	val strategies: List<ZapretStrategy> = emptyList(),
	val system: ZapretSystem = ZapretSystem()
)

data class ZapretStrategy(
	val id: String,
	val label: String
)

data class ZapretSystem(
	val quicBlocked: Boolean = false,
	val ipv6Enabled: Boolean = false,
	val flowFix: Boolean = false,
	val steerFix: Boolean = false,
	val flowMode: String? = null,
	val steerInstalled: Boolean = false,
	val fw4: Boolean = false
)

data class ZapretCheck(
	val ipv4Ok: Boolean?,
	val ipv4Ms: Long?,
	val ipv6Ok: Boolean?,
	val ipv6Ms: Long?,
	val ipv6Dns: Boolean?
)

data class ZapretTestStatus(
	val running: Boolean,
	val mode: String?,
	val availableModes: List<String>
)

data class ZapretTestJob(
	val done: Boolean,
	val progress: String?,
	val log: String?
)

data class StrategyTestRow(
	val name: String,
	val ok: Int,
	val total: Int
) {
	val ratio: Double get() = if (total <= 0) 0.0 else ok.toDouble() / total
	val percent: Int get() = (ratio * 100).toInt().coerceIn(0, 100)
}

data class StrategyTestResult(
	val mode: String,
	val testedAt: String?,
	val domains: List<String>,
	val rows: List<StrategyTestRow>,
	val control: StrategyTestRow?
)

data class ZapretProfilesState(
	val flowseal: List<ZapretStrategy> = emptyList(),
	val youtube: List<ZapretStrategy> = emptyList(),
	val discord: ZapretDiscord = ZapretDiscord(),
	val game: ZapretGame = ZapretGame(),
	val exclusions: List<ZapretExclusion> = emptyList()
)

data class ZapretDiscord(
	val current: String? = null,
	val available: List<String> = emptyList(),
	val fake: String? = null,
	val active: Boolean = false
)

data class ZapretGame(
	val current: String? = null,
	val fake: String? = null,
	val active: Boolean = false,
	val xtreme: Boolean = false
)

data class ZapretExclusion(
	val ip: String,
	val name: String,
	val excluded: Boolean
)

data class ZapretListInfo(
	val id: String,
	val path: String,
	val used: Boolean,
	val exists: Boolean,
	val count: Int,
	val size: Long,
	val nochange: Boolean
)

data class ZapretListContent(
	val id: String,
	val content: String,
	val big: Boolean
)

data class ZapretDohState(
	val installed: Boolean,
	val running: Boolean,
	val stopped: Boolean,
	val name: String?,
	val current: String?,
	val forceDns: Boolean,
	val forceMode: String?,
	val resolvers: List<String>,
	val bootstrap: String?,
	val zapretDoh: String?,
	val failoverMode: String?
)

data class ZapretTgVariant(
	val id: String,
	val title: String,
	val installed: Boolean,
	val running: Boolean,
	val version: String?,
	val latest: String?,
	val port: String?,
	val link: String?
)

data class ZapretTelegramState(
	val variants: List<ZapretTgVariant>,
	val tgwsInstalled: Boolean,
	val tgwsRunning: Boolean,
	val tgwsVersion: String?,
	val tgwsDomain: String?
)

data class ZapretJobRef(
	val started: Boolean,
	val job: String?
)

data class ZapretModule(
	val id: String,
	val title: String,
	val installed: Boolean,
	val running: Boolean,
	val version: String?,
	val latest: String?,
	val fields: List<Pair<String, String>>,
	val actions: List<String>
)

data class ZapretVersionItem(
	val name: String,
	val installed: String,
	val latest: String
)

data class ZapretVersionState(
	val testedAt: String?,
	val items: List<ZapretVersionItem>,
	val pending: Boolean,
	val next: String?
)

data class ZapretBackupItem(
	val id: String,
	val at: Long,
	val kind: String,
	val name: String?,
	val reason: String?,
	val size: Long,
	val panel: String?,
	val host: String?
)

data class ZapretEvent(
	val time: Long,
	val level: String,
	val message: String
)

data class ZapretCleanupState(
	val hours: Int,
	val last: Long,
	val lastRemoved: Int,
	val lastFreedKb: Long
)

data class ZapretMaintenanceState(
	val versions: ZapretVersionState?,
	val backups: List<ZapretBackupItem>,
	val events: List<ZapretEvent>,
	val cleanup: ZapretCleanupState?
)

data class MonitorProcess(
	val pid: Int,
	val ppid: Int,
	val name: String,
	val state: String,
	val cpuPercent: Int,
	val rssKb: Long,
	val threads: Int,
	val user: String,
	val command: String
)

data class MonitorSnapshot(
	val uptime: Long,
	val load: List<Double>,
	val tasks: Int,
	val cpuPercent: Int,
	val memTotalKb: Long,
	val memAvailableKb: Long,
	val temps: List<Pair<String, Double>>,
	val frequencyMhz: Int?,
	val leases: Int?,
	val connectionsUsed: Int?,
	val connectionsMax: Int?,
	val flashTotal: Long?,
	val flashUsed: Long?,
	val tmpTotal: Long?,
	val tmpUsed: Long?,
	val wanRxSpeed: Long,
	val wanTxSpeed: Long,
	val model: String?,
	val soc: String?,
	val cpuModel: String?,
	val kernel: String?,
	val openWrt: String?,
	val cores: Int,
	val processes: List<MonitorProcess>
)

data class ZapretSteerState(
	val installed: Boolean,
	val running: Boolean,
	val stopped: Boolean,
	val version: String?,
	val latest: String?,
	val channels: Int,
	val warpOn: Boolean,
	val warpUp: Boolean,
	val warpMode: String?,
	val warpHost: String?,
	val warpPort: String?,
	val warpColo: String?,
	val warpActive: String?,
	val exit: String?,
	val dnsMode: String?,
	val realIp: String?,
	val onFail: String?,
	val torrent: String?,
	val quic: String?,
	val nopqMode: String?
)

data class SteerCheck(val level: String, val what: String, val why: String, val tip: String)
data class SteerCheckGroup(val title: String, val checks: List<SteerCheck>)
data class SteerDiagnostics(val groups: List<SteerCheckGroup>, val human: List<String>)
data class SteerDevice(
	val dev: String,
	val net: String,
	val zone: String,
	val label: String,
	val auto: Boolean,
	val on: Boolean,
	val out: Boolean,
	val wan: Boolean,
	val up: Boolean
)
data class SteerDevices(val max: Int, val items: List<SteerDevice>)

data class DnsProxyProfile(
	val section: String,
	val label: String
)

data class DnsProxyConfig(
	val enabled: Boolean,
	val running: Boolean,
	val ipv6Disabled: Boolean,
	val refuseAny: Boolean,
	val listenAddr: String,
	val listenPort: Int,
	val upstreamMode: String,
	val cacheEnabled: Boolean,
	val cacheSize: Long,
	val minTtl: Int,
	val maxTtl: Int,
	val cacheOptimistic: Boolean,
	val bootstrap: List<String>,
	val fallback: List<String>,
	val upstream: List<String>,
	val profiles: List<DnsProxyProfile>
)

data class IfaceConfig(
	val section: String,
	val name: String,
	val proto: String,
	val device: String,
	val ipaddr: String,
	val netmask: String,
	val gateway: String,
	val dns: List<String>,
	val mtu: String,
	val metric: String,
	val username: String,
	val password: String,
	val disabled: Boolean
)

data class WifiRadioInfo(
	val device: String,
	val band: String?,
	val channel: String?,
	val htmode: String?,
	val txpower: String?,
	val country: String?,
	val disabled: Boolean,
	val networks: List<WifiNetworkInfo>
)

data class WifiNetworkInfo(
	val section: String,
	val ssid: String,
	val network: String?,
	val encryption: String?,
	val hidden: Boolean,
	val isolate: Boolean,
	val disabled: Boolean,
	val guest: Boolean
)

data class WifiRadioConfig(
	val device: String,
	val band: String,
	val channel: String,
	val htmode: String,
	val txpower: String,
	val country: String,
	val disabled: Boolean
)

data class WifiNetworkConfig(
	val section: String,
	val device: String,
	val ssid: String,
	val network: String,
	val encryption: String,
	val key: String,
	val hidden: Boolean,
	val isolate: Boolean,
	val disabled: Boolean,
	val guest: Boolean
)

data class FirewallRedirect(
	val section: String,
	val name: String,
	val src: String,
	val dest: String,
	val srcDport: String,
	val destIp: String,
	val destPort: String,
	val proto: String,
	val enabled: Boolean
)

data class FirewallRedirectConfig(
	val section: String?,
	val name: String,
	val src: String,
	val dest: String,
	val srcDport: String,
	val destIp: String,
	val destPort: String,
	val proto: String,
	val enabled: Boolean
)

data class FirewallZone(
	val section: String,
	val name: String,
	val network: List<String>,
	val input: String,
	val output: String,
	val forward: String,
	val masq: Boolean,
	val mtuFix: Boolean
)

data class FirewallZoneConfig(
	val section: String?,
	val name: String,
	val network: String,      // через пробел/запятую
	val input: String,
	val output: String,
	val forward: String,
	val masq: Boolean,
	val mtuFix: Boolean
)

data class FirewallRule(
	val section: String,
	val name: String,
	val src: String,
	val dest: String,
	val proto: String,
	val srcPort: String,
	val destPort: String,
	val target: String,
	val enabled: Boolean
)

data class FirewallRuleConfig(
	val section: String?,
	val name: String,
	val src: String,
	val dest: String,
	val proto: String,
	val srcPort: String,
	val destPort: String,
	val target: String,
	val enabled: Boolean
)

data class NetworkRoute(
	val section: String,
	val target: String,
	val netmask: String,
	val gateway: String,
	val iface: String,
	val metric: String,
	val enabled: Boolean
)

data class NetworkRouteConfig(
	val section: String?,
	val target: String,
	val netmask: String,
	val gateway: String,
	val iface: String,
	val metric: String,
	val enabled: Boolean
)

data class VpnInterface(val section: String, val proto: String)
data class VpnPeer(
	val section: String, val iface: String, val proto: String, val description: String,
	val publicKey: String, val endpointHost: String, val endpointPort: String,
	val allowedIps: String, val keepalive: String, val presharedKey: String
)
data class VpnPeerConfig(
	val section: String?, val iface: String, val proto: String, val description: String,
	val publicKey: String, val endpointHost: String, val endpointPort: String,
	val allowedIps: String, val keepalive: String, val presharedKey: String
)
data class ZeroTierNetwork(
	val section: String, val name: String, val id: String,
	val allowManaged: Boolean, val allowGlobal: Boolean, val allowDefault: Boolean, val allowDns: Boolean
)
data class ZeroTierNetworkConfig(
	val section: String?, val name: String, val id: String,
	val allowManaged: Boolean, val allowGlobal: Boolean, val allowDefault: Boolean, val allowDns: Boolean
)

data class Zapret2FinderRequest(
	val builtin: Boolean = true,
	val domains: List<String> = emptyList(),
	val level: String = "veryquick",
	val jobs: Int = 24,
	val timeoutSec: Int = 3,
	val maxFound: Int = 5
)
data class Zapret2FinderResult(val fixed: Int, val total: Int, val strategy: String)
data class Zapret2FinderState(
	val available: Boolean,
	val running: Boolean,
	val done: Boolean,
	val exitCode: Int?,
	val totalHosts: Int,
	val results: List<Zapret2FinderResult>,
	val log: String,
	val error: String?
)

data class Zapret2TestResult(val name: String, val ok: Int, val total: Int)

data class Zapret2TestState(
	val available: Boolean,
	val running: Boolean,
	val done: Boolean,
	val rc: Int?,
	val mode: String,
	val scope: String,
	val index: Int,
	val total: Int,
	val current: String,
	val results: List<Zapret2TestResult>,
	val log: String,
	val error: String?
)

const val ZAPRET_NFQWS_ID = "__nfqws"

data class ExecResult(
	val code: Int,
	val stdout: String,
	val stderr: String
)

sealed interface UiState<out T> {
	data object Idle : UiState<Nothing>
	data object Loading : UiState<Nothing>
	data class Data<T>(val value: T) : UiState<T>
	data class Error(val message: String) : UiState<Nothing>
}

class SessionExpiredException(message: String = "Сессия истекла") : IOException(message)

fun Throwable.userMessage(): String = when (this) {
	is SessionExpiredException -> message ?: "Сессия истекла — войдите заново"
	is java.net.UnknownHostException -> "Роутер не найден по адресу"
	is java.net.ConnectException -> "Не удалось подключиться к роутеру"
	is java.net.SocketTimeoutException -> "Роутер не отвечает"
	is javax.net.ssl.SSLException -> "Ошибка TLS: ${message ?: "сертификат не принят"}"
	is IOException -> when {
		message?.contains("Access denied", ignoreCase = true) == true ->
			"Нет прав LuCI на это действие. Разрешите ACL для пользователя роутера."
		message?.contains("Not found", ignoreCase = true) == true ->
			"Объект не найден на роутере"
		else -> message ?: "Ошибка сети"
	}
	else -> message ?: "Неизвестная ошибка"
}

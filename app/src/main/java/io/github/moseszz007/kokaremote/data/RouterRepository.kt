package io.github.moseszz007.kokaremote.data

import android.content.Context
import kotlinx.coroutines.delay
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import java.io.IOException

class RouterRepository(
	@Suppress("unused") private val context: Context,
	private val store: SecureStore
) {

	/** Последний срез счётчиков /proc/net/dev для расчёта скорости. */
	private data class NetSample(val at: Long, val rx: Long, val tx: Long)
	private val netSamples = mutableMapOf<String, NetSample>()

	private data class MonitorSample(
		val at: Long,
		val cpuTotal: Long,
		val cpuIdle: Long,
		val procTicks: Map<Int, Long>,
		val wanRx: Long,
		val wanTx: Long
	)
	private val monitorSamples = mutableMapOf<String, MonitorSample>()

	fun routers(): List<RouterProfile> = store.routers()

	fun saveRouters(routers: List<RouterProfile>) = store.saveRouters(routers)

	fun activeId(): String? = store.activeId()

	fun setActiveId(id: String?) = store.setActiveId(id)

	fun session(routerId: String): SessionData? = store.session(routerId)

	fun client(profile: RouterProfile): LuciClient =
		LuciClient(profile, store, store.session(profile.id))

	suspend fun login(profile: RouterProfile, password: String): SessionData {
		val client = LuciClient(profile, store)
		val session = client.login(password)
		store.saveSession(profile.id, session)
		return session
	}

	suspend fun logout(profile: RouterProfile) {
		runCatching { client(profile).ubus("session", "destroy") }
		store.clearSession(profile.id)
	}

	fun forget(profile: RouterProfile) {
		store.clearSession(profile.id)
		store.clearPin(profile.host)
	}

	suspend fun dashboard(profile: RouterProfile): Dashboard {
		val c = client(profile)
		val info = c.ubus("system", "info").jsonObject
		val board = runCatching { c.ubus("system", "board").jsonObject }.getOrNull()
		// LuCI ACL не всегда разрешает network.interface.<name>.status,
		// но dump обычно доступен и содержит адреса, протокол и устройство.
		val dump = runCatching {
			val root = c.ubus("network.interface", "dump").jsonObject
			(root["interface"] as? JsonArray)?.mapNotNull { it as? JsonObject }.orEmpty()
		}.getOrNull().orEmpty()

		val wan = dump.firstOrNull { it.str("interface") == "wan" }
			?: runCatching { c.ubus("network.interface.wan", "status").jsonObject }.getOrNull()
			?: runCatching { c.ubus("network.interface.wwan", "status").jsonObject }.getOrNull()
			?: dump.firstOrNull {
				it.str("proto") in setOf("pppoe", "dhcp", "dhcpv6") && it.str("interface") != "lan"
			}

		val lan = dump.firstOrNull { it.str("interface") == "lan" }
			?: runCatching { c.ubus("network.interface.lan", "status").jsonObject }.getOrNull()

		// ubus system.info отдаёт load average, умноженный на 65536.
		val rawLoads = info["load"]?.jsonArray
			?.mapNotNull { it.jsonPrimitive.doubleOrNull }
			.orEmpty()
		fun normalizeLoad(value: Double): Double = if (value > 100.0) value / 65536.0 else value
		val load = normalizeLoad(rawLoads.getOrElse(0) { 0.0 })
		val load5 = normalizeLoad(rawLoads.getOrElse(1) { 0.0 })
		val load15 = normalizeLoad(rawLoads.getOrElse(2) { 0.0 })

		val cpuinfo = readText(c, "/proc/cpuinfo")
		val cpuCores = cpuinfo
			?.lineSequence()
			?.count { it.trimStart().startsWith("processor") }
			?.takeIf { it > 0 } ?: 1
		val cpuModel = cpuinfo
			?.lineSequence()
			?.map { it.trim() }
			?.firstOrNull {
				it.startsWith("model name", ignoreCase = true) ||
					it.startsWith("Hardware", ignoreCase = true) ||
					it.startsWith("Processor", ignoreCase = true)
			}
			?.substringAfter(':', "")
			?.trim()
			?.takeIf { it.isNotBlank() }

		val memory = info["memory"]?.jsonObject
		val memTotal = memory?.get("total")?.jsonPrimitive?.longOrNull ?: 0L
		val memAvailable = memory?.get("available")?.jsonPrimitive?.longOrNull
			?: memory?.get("free")?.jsonPrimitive?.longOrNull
			?: 0L

		var temperature: Double? = null
		for (path in listOf(
			"/sys/class/thermal/thermal_zone0/temp",
			"/sys/class/thermal/thermal_zone1/temp"
		)) {
			val raw = readText(c, path)?.trim()?.toDoubleOrNull() ?: continue
			temperature = if (raw > 1000) raw / 1000.0 else raw
			break
		}

		val clients = clientsFrom(c).size

		val release = board?.get("release")?.let { it as? JsonObject }
		val openWrtRelease = release?.str("description") ?: release?.str("version")
		val kernel = board?.str("kernel")
		val architecture = board?.str("system") ?: board?.str("architecture")

		val dns = runCatching {
			wan?.get("dns-server")?.jsonArray
				?.mapNotNull { it.jsonPrimitive.contentOrNull }
				.orEmpty()
		}.getOrDefault(emptyList())
		val gateway = runCatching {
			wan?.get("route")?.jsonArray
				?.mapNotNull { it as? JsonObject }
				?.firstOrNull { it.str("target") == "0.0.0.0" }
				?.str("nexthop")
		}.getOrNull()

		// Суммарные счётчики и скорость по разнице между опросами.
		val netDev = parseNetDev(readText(c, "/proc/net/dev"))
			.filterKeys { it != "lo" }
		val rxTotal = netDev.values.sumOf { it.first }
		val txTotal = netDev.values.sumOf { it.second }
		val now = System.currentTimeMillis()
		val previous = netSamples[profile.id]
		var rxSpeed = 0L
		var txSpeed = 0L
		if (previous != null) {
			val dt = (now - previous.at) / 1000.0
			if (dt > 0.5) {
				rxSpeed = (((rxTotal - previous.rx).coerceAtLeast(0)) / dt).toLong()
				txSpeed = (((txTotal - previous.tx).coerceAtLeast(0)) / dt).toLong()
			}
		}
		netSamples[profile.id] = NetSample(now, rxTotal, txTotal)

		return Dashboard(
			hostname = info.str("hostname") ?: board?.str("hostname") ?: profile.name,
			model = board?.str("model"),
			wanUp = wan?.bool("up") == true || wan?.firstIpv4() != null,
			wanIp = wan?.firstIpv4(),
			wanProto = wan?.str("proto"),
			wanDevice = wan?.str("device"),
			lanIp = lan?.firstIpv4(),
			uptime = info.long("uptime") ?: 0L,
			cpuLoad = load,
			cpuCores = cpuCores,
			memTotal = memTotal,
			memAvailable = memAvailable,
			temperature = temperature,
			clients = clients,
			openWrtRelease = openWrtRelease,
			kernel = kernel,
			architecture = architecture,
			cpuModel = cpuModel,
			load1 = load,
			load5 = load5,
			load15 = load15,
			dns = dns,
			gateway = gateway,
			rxBytes = rxTotal,
			txBytes = txTotal,
			rxSpeed = rxSpeed,
			txSpeed = txSpeed
		)
	}

	suspend fun clients(profile: RouterProfile): List<ClientInfo> = clientsFrom(client(profile))

	private suspend fun clientsFrom(c: LuciClient): List<ClientInfo> {
		val byMac = LinkedHashMap<String, ClientInfo>()

		readText(c, "/tmp/dhcp.leases")?.lines()?.forEach { line ->
			val p = line.trim().split(Regex("\\s+"))
			if (p.size < 4) return@forEach
			val mac = p[1].lowercase()
			val ip = p[2]
			if (!mac.contains(":")) return@forEach
			val host = p[3].takeIf { it != "*" && it.isNotBlank() }
			byMac[mac] = ClientInfo(mac, ip, host)
		}

		readText(c, "/proc/net/arp")?.lines()?.drop(1)?.forEach { line ->
			val p = line.trim().split(Regex("\\s+"))
			if (p.size < 6) return@forEach
			val mac = p[3].lowercase()
			if (!mac.contains(":") || mac == "00:00:00:00:00:00") return@forEach
			if (!p[2].contains("0x2")) return@forEach
			if (p[5] != "br-lan") return@forEach
			byMac.putIfAbsent(mac, ClientInfo(mac, p[0], null))
		}

		return byMac.values.sortedBy { ipKey(it.ip) }
	}

	private fun ipKey(ip: String): Long =
		ip.split('.').fold(0L) { acc, part -> (acc shl 8) + (part.toLongOrNull() ?: 0L) }

	suspend fun dhcpLeases(profile: RouterProfile): List<DhcpLease> {
		val c = client(profile)

		val statics = runCatching { uciSectionMap(c, "dhcp") }.getOrDefault(emptyMap())
			.mapNotNull { (key, obj) ->
				if (obj.str(".type") != "host") return@mapNotNull null
				val mac = obj.stringOrArray("mac")?.uppercase() ?: return@mapNotNull null
				val ip = obj.str("ip") ?: return@mapNotNull null
				val section = obj.str(".name") ?: key
				val name = obj.str("name")
				mac.lowercase() to DhcpLease(
					mac = mac,
					ip = ip,
					hostname = name,
					expires = null,
					isStatic = true,
					section = section,
					reservationName = name
				)
			}
			.toMap()

		val active = runCatching {
			c.ubus("luci-rpc", "getDHCPLeases").jsonObject["dhcp_leases"]?.jsonArray
				?.mapNotNull { it as? JsonObject }
				.orEmpty()
		}.getOrNull()

		val result = LinkedHashMap<String, DhcpLease>()

		if (active != null) {
			active.forEach { obj ->
				val mac = obj.str("macaddr")?.uppercase() ?: return@forEach
				val ip = obj.str("ipaddr") ?: return@forEach
				val fixed = statics[mac.lowercase()]
				result[mac.lowercase()] = DhcpLease(
					mac = mac,
					ip = ip,
					hostname = obj.str("hostname") ?: fixed?.hostname,
					expires = obj.long("expires"),
					isStatic = fixed != null,
					section = fixed?.section,
					reservationName = fixed?.reservationName
				)
			}
		} else {
			// Резервный путь без luci-rpc: только активные аренды из /tmp.
			clientsFrom(c).forEach { client ->
				val fixed = statics[client.mac.lowercase()]
				result[client.mac.lowercase()] = DhcpLease(
					mac = client.mac.uppercase(),
					ip = client.ip,
					hostname = client.hostname,
					expires = null,
					isStatic = fixed != null,
					section = fixed?.section,
					reservationName = fixed?.reservationName
				)
			}
		}

		statics.forEach { (mac, lease) ->
			result.putIfAbsent(mac, lease)
		}

		return result.values.sortedWith(
			compareByDescending<DhcpLease> { it.isStatic }.thenBy { ipKey(it.ip) }
		)
	}

	suspend fun addDhcpReservation(
		profile: RouterProfile,
		mac: String,
		ip: String,
		name: String?
	) {
		val c = client(profile)
		val existing = runCatching { uciSectionMap(c, "dhcp") }.getOrDefault(emptyMap())
			.entries
			.firstOrNull { (_, obj) ->
				obj.str(".type") == "host" &&
					obj.stringOrArray("mac")?.equals(mac, ignoreCase = true) == true
			}

		val section = existing?.let { (key, obj) -> obj.str(".name") ?: key }
			?: runCatching {
				c.ubus("uci", "add", buildJsonObject {
					put("config", "dhcp")
					put("type", "host")
				}).jsonObject.str("section")
			}.getOrNull()
			?: throw IOException("Роутер не вернул секцию для нового резерва")

		c.ubus("uci", "set", buildJsonObject {
			put("config", "dhcp")
			put("section", section)
			put("values", buildJsonObject {
				put("mac", mac.uppercase())
				put("ip", ip)
				if (!name.isNullOrBlank()) put("name", name)
			})
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "dhcp") })
		reloadDhcp(c)
	}

	suspend fun deleteDhcpReservation(profile: RouterProfile, section: String) {
		val c = client(profile)
		c.ubus("uci", "delete", buildJsonObject {
			put("config", "dhcp")
			put("section", section)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "dhcp") })
		reloadDhcp(c)
	}

	suspend fun logs(profile: RouterProfile, lines: Int = 200): List<LogEntry> {
		val root = client(profile).ubus("log", "read", buildJsonObject {
			put("lines", lines)
			put("stream", false)
		}).jsonObject

		return root["log"]?.jsonArray
			?.mapNotNull { el ->
				val obj = el as? JsonObject ?: return@mapNotNull null
				val message = obj.str("msg") ?: return@mapNotNull null
				LogEntry(
					time = obj.long("time") ?: 0L,
					priority = obj["priority"]?.jsonPrimitive?.intOrNull ?: 6,
					message = message
				)
			}
			.orEmpty()
			.sortedByDescending { it.time }
	}

	suspend fun zapret(profile: RouterProfile): ZapretStatus? {
		val c = client(profile)
		val root = runCatching {
			c.ubus("zapret-manager", "status").jsonObject
		}.getOrNull() ?: return null

		val installed = root.str("zapret") == "installed" || root.str("zapret2") == "installed"
		if (!installed) return ZapretStatus(false, false, null, null, root.str("pkg"))

		val strategies = runCatching {
			c.ubus("zapret-manager", "strategy_list_v").jsonObject["items"]?.jsonArray
				?.mapNotNull { el ->
					val obj = el as? JsonObject ?: return@mapNotNull null
					val id = obj.str("id") ?: return@mapNotNull null
					ZapretStrategy(id, obj.str("label") ?: id)
				}
				.orEmpty()
		}.getOrDefault(emptyList())

		val sys = runCatching {
			c.ubus("zapret-manager", "system_status").jsonObject
		}.getOrNull()

		return ZapretStatus(
			installed = true,
			running = root.bool("zapret_running") == true || root.bool("zapret2_running") == true,
			version = root.str("zapret_version") ?: root.str("zapret2_version"),
			strategy = root.str("strategy")?.takeIf { it.isNotBlank() },
			packageManager = root.str("pkg"),
			boot = root.bool("zapret_boot") == true || root.bool("zapret2_boot") == true,
			flowseal = root.str("flowseal")?.takeIf { it.isNotBlank() },
			youtubeQuic = root.bool("quic_yt") == true,
			strategies = strategies,
			system = ZapretSystem(
				quicBlocked = sys?.bool("quic_blocked") == true,
				ipv6Enabled = sys?.bool("ipv6_enabled") == true,
				flowFix = sys?.bool("flow_offloading_fix") == true,
				steerFix = sys?.bool("steer_offload_fix") == true,
				flowMode = sys?.str("flow_mode"),
				steerInstalled = sys?.bool("steer_installed") == true,
				fw4 = sys?.bool("fw4_tpl") == true
			)
		)
	}

	suspend fun zapretAction(profile: RouterProfile, action: String) {
		client(profile).ubus("zapret-manager", "zapret_action", buildJsonObject {
			put("action", action)
		})
	}

	suspend fun zapretSetStrategy(profile: RouterProfile, version: String) {
		val c = client(profile)
		val result = c.ubus("zapret-manager", "strategy_set_v", buildJsonObject {
			put("version", version)
		})
		// v-стратегии сначала становятся pending, затем применяются отдельным вызовом.
		if ((result as? JsonObject)?.bool("pending") == true) {
			c.ubus("zapret-manager", "zapret_pending", buildJsonObject {
				put("action", "apply")
			})
		}
	}

	suspend fun zapretToggle(profile: RouterProfile, method: String, enabled: Boolean) {
		client(profile).ubus("zapret-manager", method, buildJsonObject {
			put("mode", if (enabled) "on" else "off")
		})
	}

	suspend fun zapretCheck(profile: RouterProfile): ZapretCheck {
		val data = client(profile)
			.ubus("zapret-manager", "system_check_connectivity")
			.jsonObject
		return ZapretCheck(
			ipv4Ok = data.bool("ipv4_ok"),
			ipv4Ms = data.long("ipv4_ms"),
			ipv6Ok = data.bool("ipv6_ok"),
			ipv6Ms = data.long("ipv6_ms"),
			ipv6Dns = data.bool("ipv6_dns")
		)
	}

	suspend fun zapretTestStatus(profile: RouterProfile): ZapretTestStatus {
		val data = client(profile).ubus("zapret-manager", "test_status").jsonObject
		val available = data.entries
			.filter { (key, value) ->
				val flag = value.jsonPrimitive
				key.startsWith("has_results_") &&
					(flag.booleanOrNull == true || flag.contentOrNull == "1")
			}
			.map { it.key.removePrefix("has_results_") }
			.filter { it in ZAPRET_TEST_MODES }
		return ZapretTestStatus(
			running = data.bool("running") == true,
			mode = data.str("mode"),
			availableModes = available
		)
	}

	suspend fun zapretTestStart(profile: RouterProfile, mode: String) {
		client(profile).ubus("zapret-manager", "test_action", buildJsonObject {
			put("action", "start")
			put("mode", mode)
		})
	}

	suspend fun zapretTestStop(profile: RouterProfile) {
		client(profile).ubus("zapret-manager", "test_action", buildJsonObject {
			put("action", "stop")
		})
	}

	suspend fun zapretTestJob(profile: RouterProfile): ZapretTestJob {
		val c = client(profile)
		val status = c.ubus("zapret-manager", "job_status", buildJsonObject {
			put("job", "strategy_test")
		}).jsonObject
		val lines = runCatching {
			c.ubus("zapret-manager", "log_tail", buildJsonObject {
				put("job", "strategy_test")
			}).jsonObject.str("lines")
		}.getOrNull()
		return ZapretTestJob(
			done = status.bool("done") == true,
			progress = testProgress(lines),
			log = lines
		)
	}

	suspend fun zapretTestResults(profile: RouterProfile, mode: String): StrategyTestResult {
		val data = client(profile).ubus("zapret-manager", "test_results", buildJsonObject {
			put("mode", mode)
		}).jsonObject
		return parseStrategyTest(mode, data.str("detail"), data.str("lines"))
	}

	suspend fun zapretProfiles(profile: RouterProfile): ZapretProfilesState {
		val c = client(profile)
		val flowseal = runCatching { loadFlowseal(c) }.getOrDefault(emptyList())
		val youtube = runCatching {
			parseStrategyItems(
				c.ubus("zapret-manager", "strategy_list_youtube", buildJsonObject {
					put("action", "list")
				}).jsonObject
			)
		}.getOrDefault(emptyList())
		val discord = runCatching {
			parseDiscord(c.ubus("zapret-manager", "discord_status").jsonObject)
		}.getOrDefault(ZapretDiscord())
		val game = runCatching {
			parseGame(c.ubus("zapret-manager", "game_status").jsonObject)
		}.getOrDefault(ZapretGame())
		val exclusions = runCatching {
			parseExclusions(c.ubus("zapret-manager", "exclusions_status").jsonObject)
		}.getOrDefault(emptyList())

		return ZapretProfilesState(
			flowseal = flowseal,
			youtube = youtube,
			discord = discord,
			game = game,
			exclusions = exclusions
		)
	}

	suspend fun zapretSetFlowseal(profile: RouterProfile, name: String) {
		val c = client(profile)
		val result = c.ubus("zapret-manager", "strategy_set_flowseal", buildJsonObject {
			put("name", name)
		})
		applyPending(c, result)
	}

	suspend fun zapretSetYoutube(profile: RouterProfile, name: String) {
		val c = client(profile)
		val result = c.ubus("zapret-manager", "strategy_set_youtube", buildJsonObject {
			put("name", name)
		})
		applyPending(c, result)
	}

	suspend fun zapretSetYoutubeQuic(profile: RouterProfile, enabled: Boolean) {
		client(profile).ubus("zapret-manager", "youtube_quic_set", buildJsonObject {
			put("mode", if (enabled) "on" else "off")
		})
	}

	suspend fun zapretSetDiscord(profile: RouterProfile, num: String) {
		client(profile).ubus("zapret-manager", "discord_set_dv", buildJsonObject {
			put("num", num)
		})
	}

	suspend fun zapretSetGame(profile: RouterProfile, choice: String) {
		client(profile).ubus("zapret-manager", "game_set", buildJsonObject {
			put("choice", choice)
		})
	}

	suspend fun zapretToggleGameXtreme(profile: RouterProfile) {
		client(profile).ubus("zapret-manager", "game_toggle_xtreme")
	}

	suspend fun zapretSetExclusions(profile: RouterProfile, ips: List<String>) {
		client(profile).ubus("zapret-manager", "exclusions_set", buildJsonObject {
			put("ips", ips.joinToString(" "))
		})
	}

	suspend fun zapretLists(profile: RouterProfile): List<ZapretListInfo> {
		val data = client(profile)
			.ubus("zapret-manager", "zapret_lists_status")
			.jsonObject
		return data["lists"]?.jsonArray?.mapNotNull { el ->
			val obj = el as? JsonObject ?: return@mapNotNull null
			val id = obj.str("id") ?: return@mapNotNull null
			ZapretListInfo(
				id = id,
				path = obj.str("path").orEmpty(),
				used = obj.bool("used") == true,
				exists = obj.bool("exists") == true,
				count = obj["count"]?.jsonPrimitive?.intOrNull ?: 0,
				size = obj.long("size") ?: 0L,
				nochange = obj.bool("nochange") == true
			)
		}.orEmpty()
	}

	suspend fun zapretListGet(profile: RouterProfile, id: String): ZapretListContent {
		val data = client(profile).ubus("zapret-manager", "zapret_list_get", buildJsonObject {
			put("id", id)
		}).jsonObject
		return ZapretListContent(
			id = id,
			content = data.str("content").orEmpty(),
			big = data.bool("big") == true
		)
	}

	suspend fun zapretListSet(profile: RouterProfile, id: String, content: String) {
		client(profile).ubus("zapret-manager", "zapret_list_set", buildJsonObject {
			put("id", id)
			put("content", content)
		})
	}

	suspend fun zapretListRestore(profile: RouterProfile, id: String): ZapretListContent {
		val data = client(profile).ubus("zapret-manager", "zapret_list_restore", buildJsonObject {
			put("id", id)
		}).jsonObject
		return ZapretListContent(
			id = id,
			content = data.str("content").orEmpty(),
			big = data.bool("big") == true
		)
	}

	suspend fun zapretNfqwsGet(profile: RouterProfile): String =
		client(profile).ubus("zapret-manager", "nfqws_opt_get")
			.jsonObject
			.str("content")
			.orEmpty()

	suspend fun zapretNfqwsSet(profile: RouterProfile, content: String) {
		client(profile).ubus("zapret-manager", "nfqws_opt_set", buildJsonObject {
			put("content", content)
		})
	}

	suspend fun zapretDoh(profile: RouterProfile): ZapretDohState? {
		val data = runCatching {
			client(profile).ubus("zapret-manager", "doh_status").jsonObject
		}.getOrNull() ?: return null
		val failover = data["failover"] as? JsonObject
		return ZapretDohState(
			installed = data.bool("installed") == true,
			running = data.bool("running") == true,
			stopped = data.bool("stopped") == true,
			name = data.str("name"),
			current = data.str("current"),
			forceDns = data.bool("force_dns") == true,
			forceMode = data.str("force_mode"),
			resolvers = data["resolvers"]?.jsonArray?.mapNotNull { el ->
				when (el) {
					is JsonObject -> el.str("id") ?: el.str("name")
					else -> el.jsonPrimitive.contentOrNull
				}
			}.orEmpty(),
			bootstrap = data.str("bootstrap_custom")?.takeIf { it.isNotBlank() },
			zapretDoh = data.str("zapret_doh"),
			failoverMode = failover?.str("mode")
		)
	}

	suspend fun zapretDohPower(profile: RouterProfile, enabled: Boolean) {
		client(profile).ubus("zapret-manager", "doh_power", buildJsonObject {
			put("mode", if (enabled) "on" else "off")
		})
	}

	suspend fun zapretDohForce(profile: RouterProfile, mode: String) {
		client(profile).ubus("zapret-manager", "doh_force_set", buildJsonObject {
			put("mode", mode)
		})
	}

	suspend fun zapretDohSet(profile: RouterProfile, provider: String) {
		client(profile).ubus("zapret-manager", "doh_set", buildJsonObject {
			put("provider", provider)
		})
	}

	suspend fun zapretTelegram(profile: RouterProfile): ZapretTelegramState? {
		val c = client(profile)
		val tg = runCatching {
			c.ubus("zapret-manager", "tg_status").jsonObject
		}.getOrNull() ?: return null
		val ws = runCatching {
			c.ubus("zapret-manager", "tgws_status").jsonObject
		}.getOrNull()

		val variants = listOf(
			parseTgVariant("mtproto", "MTProto", tg),
			parseTgVariant("socks5", "SOCKS5", tg),
			parseTgVariant("rust", "Rust", tg)
		)
		return ZapretTelegramState(
			variants = variants,
			tgwsInstalled = ws?.str("installed")?.let { it != "not_installed" } == true,
			tgwsRunning = ws?.bool("running") == true,
			tgwsVersion = ws?.str("version")?.takeIf { it.isNotBlank() },
			tgwsDomain = ws?.str("domain")?.takeIf { it.isNotBlank() }
		)
	}

	suspend fun zapretTgAction(
		profile: RouterProfile,
		variant: String,
		action: String
	): ZapretJobRef {
		val result = client(profile).ubus("zapret-manager", "tg_action", buildJsonObject {
			put("variant", variant)
			put("action", action)
		})
		return parseJobRef(result)
	}

	suspend fun zapretTgwsAction(profile: RouterProfile, action: String): ZapretJobRef {
		val result = client(profile).ubus("zapret-manager", "tgws_action", buildJsonObject {
			put("action", action)
		})
		return parseJobRef(result)
	}

	suspend fun zapretWaitJob(profile: RouterProfile, job: String?) {
		if (job.isNullOrBlank()) return
		waitZapretJob(client(profile), job, 180_000)
	}

	suspend fun zapretModules(profile: RouterProfile): List<ZapretModule> {
		val c = client(profile)
		val result = mutableListOf<ZapretModule>()

		runCatching { c.ubus("zapret-manager", "adblock_status").jsonObject }.getOrNull()?.let { o ->
			val on = o.bool("on") == true
			result.add(
				ZapretModule(
					id = "adblock",
					title = "Adblock",
					installed = true,
					running = on,
					version = null,
					latest = null,
					fields = listOf(
						"Список" to (o.str("list") ?: "—"),
						"Правил" to (o["count"]?.jsonPrimitive?.intOrNull?.toString() ?: "—"),
						"Автообновление" to if (o.bool("auto") == true) "вкл" else "выкл"
					),
					actions = if (on) listOf("off", "update") else listOf("on", "apply")
				)
			)
		}

		runCatching { c.ubus("zapret-manager", "steer_status").jsonObject }.getOrNull()?.let { o ->
			val installed = o.bool("installed") == true
			val running = o.bool("steer_running") == true || o.bool("running") == true
			result.add(
				ZapretModule(
					id = "steer",
					title = "Steer",
					installed = installed,
					running = running,
					version = o.str("version")?.takeIf { it.isNotBlank() },
					latest = o.str("latest")?.takeIf { it.isNotBlank() },
					fields = listOf("Каналов" to (o["channels"]?.jsonPrimitive?.intOrNull?.toString() ?: "—")),
					actions = if (!installed) {
						listOf("install")
					} else {
						buildList {
							add(if (running) "stop" else "start")
							add("update")
							add("remove")
						}
					}
				)
			)
		}

		runCatching { c.ubus("zapret-manager", "awg_status").jsonObject }.getOrNull()?.let { o ->
			val installed = o.bool("installed") == true
			val ifaces = o["ifaces"]?.jsonArray?.size ?: 0
			result.add(
				ZapretModule(
					id = "awg",
					title = "AmneziaWG",
					installed = installed,
					running = o.bool("running") == true,
					version = o.str("tools") ?: o.str("kmod"),
					latest = null,
					fields = listOf("Интерфейсов" to ifaces.toString()),
					actions = if (!installed) listOf("install") else listOf("restart", "update", "remove")
				)
			)
		}

		runCatching { c.ubus("zapret-manager", "term_status").jsonObject }.getOrNull()?.let { o ->
			val installed = o.bool("installed") == true
			result.add(
				ZapretModule(
					id = "term",
					title = "Терминал",
					installed = installed,
					running = o.bool("running") == true,
					version = o.str("version")?.takeIf { it.isNotBlank() },
					latest = null,
					fields = listOf("Порт" to (o["port"]?.jsonPrimitive?.intOrNull?.toString() ?: "—")),
					actions = if (!installed) listOf("install") else listOf("restart", "remove")
				)
			)
		}

		runCatching { c.ubus("zapret-manager", "tsc_status").jsonObject }.getOrNull()?.let { o ->
			val installed = o.bool("installed") == true
			result.add(
				ZapretModule(
					id = "tsc",
					title = "TSC",
					installed = installed,
					running = o.bool("running") == true,
					version = o.str("version")?.takeIf { it.isNotBlank() },
					latest = o.str("latest")?.takeIf { it.isNotBlank() },
					fields = listOf("IP" to (o.str("ip") ?: "—")),
					actions = if (!installed) listOf("install") else listOf("restart", "remove")
				)
			)
		}

		runCatching { c.ubus("zapret-manager", "forkop_status").jsonObject }.getOrNull()?.let { o ->
			val installed = o.bool("installed") == true
			val running = o.bool("running") == true
			result.add(
				ZapretModule(
					id = "forkop",
					title = "Forkozz",
					installed = installed,
					running = running,
					version = o.str("version")?.takeIf { it.isNotBlank() },
					latest = o.str("latest")?.takeIf { it.isNotBlank() },
					fields = emptyList(),
					actions = if (!installed) {
						listOf("install")
					} else {
						buildList {
							add(if (running) "stop" else "start")
							add("restart")
							add("update")
							add("remove")
						}
					}
				)
			)
		}

		runCatching { c.ubus("zapret-manager", "bytetube_installed").jsonObject }.getOrNull()?.let { o ->
			val installed = o.bool("installed") == true
			result.add(
				ZapretModule(
					id = "bytetube",
					title = "ByeTube",
					installed = installed,
					running = installed,
					version = null,
					latest = null,
					fields = emptyList(),
					actions = if (installed) listOf("remove") else listOf("install")
				)
			)
		}

		runCatching { c.ubus("zapret-manager", "mixomo_status").jsonObject }.getOrNull()?.let { o ->
			val installed = o.str("mihomo") == "installed" || o.str("magitrickle") == "installed"
			result.add(
				ZapretModule(
					id = "mixomo",
					title = "Mixomo",
					installed = installed,
					running = o.bool("mihomo_running") == true || o.bool("magitrickle_running") == true,
					version = o.str("mihomo_version")?.takeIf { it.isNotBlank() },
					latest = o.str("mihomo_latest")?.takeIf { it.isNotBlank() },
					fields = emptyList(),
					actions = if (!installed) listOf("install") else listOf("restart", "update", "remove")
				)
			)
		}

		runCatching { c.ubus("zapret-manager", "zram_status").jsonObject }.getOrNull()?.let { o ->
			val installed = o.bool("installed") == true
			val on = o.bool("on") == true
			result.add(
				ZapretModule(
					id = "zram",
					title = "Zram",
					installed = installed,
					running = on,
					version = null,
					latest = null,
					fields = listOf(
						"RAM" to "${o["ram_mb"]?.jsonPrimitive?.intOrNull ?: 0} МБ",
						"Сжато" to "${o["used_mb"]?.jsonPrimitive?.intOrNull ?: 0} МБ"
					),
					actions = if (on) listOf("off") else listOf("on")
				)
			)
		}

		return result
	}

	suspend fun zapretModuleAction(
		profile: RouterProfile,
		moduleId: String,
		action: String
	): ZapretJobRef {
		val method = when (moduleId) {
			"adblock" -> "adblock_action"
			"steer" -> "steer_action"
			"awg" -> "awg_action"
			"term" -> "term_action"
			"tsc" -> "tsc_action"
			"forkop" -> "forkop_action"
			"bytetube" -> "bytetube_action"
			"mixomo" -> "mixomo_action"
			"zram" -> "zram_action"
			else -> throw IOException("Неизвестный модуль $moduleId")
		}
		val withMode = moduleId !in setOf("bytetube", "mixomo", "zram")
		val result = client(profile).ubus("zapret-manager", method, buildJsonObject {
			put("action", action)
			if (withMode) put("mode", "")
		})
		return parseJobRef(result)
	}

	suspend fun zapretMaintenance(profile: RouterProfile): ZapretMaintenanceState {
		val c = client(profile)

		val versions = runCatching {
			parseVersions(
				c.ubus("zapret-manager", "versions", buildJsonObject { put("action", "") }).jsonObject
			)
		}.getOrNull()

		val backups = runCatching {
			c.ubus("zapret-manager", "backup_list").jsonObject["items"]?.jsonArray
				?.mapNotNull { el ->
					val o = el as? JsonObject ?: return@mapNotNull null
					val id = o.str("id") ?: return@mapNotNull null
					ZapretBackupItem(
						id = id,
						at = o.long("at") ?: 0L,
						kind = o.str("kind") ?: "",
						name = o.str("name")?.takeIf { it.isNotBlank() },
						reason = o.str("reason")?.takeIf { it.isNotBlank() },
						size = o.long("size") ?: 0L,
						panel = o.str("panel")?.takeIf { it.isNotBlank() },
						host = o.str("host")?.takeIf { it.isNotBlank() }
					)
				}
				.orEmpty()
		}.getOrDefault(emptyList())

		val events = runCatching {
			c.ubus("zapret-manager", "events", buildJsonObject { put("limit", 30) })
				.jsonObject["items"]?.jsonArray
				?.mapNotNull { el ->
					val o = el as? JsonObject ?: return@mapNotNull null
					val message = o.str("m") ?: return@mapNotNull null
					ZapretEvent(
						time = o.long("t") ?: 0L,
						level = o.str("l") ?: "info",
						message = message
					)
				}
				.orEmpty()
		}.getOrDefault(emptyList())

		val cleanup = runCatching {
			val o = c.ubus("zapret-manager", "zm_autoclean", buildJsonObject {
				put("mode", "get")
			}).jsonObject
			ZapretCleanupState(
				hours = o["hours"]?.jsonPrimitive?.intOrNull ?: 0,
				last = o.long("last") ?: 0L,
				lastRemoved = o["last_removed"]?.jsonPrimitive?.intOrNull ?: 0,
				lastFreedKb = o.long("last_freed_kb") ?: 0L
			)
		}.getOrNull()

		return ZapretMaintenanceState(
			versions = versions,
			backups = backups,
			events = events,
			cleanup = cleanup
		)
	}

	suspend fun zapretVersionsRefresh(profile: RouterProfile) {
		client(profile).ubus("zapret-manager", "versions", buildJsonObject { put("action", "refresh") })
	}

	suspend fun zapretAutoUpdate(profile: RouterProfile): ZapretJobRef {
		val result = client(profile).ubus("zapret-manager", "autoupd", buildJsonObject {
			put("action", "run")
		})
		return parseJobRef(result)
	}

	suspend fun zapretBackupCreate(profile: RouterProfile): ZapretJobRef {
		val result = client(profile).ubus("zapret-manager", "backup_action", buildJsonObject {
			put("action", "create")
			put("value", "")
		})
		return parseJobRef(result)
	}

	suspend fun zapretBackupRestore(profile: RouterProfile, id: String): ZapretJobRef {
		val result = client(profile).ubus("zapret-manager", "backup_action", buildJsonObject {
			put("action", "restore")
			put("value", id)
		})
		return parseJobRef(result)
	}

	suspend fun zapretBackupDelete(profile: RouterProfile, id: String) {
		client(profile).ubus("zapret-manager", "backup_action", buildJsonObject {
			put("action", "delete")
			put("value", id)
		})
	}

	suspend fun zapretCleanup(profile: RouterProfile) {
		client(profile).ubus("zapret-manager", "zm_cleanup")
	}

	suspend fun zapretEventsClear(profile: RouterProfile) {
		client(profile).ubus("zapret-manager", "events_clear")
	}

	suspend fun zapretMonitor(profile: RouterProfile): MonitorSnapshot {
		val c = client(profile)
		val mon = c.ubus("zapret-manager", "monitor").jsonObject
		val procRoot = c.ubus("zapret-manager", "monitor_procs").jsonObject

		val cpu = mon["cpu"]?.jsonArray ?: JsonArray(emptyList())
		val cpuTotal = cpu.sumOf { it.jsonPrimitive.longOrNull ?: 0L }
		val cpuIdle = (cpu.getOrNull(3)?.jsonPrimitive?.longOrNull ?: 0L) +
			(cpu.getOrNull(4)?.jsonPrimitive?.longOrNull ?: 0L)
		val ncpu = mon["ncpu"]?.jsonPrimitive?.intOrNull ?: 1

		val raw = procRoot["p"]?.jsonArray?.mapNotNull { el ->
			val a = el as? JsonArray ?: return@mapNotNull null
			val pid = a.getOrNull(0)?.jsonPrimitive?.intOrNull ?: return@mapNotNull null
			RawProc(
				pid = pid,
				ppid = a.getOrNull(1)?.jsonPrimitive?.intOrNull ?: 0,
				name = a.getOrNull(2)?.jsonPrimitive?.contentOrNull ?: "?",
				state = a.getOrNull(3)?.jsonPrimitive?.contentOrNull ?: "",
				ticks = a.getOrNull(4)?.jsonPrimitive?.longOrNull ?: 0L,
				rssKb = a.getOrNull(5)?.jsonPrimitive?.longOrNull ?: 0L,
				threads = a.getOrNull(6)?.jsonPrimitive?.intOrNull ?: 1,
				user = a.getOrNull(7)?.jsonPrimitive?.contentOrNull ?: "",
				command = a.getOrNull(8)?.jsonPrimitive?.contentOrNull ?: ""
			)
		}.orEmpty()

		val net = mon["net"]?.jsonObject
		val wan = net?.get("wan")?.jsonArray
		val wanRx = wan?.getOrNull(0)?.jsonPrimitive?.longOrNull ?: 0L
		val wanTx = wan?.getOrNull(1)?.jsonPrimitive?.longOrNull ?: 0L

		val now = System.currentTimeMillis()
		val previous = monitorSamples[profile.id]
		var cpuPercent = 0
		var wanRxSpeed = 0L
		var wanTxSpeed = 0L
		if (previous != null) {
			val delta = cpuTotal - previous.cpuTotal
			if (delta > 0) {
				val idle = cpuIdle - previous.cpuIdle
				cpuPercent = (((delta - idle) * 100.0) / delta).toInt().coerceIn(0, 100)
			}
			val seconds = (now - previous.at) / 1000.0
			if (seconds > 0.5) {
				wanRxSpeed = ((wanRx - previous.wanRx).coerceAtLeast(0) / seconds).toLong()
				wanTxSpeed = ((wanTx - previous.wanTx).coerceAtLeast(0) / seconds).toLong()
			}
		}

		val totalDelta = if (previous != null) cpuTotal - previous.cpuTotal else 0L
		val processes = raw.map { p ->
			val old = previous?.procTicks?.get(p.pid) ?: p.ticks
			val ticks = (p.ticks - old).coerceAtLeast(0)
			val percent = if (totalDelta > 0) {
				((ticks.toDouble() * 100.0 * ncpu) / totalDelta).toInt().coerceIn(0, 100)
			} else {
				0
			}
			MonitorProcess(
				pid = p.pid,
				ppid = p.ppid,
				name = p.name,
				state = p.state,
				cpuPercent = percent,
				rssKb = p.rssKb,
				threads = p.threads,
				user = p.user,
				command = p.command
			)
		}.sortedWith(
			compareByDescending<MonitorProcess> { it.cpuPercent }.thenByDescending { it.rssKb }
		).take(60)

		monitorSamples[profile.id] = MonitorSample(
			at = now,
			cpuTotal = cpuTotal,
			cpuIdle = cpuIdle,
			procTicks = raw.associate { it.pid to it.ticks },
			wanRx = wanRx,
			wanTx = wanTx
		)

		val mem = mon["mem"]?.jsonObject
		val conn = mon["conn"]?.jsonArray
		val flash = mon["flash"]?.jsonArray
		val tmp = mon["tmp"]?.jsonArray

		return MonitorSnapshot(
			uptime = mon["t"]?.jsonPrimitive?.doubleOrNull?.toLong() ?: 0L,
			load = mon["load"]?.jsonArray
				?.mapNotNull { it.jsonPrimitive.doubleOrNull }
				.orEmpty(),
			tasks = mon["tasks"]?.jsonPrimitive?.intOrNull ?: raw.size,
			cpuPercent = cpuPercent,
			memTotalKb = mem?.long("total") ?: 0L,
			memAvailableKb = mem?.long("avail") ?: mem?.long("free") ?: 0L,
			temps = mon["temps"]?.jsonArray?.mapNotNull { el ->
				val o = el as? JsonObject ?: return@mapNotNull null
				(o.str("label") ?: o.str("id") ?: "temp") to
					(o["c"]?.jsonPrimitive?.doubleOrNull ?: 0.0)
			}.orEmpty(),
			frequencyMhz = mon["freq"]?.jsonPrimitive?.intOrNull,
			leases = mon["leases"]?.jsonPrimitive?.intOrNull,
			connectionsUsed = conn?.getOrNull(0)?.jsonPrimitive?.intOrNull,
			connectionsMax = conn?.getOrNull(1)?.jsonPrimitive?.intOrNull,
			flashTotal = flash?.getOrNull(0)?.jsonPrimitive?.longOrNull,
			flashUsed = flash?.getOrNull(1)?.jsonPrimitive?.longOrNull,
			tmpTotal = tmp?.getOrNull(0)?.jsonPrimitive?.longOrNull,
			tmpUsed = tmp?.getOrNull(1)?.jsonPrimitive?.longOrNull,
			wanRxSpeed = wanRxSpeed,
			wanTxSpeed = wanTxSpeed,
			model = mon.str("model"),
			soc = mon.str("soc"),
			cpuModel = mon.str("cpu_model"),
			kernel = mon.str("kernel"),
			openWrt = mon.str("openwrt"),
			cores = ncpu,
			processes = processes
		)
	}

	suspend fun killZapretProcess(profile: RouterProfile, pid: Int) {
		client(profile).ubus("zapret-manager", "monitor_action", buildJsonObject {
			put("action", "kill")
			put("mode", pid.toString())
		})
	}

	suspend fun zapretSteer(profile: RouterProfile): ZapretSteerState? {
		val data = runCatching {
			client(profile).ubus("zapret-manager", "steer_status").jsonObject
		}.getOrNull() ?: return null
		val nopq = data["nopq"] as? JsonObject
		return ZapretSteerState(
			installed = data.bool("installed") == true,
			running = data.bool("steer_running") == true || data.bool("running") == true,
			stopped = data.bool("stopped") == true,
			version = data.str("version")?.takeIf { it.isNotBlank() },
			latest = data.str("latest")?.takeIf { it.isNotBlank() },
			channels = data["channels"]?.jsonPrimitive?.intOrNull ?: 0,
			warpOn = data.bool("warp_on") == true,
			warpUp = data.bool("warp_up") == true,
			warpMode = data.str("warp_mode"),
			warpHost = data.str("warp_host")?.takeIf { it.isNotBlank() },
			warpPort = data.str("warp_port")?.takeIf { it.isNotBlank() },
			warpColo = data.str("warp_colo")?.takeIf { it.isNotBlank() },
			warpActive = data.str("warp_active")?.takeIf { it.isNotBlank() },
			exit = data.str("exit"),
			dnsMode = data.str("dnsmode"),
			realIp = data.str("realip"),
			onFail = data.str("onfail"),
			torrent = data.str("torrent"),
			quic = data.str("quic"),
			nopqMode = nopq?.str("mode")
		)
	}

	suspend fun zapretSteerAction(
		profile: RouterProfile,
		action: String,
		mode: String = ""
	): ZapretJobRef {
		val result = client(profile).ubus("zapret-manager", "steer_action", buildJsonObject {
			put("action", action)
			put("mode", mode)
		})
		return parseJobRef(result)
	}

	suspend fun steerDiagnostics(profile: RouterProfile): SteerDiagnostics? {
		return runCatching {
			val c = client(profile)
			val checkall = c.ubus("zapret-manager", "steer_action", buildJsonObject {
				put("action", "checkall")
				put("mode", "")
			}).jsonObject
			val groups = checkall["groups"]?.jsonArray?.mapNotNull { gEl ->
				val g = gEl as? JsonObject ?: return@mapNotNull null
				val title = g.str("title") ?: ""
				val checks = g["items"]?.jsonArray?.mapNotNull { iEl ->
					val i = iEl as? JsonObject ?: return@mapNotNull null
					SteerCheck(
						level = i.str("v") ?: "",
						what = i.str("what") ?: "",
						why = i.str("why") ?: "",
						tip = i.str("tip") ?: ""
					)
				}.orEmpty()
				SteerCheckGroup(title = title, checks = checks)
			}.orEmpty()

			val human = runCatching {
				val diag = c.ubus("zapret-manager", "steer_action", buildJsonObject {
					put("action", "diag")
					put("mode", "")
				}).jsonObject
				diag["human"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
			}.getOrDefault(emptyList())

			SteerDiagnostics(groups = groups, human = human)
		}.getOrNull()
	}

	suspend fun steerDevices(profile: RouterProfile): SteerDevices? {
		return runCatching {
			val data = client(profile).ubus("zapret-manager", "steer_action", buildJsonObject {
				put("action", "lan_list")
				put("mode", "")
			}).jsonObject
			val max = data["max"]?.jsonPrimitive?.intOrNull ?: 0
			val items = data["items"]?.jsonArray?.mapNotNull { el ->
				val o = el as? JsonObject ?: return@mapNotNull null
				val dev = o.str("dev") ?: return@mapNotNull null
				SteerDevice(
					dev = dev,
					net = o.str("net") ?: "",
					zone = o.str("zone") ?: "",
					label = o.str("label") ?: dev,
					auto = o.bool("auto") == true,
					on = o.bool("on") == true,
					out = o.bool("out") == true,
					wan = o.bool("wan") == true,
					up = o.bool("up") == true
				)
			}.orEmpty()
			SteerDevices(max = max, items = items)
		}.getOrNull()
	}

	suspend fun setSteerDevices(profile: RouterProfile, devices: List<String>) {
		client(profile).ubus("zapret-manager", "steer_action", buildJsonObject {
			put("action", "lan_set")
			put("mode", devices.joinToString(" "))
		})
	}

	suspend fun dnsProxy(profile: RouterProfile): DnsProxyConfig? {
		val c = client(profile)
		val values = runCatching { uciSectionMap(c, "dnsproxy") }.getOrDefault(emptyMap())
		val global = values["global"] ?: return null
		val cache = values["cache"]
		val servers = values["servers"]

		val running = runCatching {
			c.ubus("service", "list").jsonObject["dnsproxy"]?.jsonObject
				?.get("instances")?.jsonObject
				?.values
				?.any { (it as? JsonObject)?.bool("running") == true } == true
		}.getOrDefault(false)

		return DnsProxyConfig(
			enabled = global.str("enabled") == "1",
			running = running,
			ipv6Disabled = global.str("ipv6_disabled") == "1",
			refuseAny = global.str("refuse_any") == "1",
			listenAddr = global.str("listen_addr") ?: "127.0.0.1",
			listenPort = global.str("listen_port")?.toIntOrNull() ?: 5353,
			upstreamMode = global.str("upstream_mode") ?: "parallel",
			cacheEnabled = cache?.str("enabled") == "1",
			cacheSize = cache?.long("size") ?: 0L,
			minTtl = cache?.str("min_ttl")?.toIntOrNull() ?: 0,
			maxTtl = cache?.str("max_ttl")?.toIntOrNull() ?: 0,
			cacheOptimistic = cache?.str("cache_optimistic") == "1",
			bootstrap = servers?.stringList("bootstrap").orEmpty(),
			fallback = servers?.stringList("fallback").orEmpty(),
			upstream = servers?.stringList("upstream").orEmpty(),
			profiles = values.filter { it.value.str(".type") == "profile" }
				.map { (key, obj) ->
					DnsProxyProfile(
						section = obj.str(".name") ?: key,
						label = obj.str("label") ?: key
					)
				}
		)
	}

	suspend fun saveDnsProxy(profile: RouterProfile, config: DnsProxyConfig): DnsProxyConfig? {
		val c = client(profile)
		uciSet(c, "dnsproxy", "global", buildJsonObject {
			put("enabled", if (config.enabled) "1" else "0")
			put("ipv6_disabled", if (config.ipv6Disabled) "1" else "0")
			put("refuse_any", if (config.refuseAny) "1" else "0")
			put("listen_addr", config.listenAddr)
			put("listen_port", config.listenPort.toString())
			put("upstream_mode", config.upstreamMode)
		})
		uciSet(c, "dnsproxy", "cache", buildJsonObject {
			put("enabled", if (config.cacheEnabled) "1" else "0")
			put("size", config.cacheSize.toString())
			put("min_ttl", config.minTtl.toString())
			put("max_ttl", config.maxTtl.toString())
			put("cache_optimistic", if (config.cacheOptimistic) "1" else "0")
		})
		uciSet(c, "dnsproxy", "servers", buildJsonObject {
			putJsonArray("bootstrap") { config.bootstrap.forEach { add(JsonPrimitive(it)) } }
			putJsonArray("fallback") { config.fallback.forEach { add(JsonPrimitive(it)) } }
			putJsonArray("upstream") { config.upstream.forEach { add(JsonPrimitive(it)) } }
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "dnsproxy") })
		reloadDnsProxy(c, if (config.enabled) "restart" else "stop")
		return dnsProxy(profile)
	}

	suspend fun applyDnsProxyProfile(profile: RouterProfile, section: String): DnsProxyConfig? {
		val c = client(profile)
		val values = uciSectionMap(c, "dnsproxy")
		val target = values.entries.firstOrNull { (key, obj) ->
			(obj.str(".name") ?: key) == section
		}?.value ?: return dnsProxy(profile)
		uciSet(c, "dnsproxy", "global", buildJsonObject {
			target.str("upstream_mode")?.let { put("upstream_mode", it) }
		})
		uciSet(c, "dnsproxy", "servers", buildJsonObject {
			putJsonArray("bootstrap") {
				target.stringList("bootstrap").forEach { add(JsonPrimitive(it)) }
			}
			putJsonArray("fallback") {
				target.stringList("fallback").forEach { add(JsonPrimitive(it)) }
			}
			putJsonArray("upstream") {
				target.stringList("upstream").forEach { add(JsonPrimitive(it)) }
			}
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "dnsproxy") })
		reloadDnsProxy(c, "restart")
		return dnsProxy(profile)
	}

	private suspend fun uciSet(
		c: LuciClient,
		config: String,
		section: String,
		values: kotlinx.serialization.json.JsonObject
	) {
		c.ubus("uci", "set", buildJsonObject {
			put("config", config)
			put("section", section)
			put("values", values)
		})
	}

	private suspend fun reloadDnsProxy(c: LuciClient, action: String) {
		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "dnsproxy")
				put("action", action)
			})
		}
		runCatching {
			c.exec("/etc/init.d/dnsproxy", if (action == "stop") "stop" else "restart")
		}
	}

	suspend fun interfaceConfig(profile: RouterProfile, name: String): IfaceConfig? {
		val values = runCatching { uciSectionMap(client(profile), "network") }
			.getOrDefault(emptyMap())
		val entry = values.entries.firstOrNull { (key, obj) ->
			key == name || obj.str(".name") == name
		} ?: return null
		val data = entry.value
		return IfaceConfig(
			section = data.str(".name") ?: entry.key,
			name = entry.key,
			proto = data.str("proto").orEmpty(),
			device = data.str("device").orEmpty(),
			ipaddr = data.str("ipaddr").orEmpty(),
			netmask = data.str("netmask").orEmpty(),
			gateway = data.str("gateway").orEmpty(),
			dns = data.stringList("dns"),
			mtu = data.str("mtu").orEmpty(),
			metric = data.str("metric").orEmpty(),
			username = data.str("username").orEmpty(),
			password = data.str("password").orEmpty(),
			disabled = data.str("disabled") == "1"
		)
	}

	suspend fun saveInterfaceConfig(profile: RouterProfile, config: IfaceConfig): IfaceConfig? {
		val c = client(profile)
		uciSet(c, "network", config.section, buildJsonObject {
			put("proto", config.proto)
			put("device", config.device)
			put("ipaddr", config.ipaddr)
			put("netmask", config.netmask)
			put("gateway", config.gateway)
			putJsonArray("dns") { config.dns.forEach { add(JsonPrimitive(it)) } }
			put("mtu", config.mtu)
			put("metric", config.metric)
			put("username", config.username)
			put("password", config.password)
			put("disabled", if (config.disabled) "1" else "0")
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "network") })
		reloadNetwork(c)
		return interfaceConfig(profile, config.name)
	}

	suspend fun wifiRadios(profile: RouterProfile): List<WifiRadioInfo> {
		val values = runCatching { uciSectionMap(client(profile), "wireless") }
			.getOrDefault(emptyMap())
		val deviceSections = values.filter { it.value.str(".type") == "wifi-device" }
		return deviceSections.map { (key, device) ->
			val name = device.str(".name") ?: key
			val networks = values
				.filter { (_, obj) ->
					obj.str(".type") == "wifi-iface" &&
						obj.str("device") == name &&
						(obj.str("mode") == null || obj.str("mode") == "ap")
				}
				.map { (sectionKey, obj) ->
					val section = obj.str(".name") ?: sectionKey
					val network = obj.str("network")
					val ssid = obj.str("ssid").orEmpty()
					WifiNetworkInfo(
						section = section,
						ssid = ssid,
						network = network,
						encryption = obj.str("encryption"),
						hidden = obj.str("hidden") == "1",
						isolate = obj.str("isolate") == "1",
						disabled = obj.str("disabled") == "1",
						guest = network?.contains("guest", true) == true ||
							ssid.contains("guest", true) ||
							section.contains("guest", true)
					)
				}
				.sortedBy { it.ssid.lowercase() }
			WifiRadioInfo(
				device = name,
				band = device.str("band"),
				channel = device.str("channel"),
				htmode = device.str("htmode"),
				txpower = device.str("txpower"),
				country = device.str("country"),
				disabled = device.str("disabled") == "1",
				networks = networks
			)
		}
	}

	suspend fun saveWifiRadio(profile: RouterProfile, config: WifiRadioConfig) {
		val c = client(profile)
		uciSet(c, "wireless", config.device, buildJsonObject {
			put("band", config.band)
			put("channel", config.channel)
			put("htmode", config.htmode)
			put("txpower", config.txpower)
			put("country", config.country)
			put("disabled", if (config.disabled) "1" else "0")
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "wireless") })
		reloadWireless(c)
	}

	suspend fun saveWifiNetwork(profile: RouterProfile, config: WifiNetworkConfig) {
		val c = client(profile)
		uciSet(c, "wireless", config.section, buildJsonObject {
			put("ssid", config.ssid)
			put("encryption", config.encryption)
			if (config.key.isNotBlank()) put("key", config.key)
			put("hidden", if (config.hidden) "1" else "0")
			put("isolate", if (config.isolate) "1" else "0")
			put("disabled", if (config.disabled) "1" else "0")
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "wireless") })
		reloadWireless(c)
	}

	suspend fun addWifiNetwork(
		profile: RouterProfile,
		device: String,
		network: String,
		ssid: String,
		key: String,
		isolate: Boolean,
		guest: Boolean = false
	) {
		val c = client(profile)
		if (guest) {
			ensureGuestInfra(c)
		}
		val added = c.ubus("uci", "add", buildJsonObject {
			put("config", "wireless")
			put("type", "wifi-iface")
		})
		val section = runCatching { added.jsonObject.str("section") }.getOrNull()
			?: throw IOException("Роутер не вернул секцию Wi-Fi")
		uciSet(c, "wireless", section, buildJsonObject {
			put("device", device)
			put("network", if (guest) "guest" else network)
			put("mode", "ap")
			put("ssid", ssid)
			put("encryption", "psk2")
			put("key", key)
			put("isolate", if (isolate) "1" else "0")
			put("disabled", "0")
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "wireless") })
		reloadWireless(c)
	}

	private suspend fun ensureGuestInfra(c: LuciClient) {
		if (ensureSection(c, "network", "interface", "guest")) {
			uciSet(c, "network", "guest", buildJsonObject {
				put("proto", "static")
				put("ipaddr", "192.168.2.1")
				put("netmask", "255.255.255.0")
			})
		}

		if (ensureSection(c, "dhcp", "dhcp", "guest")) {
			uciSet(c, "dhcp", "guest", buildJsonObject {
				put("interface", "guest")
				put("start", "100")
				put("limit", "100")
				put("leasetime", "12h")
				put("dhcpv6", "server")
				put("ra", "server")
			})
		}

		if (ensureSection(c, "firewall", "zone", "guest")) {
			uciSet(c, "firewall", "guest", buildJsonObject {
				put("name", "guest")
				put("input", "REJECT")
				put("output", "ACCEPT")
				put("forward", "REJECT")
				put("masq", "1")
				put("mtu_fix", "1")
				putJsonArray("network") { add(JsonPrimitive("guest")) }
			})
		}

		ensureSection(c, "firewall", "forwarding", "guest_wan")
		uciSet(c, "firewall", "guest_wan", buildJsonObject {
			put("src", "guest")
			put("dest", "wan")
		})

		c.ubus("uci", "commit", buildJsonObject { put("config", "network") })
		c.ubus("uci", "commit", buildJsonObject { put("config", "dhcp") })
		c.ubus("uci", "commit", buildJsonObject { put("config", "firewall") })

		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "network")
				put("action", "reload")
			})
		}
		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "firewall")
				put("action", "reload")
			})
		}
		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "dnsmasq")
				put("action", "reload")
			})
		}
	}

	/**
	 * ubus uci get для несуществующей секции возвращает успех с пустым
	 * ответом, поэтому проверяем наличие values/.type.
	 * @return true если секция была создана этим вызовом.
	 */
	private suspend fun ensureSection(
		c: LuciClient,
		config: String,
		type: String,
		name: String
	): Boolean {
		val values = runCatching {
			c.ubus("uci", "get", buildJsonObject {
				put("config", config)
				put("section", name)
			}).jsonObject["values"]?.jsonObject
		}.getOrNull()

		if (values != null && values[".type"] != null)
			return false

		c.ubus("uci", "add", buildJsonObject {
			put("config", config)
			put("type", type)
			put("name", name)
		})

		return true
	}

	suspend fun deleteWifiNetwork(profile: RouterProfile, section: String) {
		val c = client(profile)
		c.ubus("uci", "delete", buildJsonObject {
			put("config", "wireless")
			put("section", section)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "wireless") })
		reloadWireless(c)
	}

	suspend fun firewallRedirects(profile: RouterProfile): List<FirewallRedirect> {
		val c = client(profile)
		return uciSectionMap(c, "firewall")
			.mapNotNull { (key, obj) ->
				if (obj.str(".type") != "redirect") return@mapNotNull null
				val srcDport = obj.str("src_dport") ?: return@mapNotNull null
				val destIp = obj.str("dest_ip") ?: return@mapNotNull null
				val section = obj.str(".name") ?: key
				FirewallRedirect(
					section = section,
					name = obj.str("name").orEmpty(),
					src = obj.str("src").orEmpty(),
					dest = obj.str("dest").orEmpty(),
					srcDport = srcDport,
					destIp = destIp,
					destPort = obj.str("dest_port").orEmpty(),
					proto = obj.str("proto").orEmpty(),
					enabled = obj.str("enabled") != "0"
				)
			}
			.sortedBy { it.name.lowercase() }
	}

	suspend fun saveFirewallRedirect(profile: RouterProfile, config: FirewallRedirectConfig) {
		val c = client(profile)
		val section = config.section ?: runCatching {
			c.ubus("uci", "add", buildJsonObject {
				put("config", "firewall")
				put("type", "redirect")
			}).jsonObject.str("section")
		}.getOrNull()
			?: throw IOException("Роутер не вернул секцию для правила перенаправления")

		c.ubus("uci", "set", buildJsonObject {
			put("config", "firewall")
			put("section", section)
			put("values", buildJsonObject {
				put("name", config.name)
				put("src", config.src)
				put("dest", config.dest)
				put("src_dport", config.srcDport)
				put("dest_ip", config.destIp)
				put("dest_port", config.destPort)
				put("proto", config.proto)
				put("enabled", if (config.enabled) "1" else "0")
				put("target", "DNAT")
			})
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "firewall") })
		reloadFirewall(c)
	}

	suspend fun deleteFirewallRedirect(profile: RouterProfile, section: String) {
		val c = client(profile)
		c.ubus("uci", "delete", buildJsonObject {
			put("config", "firewall")
			put("section", section)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "firewall") })
		reloadFirewall(c)
	}

	suspend fun firewallZones(profile: RouterProfile): List<FirewallZone> {
		val c = client(profile)
		return uciSectionMap(c, "firewall")
			.mapNotNull { (key, obj) ->
				if (obj.str(".type") != "zone") return@mapNotNull null
				val section = obj.str(".name") ?: key
				val name = obj.str("name") ?: section
				val network = when (val el = obj["network"]) {
					is JsonArray -> el.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
						.filter { it.isNotEmpty() }
					null, is JsonNull -> emptyList()
					else -> el.jsonPrimitive.contentOrNull.orEmpty()
						.split(Regex("[,\\s]+"))
						.filter { it.isNotBlank() }
				}
				FirewallZone(
					section = section,
					name = name,
					network = network,
					input = obj.str("input") ?: "REJECT",
					output = obj.str("output") ?: "ACCEPT",
					forward = obj.str("forward") ?: "REJECT",
					masq = obj.str("masq") == "1",
					mtuFix = obj.str("mtu_fix") == "1"
				)
			}
			.sortedBy { it.name.lowercase() }
	}

	suspend fun saveFirewallZone(profile: RouterProfile, config: FirewallZoneConfig) {
		val c = client(profile)
		val section = config.section ?: runCatching {
			c.ubus("uci", "add", buildJsonObject {
				put("config", "firewall")
				put("type", "zone")
			}).jsonObject.str("section")
		}.getOrNull()
			?: throw IOException("Роутер не вернул секцию для зоны firewall")

		c.ubus("uci", "set", buildJsonObject {
			put("config", "firewall")
			put("section", section)
			put("values", buildJsonObject {
				put("name", config.name)
				put("input", config.input)
				put("output", config.output)
				put("forward", config.forward)
				put("masq", if (config.masq) "1" else "0")
				put("mtu_fix", if (config.mtuFix) "1" else "0")
				putJsonArray("network") {
					config.network.split(Regex("[,\\s]+"))
						.filter { it.isNotBlank() }
						.forEach { add(JsonPrimitive(it)) }
				}
			})
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "firewall") })
		reloadFirewall(c)
	}

	suspend fun deleteFirewallZone(profile: RouterProfile, section: String) {
		val c = client(profile)
		c.ubus("uci", "delete", buildJsonObject {
			put("config", "firewall")
			put("section", section)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "firewall") })
		reloadFirewall(c)
	}

	suspend fun firewallRules(profile: RouterProfile): List<FirewallRule> {
		val c = client(profile)
		return uciSectionMap(c, "firewall")
			.mapNotNull { (key, obj) ->
				if (obj.str(".type") != "rule") return@mapNotNull null
				val src = obj.str("src").orEmpty()
				val dest = obj.str("dest").orEmpty()
				val proto = obj.str("proto").orEmpty()
				if (src.isBlank() && dest.isBlank() && proto.isBlank()) return@mapNotNull null
				val section = obj.str(".name") ?: key
				FirewallRule(
					section = section,
					name = obj.str("name").orEmpty(),
					src = src,
					dest = dest,
					proto = proto,
					srcPort = obj.str("src_port").orEmpty(),
					destPort = obj.str("dest_port").orEmpty(),
					target = obj.str("target") ?: "ACCEPT",
					enabled = obj.str("enabled") != "0"
				)
			}
			.sortedBy { it.name.lowercase() }
	}

	suspend fun saveFirewallRule(profile: RouterProfile, config: FirewallRuleConfig) {
		val c = client(profile)
		val section = config.section ?: runCatching {
			c.ubus("uci", "add", buildJsonObject {
				put("config", "firewall")
				put("type", "rule")
			}).jsonObject.str("section")
		}.getOrNull()
			?: throw IOException("Роутер не вернул секцию для правила firewall")

		c.ubus("uci", "set", buildJsonObject {
			put("config", "firewall")
			put("section", section)
			put("values", buildJsonObject {
				put("name", config.name)
				put("src", config.src)
				put("dest", config.dest)
				put("proto", config.proto)
				put("src_port", config.srcPort)
				put("dest_port", config.destPort)
				put("target", config.target)
				put("enabled", if (config.enabled) "1" else "0")
			})
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "firewall") })
		reloadFirewall(c)
	}

	suspend fun deleteFirewallRule(profile: RouterProfile, section: String) {
		val c = client(profile)
		c.ubus("uci", "delete", buildJsonObject {
			put("config", "firewall")
			put("section", section)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "firewall") })
		reloadFirewall(c)
	}

	private suspend fun reloadFirewall(c: LuciClient) {
		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "firewall")
				put("action", "reload")
			})
		}
	}

	suspend fun networkRoutes(profile: RouterProfile): List<NetworkRoute> {
		val c = client(profile)
		return uciSectionMap(c, "network")
			.mapNotNull { (key, obj) ->
				if (obj.str(".type") != "route") return@mapNotNull null
				val target = obj.str("target") ?: "0.0.0.0"
				val netmask = obj.str("netmask") ?: "255.255.255.0"
				val gateway = obj.str("gateway").orEmpty()
				val iface = obj.str("interface").orEmpty()
				val metric = obj.str("metric").orEmpty()
				if (gateway.isBlank() && iface.isBlank()) return@mapNotNull null
				val section = obj.str(".name") ?: key
				NetworkRoute(
					section = section,
					target = target,
					netmask = netmask,
					gateway = gateway,
					iface = iface,
					metric = metric,
					enabled = obj.str("disabled") != "1"
				)
			}
			.sortedBy { it.target }
	}

	suspend fun saveNetworkRoute(profile: RouterProfile, config: NetworkRouteConfig) {
		val c = client(profile)
		val section = config.section ?: runCatching {
			c.ubus("uci", "add", buildJsonObject {
				put("config", "network")
				put("type", "route")
			}).jsonObject.str("section")
		}.getOrNull()
			?: throw IOException("Роутер не вернул секцию для маршрута")

		c.ubus("uci", "set", buildJsonObject {
			put("config", "network")
			put("section", section)
			put("values", buildJsonObject {
				put("target", config.target)
				put("netmask", config.netmask)
				put("gateway", config.gateway)
				put("interface", config.iface)
				put("metric", config.metric)
				put("disabled", if (config.enabled) "0" else "1")
			})
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "network") })
		reloadNetwork(c)
	}

	suspend fun deleteNetworkRoute(profile: RouterProfile, section: String) {
		val c = client(profile)
		c.ubus("uci", "delete", buildJsonObject {
			put("config", "network")
			put("section", section)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "network") })
		reloadNetwork(c)
	}

	suspend fun vpnInterfaces(profile: RouterProfile): List<VpnInterface> {
		val c = client(profile)
		return uciSectionMap(c, "network")
			.mapNotNull { (key, obj) ->
				if (obj.str(".type") != "interface") return@mapNotNull null
				val proto = obj.str("proto") ?: return@mapNotNull null
				if (proto !in listOf("amneziawg", "wireguard")) return@mapNotNull null
				val section = obj.str(".name") ?: key
				VpnInterface(section = section, proto = proto)
			}
	}

	suspend fun vpnPeers(profile: RouterProfile, iface: String, proto: String): List<VpnPeer> {
		val c = client(profile)
		val type = "${proto}_${iface}"
		return uciSectionMap(c, "network")
			.mapNotNull { (key, obj) ->
				if (obj.str(".type") != type) return@mapNotNull null
				val section = obj.str(".name") ?: key
				val allowedIps = when (val el = obj["allowed_ips"]) {
					is JsonArray -> el.mapNotNull { it.jsonPrimitive.contentOrNull?.trim() }
						.filter { it.isNotEmpty() }
						.joinToString(" ")
					null, is JsonNull -> ""
					else -> el.jsonPrimitive.contentOrNull.orEmpty()
				}
				VpnPeer(
					section = section,
					iface = iface,
					proto = proto,
					description = obj.str("description").orEmpty(),
					publicKey = obj.str("public_key").orEmpty(),
					endpointHost = obj.str("endpoint_host").orEmpty(),
					endpointPort = obj.str("endpoint_port").orEmpty(),
					allowedIps = allowedIps,
					keepalive = obj.str("persistent_keepalive").orEmpty(),
					presharedKey = obj.str("preshared_key").orEmpty()
				)
			}
			.sortedBy { it.description.lowercase() }
	}

	suspend fun saveVpnPeer(profile: RouterProfile, config: VpnPeerConfig) {
		val c = client(profile)
		val type = "${config.proto}_${config.iface}"
		val section = config.section ?: runCatching {
			c.ubus("uci", "add", buildJsonObject {
				put("config", "network")
				put("type", type)
			}).jsonObject.str("section")
		}.getOrNull()
			?: throw IOException("Роутер не вернул секцию для VPN peer")

		c.ubus("uci", "set", buildJsonObject {
			put("config", "network")
			put("section", section)
			put("values", buildJsonObject {
				put("description", config.description)
				put("public_key", config.publicKey)
				put("endpoint_host", config.endpointHost)
				put("endpoint_port", config.endpointPort)
				putJsonArray("allowed_ips") {
					config.allowedIps.split(Regex("[,\\s]+"))
						.filter { it.isNotBlank() }
						.forEach { add(JsonPrimitive(it)) }
				}
				put("persistent_keepalive", config.keepalive)
				if (config.presharedKey.isNotEmpty()) put("preshared_key", config.presharedKey)
				put("route_allowed_ips", "0")
			})
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "network") })
		reloadNetwork(c)
	}

	suspend fun deleteVpnPeer(profile: RouterProfile, section: String) {
		val c = client(profile)
		c.ubus("uci", "delete", buildJsonObject {
			put("config", "network")
			put("section", section)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "network") })
		reloadNetwork(c)
	}

	suspend fun zerotierNetworks(profile: RouterProfile): List<ZeroTierNetwork> {
		val c = client(profile)
		return uciSectionMap(c, "zerotier")
			.mapNotNull { (key, obj) ->
				if (obj.str(".type") != "network") return@mapNotNull null
				val section = obj.str(".name") ?: key
				val id = obj.str("id").orEmpty()
				val name = obj.str("name") ?: ("ZT " + id.take(8))
				ZeroTierNetwork(
					section = section,
					name = name,
					id = id,
					allowManaged = obj.str("allow_managed") == "1",
					allowGlobal = obj.str("allow_global") == "1",
					allowDefault = obj.str("allow_default") == "1",
					allowDns = obj.str("allow_dns") == "1"
				)
			}
	}

	suspend fun saveZeroTierNetwork(profile: RouterProfile, config: ZeroTierNetworkConfig) {
		val c = client(profile)
		val section = config.section ?: runCatching {
			c.ubus("uci", "add", buildJsonObject {
				put("config", "zerotier")
				put("type", "network")
			}).jsonObject.str("section")
		}.getOrNull()
			?: throw IOException("Роутер не вернул секцию для ZeroTier сети")

		c.ubus("uci", "set", buildJsonObject {
			put("config", "zerotier")
			put("section", section)
			put("values", buildJsonObject {
				put("id", config.id)
				put("name", config.name)
				put("allow_managed", if (config.allowManaged) "1" else "0")
				put("allow_global", if (config.allowGlobal) "1" else "0")
				put("allow_default", if (config.allowDefault) "1" else "0")
				put("allow_dns", if (config.allowDns) "1" else "0")
			})
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "zerotier") })
		reloadZeroTier(c)
	}

	suspend fun deleteZeroTierNetwork(profile: RouterProfile, section: String) {
		val c = client(profile)
		c.ubus("uci", "delete", buildJsonObject {
			put("config", "zerotier")
			put("section", section)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "zerotier") })
		reloadZeroTier(c)
	}

	private suspend fun reloadZeroTier(c: LuciClient) {
		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "zerotier")
				put("action", "reload")
			})
		}
	}



	private fun parseVersions(data: JsonObject): ZapretVersionState =
		ZapretVersionState(
			testedAt = data.str("ts"),
			items = data["items"]?.jsonArray?.mapNotNull { el ->
				val o = el as? JsonObject ?: return@mapNotNull null
				val name = o.str("name") ?: return@mapNotNull null
				ZapretVersionItem(
					name = name,
					installed = o.str("installed") ?: "",
					latest = o.str("latest") ?: ""
				)
			}.orEmpty(),
			pending = data.bool("pending") == true,
			next = data.str("next")?.takeIf { it.isNotBlank() }
		)

	private fun parseTgVariant(id: String, title: String, data: JsonObject): ZapretTgVariant =
		ZapretTgVariant(
			id = id,
			title = title,
			installed = data.str(id) == "installed",
			running = data.bool("${id}_running") == true,
			version = data.str("${id}_version")?.takeIf { it.isNotBlank() },
			latest = data.str("${id}_latest")?.takeIf { it.isNotBlank() },
			port = data.str("${id}_port")?.takeIf { it.isNotBlank() },
			link = (data.str("link_$id") ?: data.str("${id}_link"))?.takeIf { it.isNotBlank() }
		)

	private fun parseJobRef(result: JsonElement): ZapretJobRef {
		val obj = result as? JsonObject ?: return ZapretJobRef(false, null)
		return ZapretJobRef(
			started = obj.bool("started") == true,
			job = obj.str("job")?.takeIf { it.isNotBlank() }
		)
	}

	private suspend fun loadFlowseal(c: LuciClient): List<ZapretStrategy> {
		var data = c.ubus("zapret-manager", "strategy_list_flowseal", buildJsonObject {
			put("action", "list")
		}).jsonObject
		if (data.bool("started") == true) {
			waitZapretJob(c, data.str("job") ?: "flowseal_download")
			data = c.ubus("zapret-manager", "strategy_list_flowseal", buildJsonObject {
				put("action", "list")
			}).jsonObject
		}
		return parseStrategyItems(data)
	}

	private suspend fun waitZapretJob(c: LuciClient, job: String, timeoutMs: Long = 90_000) {
		val deadline = System.currentTimeMillis() + timeoutMs
		while (System.currentTimeMillis() < deadline) {
			val done = runCatching {
				c.ubus("zapret-manager", "job_status", buildJsonObject { put("job", job) })
					.jsonObject
					.bool("done") == true
			}.getOrDefault(false)
			if (done) return
			delay(1000)
		}
	}

	private suspend fun applyPending(c: LuciClient, result: JsonElement) {
		if ((result as? JsonObject)?.bool("pending") == true) {
			c.ubus("zapret-manager", "zapret_pending", buildJsonObject {
				put("action", "apply")
			})
		}
	}

	private fun parseStrategyItems(data: JsonObject): List<ZapretStrategy> =
		data["items"]?.jsonArray?.mapNotNull { el ->
			val obj = el as? JsonObject ?: return@mapNotNull null
			val id = obj.str("id") ?: return@mapNotNull null
			ZapretStrategy(id, obj.str("label") ?: id)
		}.orEmpty()

	private fun parseDiscord(data: JsonObject): ZapretDiscord =
		ZapretDiscord(
			current = data.str("current"),
			available = data["available"]?.jsonArray
				?.mapNotNull { it.jsonPrimitive.contentOrNull }
				.orEmpty(),
			fake = data.str("current_fake"),
			active = data.bool("active") == true
		)

	private fun parseGame(data: JsonObject): ZapretGame =
		ZapretGame(
			current = data.str("current"),
			fake = data.str("fake"),
			active = data.bool("active") == true,
			xtreme = data.bool("xtreme") == true
		)

	private fun parseExclusions(data: JsonObject): List<ZapretExclusion> =
		data["devices"]?.jsonArray?.mapNotNull { el ->
			val obj = el as? JsonObject ?: return@mapNotNull null
			val ip = obj.str("ip") ?: return@mapNotNull null
			ZapretExclusion(
				ip = ip,
				name = obj.str("name") ?: ip,
				excluded = obj.bool("excluded") == true
			)
		}.orEmpty()


	private suspend fun uciSectionMap(c: LuciClient, config: String): Map<String, JsonObject> {
		val root = c.ubus("uci", "get", buildJsonObject { put("config", config) }).jsonObject
		val values = (root["values"] as? JsonObject) ?: root
		return values.entries.mapNotNull { (key, el) ->
			(el as? JsonObject)?.let { key to it }
		}.toMap()
	}

	private fun JsonObject.stringOrArray(key: String): String? =
		when (val el = this[key]) {
			is JsonArray -> el.firstOrNull()?.jsonPrimitive?.contentOrNull
			null, is JsonNull -> null
			else -> el.jsonPrimitive.contentOrNull
		}

	private suspend fun reloadDhcp(c: LuciClient) {
		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "dnsmasq")
				put("action", "restart")
			})
		}
		runCatching { c.exec("/etc/init.d/dnsmasq", "restart") }
	}

	suspend fun interfaces(profile: RouterProfile): List<IfaceInfo> {
		val c = client(profile)
		val root = c.ubus("network.interface", "dump").jsonObject
		val array = root["interface"]?.jsonArray ?: JsonArray(emptyList())
		val netDev = parseNetDev(readText(c, "/proc/net/dev"))

		return array.mapNotNull { el ->
			val o = el as? JsonObject ?: return@mapNotNull null
			val stats = o["statistics"]?.jsonObject
			val device = o.str("device")
			val counters = device?.let { netDev[it] }
				?: o.str("l3_device")?.let { netDev[it] }
				?: o.str("interface")?.let { netDev[it] }
			IfaceInfo(
				name = o.str("interface") ?: return@mapNotNull null,
				up = o.bool("up") == true,
				proto = o.str("proto"),
				device = device,
				ipv4 = o.firstIpv4(),
				rxBytes = stats?.get("rx_bytes")?.jsonPrimitive?.longOrNull ?: counters?.first ?: 0L,
				txBytes = stats?.get("tx_bytes")?.jsonPrimitive?.longOrNull ?: counters?.second ?: 0L,
				uptime = o.long("uptime") ?: 0L
			)
		}.sortedWith(compareByDescending<IfaceInfo> { it.up }.thenBy { it.name })
	}

	private fun parseNetDev(text: String?): Map<String, Pair<Long, Long>> {
		if (text == null) return emptyMap()
		val result = mutableMapOf<String, Pair<Long, Long>>()
		text.lineSequence().drop(2).forEach { line ->
			val parts = line.trim().split(Regex("\\s+"))
			if (parts.size < 10) return@forEach
			val name = parts[0].removeSuffix(":")
			val rx = parts[1].toLongOrNull() ?: return@forEach
			val tx = parts[9].toLongOrNull() ?: return@forEach
			result[name] = rx to tx
		}
		return result
	}

	suspend fun radios(profile: RouterProfile): List<RadioInfo> {
		val c = client(profile)
		// На роутерах без Wi-Fi или с урезанным ACL iwinfo недоступен — это не ошибка.
		val devicesRoot = runCatching { c.ubus("iwinfo", "devices").jsonObject }.getOrNull()
			?: return emptyList()
		val devices = devicesRoot["devices"]?.jsonArray ?: JsonArray(emptyList())

		val names = devices.mapNotNull { el ->
			runCatching { el.jsonPrimitive.contentOrNull }.getOrNull()
				?: (el as? JsonObject)?.str("name")
		}

		val sections = runCatching { wirelessSections(c) }.getOrDefault(emptyList())
		val firstSection = sections.firstOrNull()
		val guestSection = sections.firstOrNull { it.guest }

		return names.mapNotNull { device ->
			val info = runCatching {
				c.ubus("iwinfo", "info", buildJsonObject { put("device", device) }).jsonObject
			}.getOrNull() ?: return@mapNotNull null

			val ssid = info.str("ssid").orEmpty()
			val section = sections.firstOrNull { it.ssid == ssid } ?: firstSection

			RadioInfo(
				device = device,
				ssid = ssid,
				channel = info["channel"]?.jsonPrimitive?.intOrNull,
				signal = info["signal"]?.jsonPrimitive?.intOrNull,
				mode = info.str("mode"),
				sectionId = section?.id,
				guest = guestSection != null,
				guestSectionId = guestSection?.id,
				guestEnabled = guestSection != null && !guestSection.disabled
			)
		}
	}

	suspend fun wifiStations(profile: RouterProfile): List<WifiStation> {
		val c = client(profile)
		val devicesRoot = runCatching { c.ubus("iwinfo", "devices").jsonObject }.getOrNull()
			?: return emptyList()
		val devices = devicesRoot["devices"]?.jsonArray ?: JsonArray(emptyList())
		val names = devices.mapNotNull { el ->
			runCatching { el.jsonPrimitive.contentOrNull }.getOrNull()
				?: (el as? JsonObject)?.str("name")
		}

		val leases = runCatching { dhcpLeases(profile) }.getOrDefault(emptyList())
		val leasesByMac = leases.associateBy { it.mac.uppercase() }

		val stations = mutableListOf<WifiStation>()
		for (device in names) {
			val root = runCatching {
				c.ubus("iwinfo", "assoclist", buildJsonObject { put("device", device) }).jsonObject
			}.getOrNull() ?: continue
			val results = root["results"]?.jsonArray ?: continue
			for (el in results) {
				val obj = el as? JsonObject ?: continue
				val mac = obj.str("mac").orEmpty().uppercase()
				val lease = leasesByMac[mac]
				stations.add(parseWifiStation(obj, lease))
			}
		}

		return stations.sortedWith(
			compareByDescending<WifiStation> { it.signal ?: Int.MIN_VALUE }
		)
	}

	suspend fun wifiScan(profile: RouterProfile, device: String): List<WifiScanNetwork> {
		val c = client(profile)
		val root = c.ubus("iwinfo", "scan", buildJsonObject { put("device", device) }).jsonObject
		val results = root["results"]?.jsonArray ?: JsonArray(emptyList())
		return results
			.mapNotNull { it as? JsonObject }
			.map { parseScanNetwork(it) }
			.filter { it.bssid.isNotBlank() }
			.sortedByDescending { it.signal ?: Int.MIN_VALUE }
	}

	suspend fun setWifi(profile: RouterProfile, sectionId: String, ssid: String, password: String?) {
		val c = client(profile)
		val values = buildJsonObject {
			put("ssid", ssid)
			if (!password.isNullOrBlank()) {
				put("key", password)
				put("encryption", "psk2")
			}
		}

		c.ubus("uci", "set", buildJsonObject {
			put("config", "wireless")
			put("section", sectionId)
			put("values", values)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "wireless") })
		reloadWireless(c)
	}

	suspend fun setGuest(profile: RouterProfile, sectionId: String, enabled: Boolean) {
		val c = client(profile)
		c.ubus("uci", "set", buildJsonObject {
			put("config", "wireless")
			put("section", sectionId)
			put("values", buildJsonObject { put("disabled", if (enabled) "0" else "1") })
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "wireless") })
		reloadWireless(c)
	}

	private suspend fun reloadWireless(c: LuciClient) {
		// file.exec часто закрыт ACL, а luci.setInitAction доступен обычному root-сеансу.
		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "network")
				put("action", "reload")
			})
		}
		runCatching { c.exec("wifi", "reload") }
	}

	suspend fun services(profile: RouterProfile): List<ServiceInfo> {
		val root = client(profile).ubus("service", "list").jsonObject
		return root.keys.map { name ->
			val instances = root[name]?.jsonObject?.get("instances")?.jsonObject
			val running = instances?.values?.any { instance ->
				(instance as? JsonObject)?.get("running")?.jsonPrimitive?.booleanOrNull == true
			} ?: false
			ServiceInfo(name, running, instances?.size ?: 0)
		}.sortedWith(compareByDescending<ServiceInfo> { it.running }.thenBy { it.name })
	}

	suspend fun restartService(profile: RouterProfile, name: String): ExecResult {
		return serviceAction(profile, name, "restart")
	}

	suspend fun serviceAction(profile: RouterProfile, name: String, action: String): ExecResult {
		val c = client(profile)

		// Основной путь: ubus luci.setInitAction (работает при обычном ACL root).
		val viaLuci = runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", name)
				put("action", action)
			})
		}.getOrNull()
		val luciOk = viaLuci?.jsonObject?.get("result")?.jsonPrimitive?.booleanOrNull == true
		if (luciOk) return ExecResult(0, "", "")

		val result = c.exec("/etc/init.d/$name", action)
		if (result.code != 0 && action != "stop" && action != "disable") {
			val fallback = c.exec("/etc/init.d/$name", "reload")
			if (fallback.code == 0) return fallback
		}
		return result
	}

	suspend fun interfaceAction(profile: RouterProfile, name: String, action: String) {
		client(profile).ubus("network.interface.$name", action)
	}

	suspend fun restartInterface(profile: RouterProfile, name: String) {
		val c = client(profile)
		val downOk = runCatching { c.ubus("network.interface.$name", "down") }.isSuccess
		if (!downOk) {
			reloadNetwork(c)
			return
		}
		delay(1200)
		runCatching { c.ubus("network.interface.$name", "up") }
			.onFailure { reloadNetwork(c) }
	}

	private suspend fun reloadNetwork(c: LuciClient) {
		runCatching {
			c.ubus("luci", "setInitAction", buildJsonObject {
				put("name", "network")
				put("action", "reload")
			})
		}
	}

	suspend fun reboot(profile: RouterProfile) {
		val c = client(profile)
		try {
			c.ubus("system", "reboot")
		} catch (e: Exception) {
			c.exec("reboot")
		}
	}

	suspend fun updateLists(profile: RouterProfile): String {
		val command = profile.updateCommand.ifBlank { "/etc/init.d/zapret restart" }
		val c = client(profile)

		// Команды вида /etc/init.d/<служба> <действие> умеет выполнять luci.setInitAction.
		val init = INIT_COMMAND_RE.matchEntire(command.trim())
		if (init != null) {
			val name = init.groupValues[1]
			val action = init.groupValues[2]
			val viaLuci = runCatching {
				c.ubus("luci", "setInitAction", buildJsonObject {
					put("name", name)
					put("action", action)
				})
			}.getOrNull()
			if (viaLuci?.jsonObject?.get("result")?.jsonPrimitive?.booleanOrNull == true) {
				return "Служба $name: $action"
			}
		}

		val result = c.exec("/bin/sh", "-c", command)
		if (result.code != 0) {
			throw IOException(result.stderr.ifBlank { "Команда завершилась с кодом ${result.code}" })
		}
		return result.stdout.ifBlank { "Готово" }
	}

	internal fun buildZapret2FinderArgs(req: Zapret2FinderRequest): String {
		val allowedLevels = setOf("veryquick", "quick", "standard", "force")
		if (req.level !in allowedLevels) {
			throw IllegalArgumentException("неверный уровень: ${req.level}")
		}
		if (req.jobs !in 1..64) {
			throw IllegalArgumentException("jobs должен быть от 1 до 64")
		}
		if (req.timeoutSec !in 1..30) {
			throw IllegalArgumentException("timeoutSec должен быть от 1 до 30")
		}
		if (req.maxFound !in 1..20) {
			throw IllegalArgumentException("maxFound должен быть от 1 до 20")
		}
		val normalized = LinkedHashSet<String>()
		for (raw in req.domains) {
			val domain = raw.trim().lowercase()
			if (domain.isEmpty()) continue
			if (domain.length > 253 || !ZAPRET2_DOMAIN_RE.matches(domain)) {
				throw IllegalArgumentException("некорректный домен: $raw")
			}
			normalized.add(domain)
		}
		if (!req.builtin && normalized.isEmpty()) {
			throw IllegalArgumentException("укажите домены или включите встроенный список")
		}
		val sb = StringBuilder("-j")
		if (req.builtin) sb.append(" --builtin")
		for (domain in normalized) {
			sb.append(" -d ").append(domain)
		}
		sb.append(" --scan ").append(req.level)
		sb.append(" --jobs ").append(req.jobs)
		sb.append(" --timeout ").append(req.timeoutSec)
		sb.append(" --max-found ").append(req.maxFound)
		return sb.toString()
	}

	internal fun parseZapret2FinderOutput(raw: String): Pair<Int, List<Zapret2FinderResult>> {
		val jsonStart = raw.lineSequence()
			.mapIndexedNotNull { index, line -> if (line.startsWith("{")) index else null }
			.firstOrNull() ?: return 0 to emptyList()
		val jsonText = raw.lines().drop(jsonStart).joinToString("\n")
		return runCatching {
			val parsed = ZAPRET2_FINDER_JSON.decodeFromString(Zapret2FinderJson.serializer(), jsonText)
			parsed.totalHosts to parsed.results.map { Zapret2FinderResult(it.fixed, it.total, it.strategy) }
		}.getOrDefault(0 to emptyList())
	}

	internal fun zapret2FinderLog(raw: String): String {
		val jsonStart = raw.lineSequence()
			.mapIndexedNotNull { index, line -> if (line.startsWith("{")) index else null }
			.firstOrNull()
		val text = if (jsonStart == null) raw else raw.lines().take(jsonStart).joinToString("\n")
		val trimmed = text.trim()
		return if (trimmed.length <= 2000) trimmed else trimmed.takeLast(2000)
	}

	internal fun sanitizeZapret2Strategy(args: String): String? {
		val normalized = args.trim()
			.replace('\n', ' ')
			.replace('\r', ' ')
			.replace(Regex("\\s+"), " ")
			.trim()
		if (normalized.isEmpty()) return null
		return if (ZAPRET2_STRATEGY_RE.matches(normalized)) normalized else null
	}

	internal fun zapret2BlobNames(args: String): List<String> {
		val out = LinkedHashSet<String>()
		ZAPRET2_BLOB_RE.findAll(args).forEach { m ->
			val name = m.groupValues[1]
			if (!name.startsWith("0x")) out.add(name)
		}
		return out.toList()
	}

	suspend fun zapret2FinderStatus(profile: RouterProfile): Zapret2FinderState {
		val c = client(profile)
		val script = """
			if [ -x /opt/zapret2/zapret2-finder ] && [ -f /etc/init.d/zapret2 ]; then echo WRT_AVAIL=1; else echo WRT_AVAIL=0; fi
			if pidof zapret2-finder >/dev/null 2>&1 || pgrep -f '^/opt/zapret2/zapret2-finder' >/dev/null 2>&1; then echo WRT_RUN=1; else echo WRT_RUN=0; fi
			if [ -f /tmp/wrt-z2f.done ]; then echo WRT_DONE=1; else echo WRT_DONE=0; fi
			echo "WRT_RC=$(cat /tmp/wrt-z2f.rc 2>/dev/null)"
			echo WRT_OUT_BEGIN
			cat /tmp/wrt-z2f.out 2>/dev/null
		""".trimIndent()
		return runCatching {
			val res = c.exec("/bin/sh", "-c", script)
			val lines = res.stdout.lines()
			fun marker(name: String): String? = lines.firstOrNull { it.startsWith("$name=") }?.substringAfter('=')
			val available = marker("WRT_AVAIL") == "1"
			val running = marker("WRT_RUN") == "1"
			val rawExit = marker("WRT_RC")?.trim()?.toIntOrNull()
			// 128+ — подбор убит сигналом (нажат «Остановить»), это не ошибка.
			val cancelled = rawExit != null && rawExit >= 128
			val done = marker("WRT_DONE") == "1" && !cancelled
			val exitCode = if (cancelled) null else rawExit
			val outIndex = lines.indexOf("WRT_OUT_BEGIN")
			val raw = if (outIndex >= 0) lines.drop(outIndex + 1).joinToString("\n") else ""
			val (totalHosts, results) = parseZapret2FinderOutput(raw)
			val log = zapret2FinderLog(raw)
			val error = when {
				!available -> "zapret2-finder не найден"
				done && exitCode != 0 && results.isEmpty() -> "zapret2-finder завершился с ошибкой (код ${exitCode ?: "?"})"
				else -> null
			}
			Zapret2FinderState(
				available = available,
				running = running,
				done = done,
				exitCode = exitCode,
				totalHosts = totalHosts,
				results = results,
				log = log,
				error = error
			)
		}.getOrElse {
			Zapret2FinderState(
				available = false,
				running = false,
				done = false,
				exitCode = null,
				totalHosts = 0,
				results = emptyList(),
				log = "",
				error = null
			)
		}
	}

	suspend fun zapret2FinderStart(profile: RouterProfile, request: Zapret2FinderRequest) {
		val c = client(profile)
		val status = zapret2FinderStatus(profile)
		if (!status.available) {
			throw IllegalStateException("zapret2-finder не найден — установите Zapret2")
		}
		if (status.running) {
			throw IllegalStateException("подбор уже идёт")
		}
		val args = buildZapret2FinderArgs(request)
		val script = "rm -f /tmp/wrt-z2f.out /tmp/wrt-z2f.rc /tmp/wrt-z2f.done; " +
			"nohup sh -c '/opt/zapret2/zapret2-finder $args > /tmp/wrt-z2f.out 2>&1; " +
			"echo $? > /tmp/wrt-z2f.rc; sleep 1; /etc/init.d/zapret2 restart >/dev/null 2>&1; " +
			"touch /tmp/wrt-z2f.done' >/dev/null 2>&1 </dev/null &"
		val result = c.exec("/bin/sh", "-c", script)
		if (result.code != 0) {
			throw IllegalStateException(result.stderr.ifBlank { "не удалось запустить подбор" })
		}
	}

	suspend fun zapret2FinderStop(profile: RouterProfile) {
		val c = client(profile)
		val script = """
			for p in ${'$'}(pidof zapret2-finder 2>/dev/null) ${'$'}(pgrep -f '^/opt/zapret2/zapret2-finder' 2>/dev/null); do kill ${'$'}p 2>/dev/null; done
			sleep 1
			for p in ${'$'}(pidof zapret2-finder 2>/dev/null) ${'$'}(pgrep -f '^/opt/zapret2/zapret2-finder' 2>/dev/null); do kill -9 ${'$'}p 2>/dev/null; done
			for p in $(ps w | awk '/nfqws2/ && /--qnum=/ && !/awk/ {print ${'$'}1}'); do kill -9 ${'$'}p 2>/dev/null; done
			for t in $(nft list tables 2>/dev/null | awk '/zapret2_finder_/ {print ${'$'}3}'); do nft delete table inet ${'$'}t 2>/dev/null; done
			rm -f /tmp/wrt-z2f.out /tmp/wrt-z2f.rc /tmp/wrt-z2f.done
			/etc/init.d/zapret2 restart >/dev/null 2>&1
		""".trimIndent()
		c.exec("/bin/sh", "-c", script)
	}

	suspend fun zapret2FinderApply(profile: RouterProfile, strategy: String, exclusive: Boolean): String {
		val c = client(profile)
		val clean = sanitizeZapret2Strategy(strategy) ?: throw IllegalArgumentException("некорректная стратегия")
		val sections = uciSectionMap(c, "zapret2")
		for (name in zapret2BlobNames(clean)) {
			// fake_default_tls / fake_default_quic и т.п. — встроенные блобы nfqws2, регистрировать не нужно.
			if (name.startsWith("fake_default_")) continue
			val exact = sections.entries.firstOrNull { (key, obj) ->
				obj.str(".type") == "blob" && (key == name || obj.str(".name") == name)
			}
			if (exact != null) {
				uciSet(c, "zapret2", name, buildJsonObject { put("enabled", "1") })
				continue
			}
			// Секция с тем же файлом, но другим именем: имя секции = имя блоба в nfqws2,
			// поэтому создаём отдельную секцию с точным именем.
			val existingPath = sections.entries.firstOrNull { (_, obj) ->
				obj.str(".type") == "blob" && (
					obj.str("path")?.endsWith("/$name.bin") == true ||
						obj.str("path")?.endsWith("/$name") == true
					)
			}?.value?.str("path")
			val path = existingPath ?: listOf(
				"/opt/zapret2/files/fake/$name.bin",
				"/opt/zapret2/files/fake/$name"
			).firstOrNull { p ->
				c.exec("/bin/sh", "-c", "test -f '$p'").code == 0
			} ?: throw IllegalStateException("не найден blob $name")
			c.ubus("uci", "add", buildJsonObject {
				put("config", "zapret2")
				put("type", "blob")
				put("name", name)
			})
			uciSet(c, "zapret2", name, buildJsonObject {
				put("path", path)
				put("enabled", "1")
			})
		}
		if (exclusive) {
			for ((key, obj) in sections) {
				if (obj.str(".type") != "strategy") continue
				val section = obj.str(".name") ?: key
				if (section == "wrt_finder") continue
				if (obj.str("enabled") == "0") continue
				uciSet(c, "zapret2", section, buildJsonObject { put("enabled", "0") })
			}
		}
		runCatching {
			c.ubus("uci", "delete", buildJsonObject {
				put("config", "zapret2")
				put("section", "wrt_finder")
			})
		}
		c.ubus("uci", "add", buildJsonObject {
			put("config", "zapret2")
			put("type", "strategy")
			put("name", "wrt_finder")
		})
		uciSet(c, "zapret2", "wrt_finder", buildJsonObject {
			put("enabled", "1")
			put("port", "80,443")
			putJsonArray("protocol") { add(JsonPrimitive("tcp")) }
			putJsonArray("filter_l3") { add(JsonPrimitive("ipv4")) }
			putJsonArray("filter_l7") {
				add(JsonPrimitive("tls"))
				add(JsonPrimitive("http"))
			}
			put("script", clean)
		})
		c.ubus("uci", "commit", buildJsonObject { put("config", "zapret2") })
		val restarted = runCatching {
			c.ubus("zapret-manager", "zapret2_action", buildJsonObject { put("action", "restart") })
		}.isSuccess
		if (!restarted) {
			runCatching { c.exec("/etc/init.d/zapret2", "restart") }
		}
		return "wrt_finder"
	}

	suspend fun zapret2FinderRemove(profile: RouterProfile) {
		val c = client(profile)
		runCatching {
			c.ubus("uci", "delete", buildJsonObject {
				put("config", "zapret2")
				put("section", "wrt_finder")
			})
		}
		c.ubus("uci", "commit", buildJsonObject { put("config", "zapret2") })
		val restarted = runCatching {
			c.ubus("zapret-manager", "zapret2_action", buildJsonObject { put("action", "restart") })
		}.isSuccess
		if (!restarted) {
			runCatching { c.exec("/etc/init.d/zapret2", "restart") }
		}
	}

	internal fun parseZapret2TestState(obj: JsonObject): Zapret2TestState {
		val results = (obj["results"] as? JsonArray)
			?.mapNotNull { el ->
				val o = el as? JsonObject ?: return@mapNotNull null
				val name = o.str("name")?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
				Zapret2TestResult(
					name = name,
					ok = o["ok"]?.jsonPrimitive?.intOrNull ?: 0,
					total = o["total"]?.jsonPrimitive?.intOrNull ?: 0
				)
			}
			?: emptyList()
		return Zapret2TestState(
			available = obj.bool("available") == true,
			running = obj.bool("running") == true,
			done = obj.bool("done") == true,
			rc = obj["rc"]?.jsonPrimitive?.intOrNull,
			mode = obj.str("mode").orEmpty(),
			scope = obj.str("scope").orEmpty(),
			index = obj["index"]?.jsonPrimitive?.intOrNull ?: 0,
			total = obj["total"]?.jsonPrimitive?.intOrNull ?: 0,
			current = obj.str("current").orEmpty(),
			results = results,
			log = obj.str("log").orEmpty(),
			error = obj.str("error")?.takeIf { it.isNotBlank() }
		)
	}

	private suspend fun z2tCall(
		profile: RouterProfile,
		method: String,
		args: JsonObject = JsonObject(emptyMap())
	): JsonObject {
		val obj = try {
			client(profile).ubus("zapret-manager", method, args).jsonObject
		} catch (e: SessionExpiredException) {
			throw e
		} catch (e: Exception) {
			throw IllegalStateException(
				"Тест стратегий Zapret2 не установлен на роутере — запустите install.sh из router/zapret-manager",
				e
			)
		}
		val err = obj.str("error")?.takeIf { it.isNotBlank() }
		if (err != null) throw IllegalStateException(err)
		return obj
	}

	suspend fun zapret2TestStatus(profile: RouterProfile): Zapret2TestState {
		return try {
			parseZapret2TestState(z2tCall(profile, "z2t_status"))
		} catch (e: SessionExpiredException) {
			throw e
		} catch (e: IllegalStateException) {
			Zapret2TestState(
				available = false,
				running = false,
				done = false,
				rc = null,
				mode = "",
				scope = "",
				index = 0,
				total = 0,
				current = "",
				results = emptyList(),
				log = "",
				error = e.message
			)
		}
	}

	suspend fun zapret2TestStart(
		profile: RouterProfile,
		mode: String,
		scope: String,
		domains: List<String>
	) {
		val normalizedMode = mode.trim().lowercase()
		val normalizedScope = scope.trim().lowercase()
		require(normalizedMode in setOf("all", "youtube", "discord", "custom", "current")) {
			"неизвестный режим теста: $mode"
		}
		require(normalizedScope in setOf("all", "on")) {
			"неизвестный scope теста: $scope"
		}
		val joined = domains
			.map { it.trim().lowercase() }
			.filter { it.isNotEmpty() }
			.joinToString(" ")
		z2tCall(
			profile,
			"z2t_start",
			buildJsonObject {
				put("mode", normalizedMode)
				put("scope", normalizedScope)
				put("domains", joined)
			}
		)
	}

	suspend fun zapret2TestStop(profile: RouterProfile) {
		z2tCall(profile, "z2t_stop")
	}

	suspend fun zapret2TestApply(profile: RouterProfile, name: String, exclusive: Boolean): String {
		val clean = name.trim()
		require(clean.isNotEmpty()) { "не указано имя стратегии" }
		z2tCall(
			profile,
			"z2t_apply",
			buildJsonObject {
				put("name", clean)
				put("exclusive", if (exclusive) "1" else "0")
			}
		)
		return clean
	}

	suspend fun zapret2TestClear(profile: RouterProfile) {
		z2tCall(profile, "z2t_clear")
	}

	suspend fun backup(profile: RouterProfile): ByteArray {
		val c = client(profile)
		val result = c.exec("sysupgrade", "-b", "/tmp/koka-backup.tar.gz")
		if (result.code != 0) {
			throw IOException(result.stderr.ifBlank { "Не удалось создать бэкап" })
		}
		return c.readFile("/tmp/koka-backup.tar.gz")
			?: throw IOException("Роутер не отдал файл бэкапа")
	}

	private suspend fun readText(c: LuciClient, path: String): String? {
		val bytes = runCatching { c.readFile(path) }.getOrNull()
		if (bytes != null) return bytes.toString(Charsets.UTF_8)

		val result = c.exec("cat", path)
		return if (result.code == 0 && result.stdout.isNotBlank()) result.stdout else null
	}

	private suspend fun wirelessSections(c: LuciClient): List<WifiSection> {
		val root = c.ubus("uci", "get", buildJsonObject { put("config", "wireless") }).jsonObject
		val values = (root["values"] as? JsonObject) ?: root

		return values.entries.mapNotNull { (id, el) ->
			val section = el as? JsonObject ?: return@mapNotNull null
			val ssid = section.str("ssid") ?: return@mapNotNull null
			val mode = section.str("mode")
			if (mode != null && mode != "ap") return@mapNotNull null

			val network = section.str("network")
			WifiSection(
				id = id,
				ssid = ssid,
				network = network,
				guest = id.contains("guest", true) ||
					network == "guest" ||
					ssid.contains("guest", true),
				disabled = section.str("disabled") == "1"
			)
		}
	}

	private data class WifiSection(
		val id: String,
		val ssid: String,
		val network: String?,
		val guest: Boolean,
		val disabled: Boolean
	)
}

@Serializable
private data class Zapret2FinderJson(
	@SerialName("total_hosts") val totalHosts: Int = 0,
	val results: List<Zapret2FinderJsonResult> = emptyList()
)

@Serializable
private data class Zapret2FinderJsonResult(
	val fixed: Int = 0,
	val total: Int = 0,
	val strategy: String = ""
)

private val ZAPRET2_FINDER_JSON = Json { ignoreUnknownKeys = true; isLenient = true }
private val ZAPRET2_DOMAIN_RE = Regex("^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$")
private val ZAPRET2_STRATEGY_RE = Regex("^[A-Za-z0-9_=:.,/@+\\- ]+$")
private val ZAPRET2_BLOB_RE = Regex("blob=([A-Za-z0-9_][A-Za-z0-9_.-]*)")

private data class RawProc(
	val pid: Int,
	val ppid: Int,
	val name: String,
	val state: String,
	val ticks: Long,
	val rssKb: Long,
	val threads: Int,
	val user: String,
	val command: String
)

private val INIT_COMMAND_RE = Regex("""^/etc/init\.d/([\w.-]+)\s+(start|stop|restart|reload)$""")

private val ZAPRET_TEST_MODES = listOf("v", "v_flowseal", "current", "flowseal", "youtube")

private val STRATEGY_TEST_LINE_RE = Regex("""^(.*?)\s*→\s*(\d+)/(\d+)\s*$""")

private fun parseStrategyTest(
	mode: String,
	detail: String?,
	lines: String?
): StrategyTestResult {
	var testedAt: String? = null
	var domains: List<String> = emptyList()
	val rows = mutableListOf<StrategyTestRow>()
	var control: StrategyTestRow? = null

	detail?.lineSequence()?.forEach { raw ->
		val line = raw.trim()
		if (line.isEmpty()) return@forEach
		val parts = line.split('|')
		when (parts.getOrNull(0)) {
			"T" -> testedAt = parts.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
			"D" -> domains = parts.getOrNull(1)
				?.split(' ')
				?.filter { it.isNotBlank() }
				.orEmpty()
			"S" -> {
				val name = parts.getOrNull(1) ?: return@forEach
				val ok = parts.getOrNull(2)?.toIntOrNull() ?: 0
				val total = parts.getOrNull(3)?.toIntOrNull() ?: 0
				if (total <= 0) return@forEach
				val row = StrategyTestRow(name, ok, total)
				if (name.startsWith("Контрольный тест", ignoreCase = true)) control = row
				else rows.add(row)
			}
		}
	}

	if (rows.isEmpty() && !lines.isNullOrBlank()) {
		lines.lineSequence().forEach { raw ->
			val match = STRATEGY_TEST_LINE_RE.find(raw.trim()) ?: return@forEach
			val name = match.groupValues[1].trim()
			val ok = match.groupValues[2].toIntOrNull() ?: 0
			val total = match.groupValues[3].toIntOrNull() ?: 0
			if (total <= 0) return@forEach
			val row = StrategyTestRow(name, ok, total)
			if (name.startsWith("Контрольный тест", ignoreCase = true)) control = row
			else rows.add(row)
		}
	}

	return StrategyTestResult(
		mode = mode,
		testedAt = testedAt,
		domains = domains,
		rows = rows.sortedWith(
			compareByDescending<StrategyTestRow> { it.ratio }.thenByDescending { it.ok }
		),
		control = control
	)
}

private fun testProgress(lines: String?): String? {
	if (lines.isNullOrBlank()) return null
	val last = lines.lineSequence()
		.map { it.trim() }
		.lastOrNull { it.isNotBlank() && !it.startsWith("Подождите", ignoreCase = true) }
		?: return null
	val match = Regex("""==>\s*\[(\d+)/(\d+)\]\s*(.*)""").find(last)
	if (match != null) {
		return "Стратегия ${match.groupValues[1]} из ${match.groupValues[2]}: ${match.groupValues[3]}"
	}
	return last.removePrefix("==>").trim().takeIf { it.isNotBlank() }
}

internal fun parseWifiStation(obj: JsonObject, lease: DhcpLease?): WifiStation {
	val mac = obj.str("mac").orEmpty().uppercase()
	val signal = obj["signal"]?.jsonPrimitive?.intOrNull
	val connectedSeconds = obj["connected_time"]?.jsonPrimitive?.longOrNull
	val rxRate = (obj["rx"] as? JsonObject)?.get("rate")?.jsonPrimitive?.intOrNull
	val txRate = (obj["tx"] as? JsonObject)?.get("rate")?.jsonPrimitive?.intOrNull
	val rxMbps = rxRate?.takeIf { it > 0 }?.let { it / 1000 }
	val txMbps = txRate?.takeIf { it > 0 }?.let { it / 1000 }
	return WifiStation(
		mac = mac,
		hostname = lease?.hostname,
		ip = lease?.ip,
		signal = signal,
		connectedSeconds = connectedSeconds,
		rxMbps = rxMbps,
		txMbps = txMbps
	)
}

internal fun parseScanNetwork(obj: JsonObject): WifiScanNetwork {
	val ssid = obj.str("ssid").orEmpty().ifBlank { "(скрытая)" }
	val bssid = obj.str("bssid").orEmpty().uppercase()
	val channel = obj["channel"]?.jsonPrimitive?.intOrNull
	val signal = obj["signal"]?.jsonPrimitive?.intOrNull
	val freq = obj["freq"]?.jsonPrimitive?.intOrNull
	val band = when {
		freq != null -> when {
			freq < 3000 -> "2.4 ГГц"
			freq < 5925 -> "5 ГГц"
			else -> "6 ГГц"
		}
		channel != null -> when {
			channel <= 14 -> "2.4 ГГц"
			channel <= 196 -> "5 ГГц"
			else -> ""
		}
		else -> ""
	}
	val encObj = obj["encryption"] as? JsonObject
	val enabled = encObj?.bool("enabled") == true
	val encryption = if (!enabled) {
		"открыта"
	} else {
		val wpa = encObj["wpa"] as? JsonArray
		val labels = wpa?.mapNotNull { el ->
			when (el.jsonPrimitive.intOrNull) {
				3 -> "WPA3"
				2 -> "WPA2"
				1 -> "WPA"
				else -> null
			}
		}.orEmpty()
		if (labels.isEmpty()) "защищена" else labels.joinToString("/")
	}
	return WifiScanNetwork(
		ssid = ssid,
		bssid = bssid,
		channel = channel,
		band = band,
		signal = signal,
		encryption = encryption
	)
}

private fun JsonObject.str(key: String): String? =
	this[key]?.jsonPrimitive?.contentOrNull

private fun JsonObject.long(key: String): Long? =
	this[key]?.jsonPrimitive?.longOrNull

private fun JsonObject.bool(key: String): Boolean? =
	this[key]?.jsonPrimitive?.booleanOrNull

private fun JsonObject.stringList(key: String): List<String> {
	val element = this[key] ?: return emptyList()
	return when (element) {
		is JsonArray -> element.mapNotNull { it.jsonPrimitive.contentOrNull }
		else -> element.jsonPrimitive.contentOrNull
			?.takeIf { it.isNotBlank() }
			?.let { listOf(it) }
			.orEmpty()
	}
}

private fun JsonObject.firstIpv4(): String? =
	this["ipv4-address"]?.jsonArray?.firstOrNull()
		?.let { (it as? JsonObject)?.str("address") }

@Suppress("unused")
private fun JsonElement.isNull(): Boolean = this is JsonNull

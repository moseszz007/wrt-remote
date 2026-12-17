package io.github.moseszz007.kokaremote.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.moseszz007.kokaremote.KokaApp
import io.github.moseszz007.kokaremote.monitor.MonitorService
import io.github.moseszz007.kokaremote.util.WakeOnLan
import io.github.moseszz007.kokaremote.data.Dashboard
import io.github.moseszz007.kokaremote.data.ClientInfo
import io.github.moseszz007.kokaremote.data.DhcpLease
import io.github.moseszz007.kokaremote.data.DnsProxyConfig
import io.github.moseszz007.kokaremote.data.FirewallRedirect
import io.github.moseszz007.kokaremote.data.FirewallRedirectConfig
import io.github.moseszz007.kokaremote.data.FirewallRule
import io.github.moseszz007.kokaremote.data.FirewallRuleConfig
import io.github.moseszz007.kokaremote.data.FirewallZone
import io.github.moseszz007.kokaremote.data.FirewallZoneConfig
import io.github.moseszz007.kokaremote.data.NetworkRoute
import io.github.moseszz007.kokaremote.data.NetworkRouteConfig
import io.github.moseszz007.kokaremote.data.VpnInterface
import io.github.moseszz007.kokaremote.data.VpnPeer
import io.github.moseszz007.kokaremote.data.VpnPeerConfig
import io.github.moseszz007.kokaremote.data.ZeroTierNetwork
import io.github.moseszz007.kokaremote.data.ZeroTierNetworkConfig
import io.github.moseszz007.kokaremote.data.IfaceConfig
import io.github.moseszz007.kokaremote.data.IfaceInfo
import io.github.moseszz007.kokaremote.data.LogEntry
import io.github.moseszz007.kokaremote.data.MonitorSnapshot
import io.github.moseszz007.kokaremote.data.RadioInfo
import io.github.moseszz007.kokaremote.data.RouterProfile
import io.github.moseszz007.kokaremote.data.ServiceInfo
import io.github.moseszz007.kokaremote.data.SessionExpiredException
import io.github.moseszz007.kokaremote.data.StrategyTestResult
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.data.WifiNetworkConfig
import io.github.moseszz007.kokaremote.data.WifiRadioConfig
import io.github.moseszz007.kokaremote.data.WifiRadioInfo
import io.github.moseszz007.kokaremote.data.WifiScanNetwork
import io.github.moseszz007.kokaremote.data.WifiStation
import io.github.moseszz007.kokaremote.data.ZapretCheck
import io.github.moseszz007.kokaremote.data.ZapretDohState
import io.github.moseszz007.kokaremote.data.ZapretListContent
import io.github.moseszz007.kokaremote.data.ZapretListInfo
import io.github.moseszz007.kokaremote.data.ZapretJobRef
import io.github.moseszz007.kokaremote.data.ZapretMaintenanceState
import io.github.moseszz007.kokaremote.data.ZapretModule
import io.github.moseszz007.kokaremote.data.ZAPRET_NFQWS_ID
import io.github.moseszz007.kokaremote.data.ZapretProfilesState
import io.github.moseszz007.kokaremote.data.ZapretStatus
import io.github.moseszz007.kokaremote.data.SteerDevices
import io.github.moseszz007.kokaremote.data.SteerDiagnostics
import io.github.moseszz007.kokaremote.data.Zapret2FinderRequest
import io.github.moseszz007.kokaremote.data.Zapret2FinderResult
import io.github.moseszz007.kokaremote.data.Zapret2FinderState
import io.github.moseszz007.kokaremote.data.Zapret2TestState
import io.github.moseszz007.kokaremote.data.ZapretSteerState
import io.github.moseszz007.kokaremote.data.ZapretTelegramState
import io.github.moseszz007.kokaremote.data.ZapretTestStatus
import io.github.moseszz007.kokaremote.data.userMessage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainViewModel(app: Application) : AndroidViewModel(app) {

	private val container = (app as KokaApp).container
	private val repo = container.repository
	private val settings = container.settings

	private val _routers = MutableStateFlow(repo.routers())
	val routers: StateFlow<List<RouterProfile>> = _routers.asStateFlow()

	private val _activeId = MutableStateFlow<String?>(repo.activeId())
	val activeId: StateFlow<String?> = _activeId.asStateFlow()

	val activeRouter: StateFlow<RouterProfile?> =
		combine(_routers, _activeId) { list, id -> list.firstOrNull { it.id == id } }
			.stateIn(viewModelScope, SharingStarted.Eagerly, _routers.value.firstOrNull { it.id == _activeId.value })

	val dashboard = MutableStateFlow<UiState<Dashboard>>(UiState.Idle)
	val interfaces = MutableStateFlow<UiState<List<IfaceInfo>>>(UiState.Idle)
	val radios = MutableStateFlow<UiState<List<RadioInfo>>>(UiState.Idle)
	val services = MutableStateFlow<UiState<List<ServiceInfo>>>(UiState.Idle)
	val clients = MutableStateFlow<UiState<List<ClientInfo>>>(UiState.Idle)
	val dhcp = MutableStateFlow<UiState<List<DhcpLease>>>(UiState.Idle)
	val firewall = MutableStateFlow<UiState<List<FirewallRedirect>>>(UiState.Idle)
	val firewallBusy = MutableStateFlow(false)
	val zones = MutableStateFlow<UiState<List<FirewallZone>>>(UiState.Idle)
	val zonesBusy = MutableStateFlow(false)
	val rules = MutableStateFlow<UiState<List<FirewallRule>>>(UiState.Idle)
	val rulesBusy = MutableStateFlow(false)
	val routes = MutableStateFlow<UiState<List<NetworkRoute>>>(UiState.Idle)
	val routesBusy = MutableStateFlow(false)
	val vpnIfaces = MutableStateFlow<UiState<List<VpnInterface>>>(UiState.Idle)
	val vpnPeers = MutableStateFlow<UiState<List<VpnPeer>>>(UiState.Idle)
	val vpnBusy = MutableStateFlow(false)
	val ztNetworks = MutableStateFlow<UiState<List<ZeroTierNetwork>>>(UiState.Idle)
	val ztBusy = MutableStateFlow(false)
	val logs = MutableStateFlow<UiState<List<LogEntry>>>(UiState.Idle)
	val zapret = MutableStateFlow<ZapretStatus?>(null)
	val zapretBusy = MutableStateFlow(false)
	val zapretCheck = MutableStateFlow<ZapretCheck?>(null)
	val zapretTestStatus = MutableStateFlow<ZapretTestStatus?>(null)
	val zapretTestResult = MutableStateFlow<StrategyTestResult?>(null)
	val zapretTestProgress = MutableStateFlow<String?>(null)
	val zapretTestBusy = MutableStateFlow(false)
	val zapretProfiles = MutableStateFlow<ZapretProfilesState?>(null)
	val zapretProfilesBusy = MutableStateFlow(false)
	val zapretLists = MutableStateFlow<UiState<List<ZapretListInfo>>>(UiState.Idle)
	val zapretListContent = MutableStateFlow<ZapretListContent?>(null)
	val zapretListBusy = MutableStateFlow(false)
	val zapretDoh = MutableStateFlow<ZapretDohState?>(null)
	val zapretTelegram = MutableStateFlow<ZapretTelegramState?>(null)
	val zapretServicesBusy = MutableStateFlow(false)
	val zapretModules = MutableStateFlow<UiState<List<ZapretModule>>>(UiState.Idle)
	val zapretModulesBusy = MutableStateFlow(false)
	val zapretMaintenance = MutableStateFlow<ZapretMaintenanceState?>(null)
	val zapretMaintenanceBusy = MutableStateFlow(false)
	val zapretMonitor = MutableStateFlow<MonitorSnapshot?>(null)
	val zapretMonitorBusy = MutableStateFlow(false)
	val zapretSteer = MutableStateFlow<ZapretSteerState?>(null)
	val zapretSteerBusy = MutableStateFlow(false)
	val steerDiag = MutableStateFlow<UiState<SteerDiagnostics>>(UiState.Idle)
	val steerDevices = MutableStateFlow<UiState<SteerDevices>>(UiState.Idle)
	val steerExtraBusy = MutableStateFlow(false)
	val z2Finder = MutableStateFlow<Zapret2FinderState?>(null)
	val z2FinderBusy = MutableStateFlow(false)
	val z2Test = MutableStateFlow<Zapret2TestState?>(null)
	val z2TestBusy = MutableStateFlow(false)
	val dnsProxy = MutableStateFlow<DnsProxyConfig?>(null)
	val dnsProxyBusy = MutableStateFlow(false)
	val interfaceConfig = MutableStateFlow<IfaceConfig?>(null)
	val interfaceConfigBusy = MutableStateFlow(false)
	val wifi = MutableStateFlow<UiState<List<WifiRadioInfo>>>(UiState.Idle)
	val wifiBusy = MutableStateFlow(false)
	val wifiStations = MutableStateFlow<UiState<List<WifiStation>>>(UiState.Idle)
	val wifiScan = MutableStateFlow<UiState<List<WifiScanNetwork>>>(UiState.Idle)
	val wifiExtraBusy = MutableStateFlow(false)
	private var zapretTestJob: Job? = null

	val biometricEnabled = MutableStateFlow(settings.biometricEnabled)
	val themeMode = MutableStateFlow(settings.themeMode)
	val monitorEnabled = MutableStateFlow(settings.monitorEnabled)
	val refreshSeconds = MutableStateFlow(settings.refreshSeconds)

	val messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
	val sessionExpired = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

	init {
		refreshDashboard()
	}

	fun activeProfile(): RouterProfile? =
		_routers.value.firstOrNull { it.id == _activeId.value }

	fun needsLogin(): Boolean {
		val profile = activeProfile() ?: return false
		return repo.session(profile.id) == null
	}

	fun webCookie(): String? =
		activeProfile()?.let { repo.session(it.id)?.cookie }

	fun selectRouter(profile: RouterProfile) {
		repo.setActiveId(profile.id)
		_activeId.value = profile.id
		dashboard.value = UiState.Idle
		interfaces.value = UiState.Idle
		radios.value = UiState.Idle
		services.value = UiState.Idle
		clients.value = UiState.Idle
		dhcp.value = UiState.Idle
		firewall.value = UiState.Idle
		zones.value = UiState.Idle
		rules.value = UiState.Idle
		routes.value = UiState.Idle
		vpnIfaces.value = UiState.Idle
		vpnPeers.value = UiState.Idle
		vpnBusy.value = false
		ztNetworks.value = UiState.Idle
		ztBusy.value = false
		logs.value = UiState.Idle
		zapret.value = null
		zapretCheck.value = null
		zapretTestStatus.value = null
		zapretTestResult.value = null
		zapretTestProgress.value = null
		zapretTestJob?.cancel()
		zapretProfiles.value = null
		zapretLists.value = UiState.Idle
		zapretListContent.value = null
		zapretDoh.value = null
		zapretTelegram.value = null
		zapretModules.value = UiState.Idle
		zapretMaintenance.value = null
		zapretMonitor.value = null
		zapretSteer.value = null
		steerDiag.value = UiState.Idle
		steerDevices.value = UiState.Idle
		z2Finder.value = null
		z2FinderBusy.value = false
		z2Test.value = null
		z2TestBusy.value = false
		dnsProxy.value = null
		interfaceConfig.value = null
		wifi.value = UiState.Idle
		wifiStations.value = UiState.Idle
		wifiScan.value = UiState.Idle
		refreshDashboard()
	}

	fun addRouter(profile: RouterProfile, password: String) {
		val list = _routers.value.toMutableList()
		list.removeAll { it.id == profile.id }
		list.add(profile)
		repo.saveRouters(list)
		_routers.value = list
		repo.setActiveId(profile.id)
		_activeId.value = profile.id
		dashboard.value = UiState.Idle

		if (password.isNotBlank()) {
			viewModelScope.launch {
				try {
					repo.login(profile, password)
					messages.emit("Подключено к ${profile.name}")
				} catch (e: Exception) {
					messages.emit(e.userMessage())
				}
				refreshDashboard()
			}
		} else {
			refreshDashboard()
		}
	}

	fun updateRouter(profile: RouterProfile) {
		val list = _routers.value.map { if (it.id == profile.id) profile else it }
		repo.saveRouters(list)
		_routers.value = list
	}

	fun deleteRouter(profile: RouterProfile) {
		repo.forget(profile)
		val list = _routers.value.filterNot { it.id == profile.id }
		repo.saveRouters(list)
		_routers.value = list
		if (_activeId.value == profile.id) {
			repo.setActiveId(null)
			_activeId.value = null
			dashboard.value = UiState.Idle
			interfaces.value = UiState.Idle
			radios.value = UiState.Idle
			services.value = UiState.Idle
			clients.value = UiState.Idle
			dhcp.value = UiState.Idle
			firewall.value = UiState.Idle
			zones.value = UiState.Idle
			rules.value = UiState.Idle
			routes.value = UiState.Idle
			vpnIfaces.value = UiState.Idle
			vpnPeers.value = UiState.Idle
			vpnBusy.value = false
			ztNetworks.value = UiState.Idle
			ztBusy.value = false
			logs.value = UiState.Idle
			zapret.value = null
		zapretCheck.value = null
		zapretTestStatus.value = null
		zapretTestResult.value = null
		zapretTestProgress.value = null
		zapretTestJob?.cancel()
		zapretProfiles.value = null
		zapretLists.value = UiState.Idle
		zapretListContent.value = null
		zapretDoh.value = null
		zapretTelegram.value = null
		zapretModules.value = UiState.Idle
		zapretMaintenance.value = null
		zapretMonitor.value = null
		zapretSteer.value = null
		steerDiag.value = UiState.Idle
		steerDevices.value = UiState.Idle
		z2Finder.value = null
		z2FinderBusy.value = false
		z2Test.value = null
		z2TestBusy.value = false
		dnsProxy.value = null
		interfaceConfig.value = null
		wifi.value = UiState.Idle
		wifiStations.value = UiState.Idle
		wifiScan.value = UiState.Idle
		}
	}

	fun login(password: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				repo.login(profile, password)
				messages.emit("Вход выполнен")
				refreshDashboard()
			} catch (e: Exception) {
				messages.emit(e.userMessage())
			}
		}
	}

	fun logout() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			repo.logout(profile)
			repo.setActiveId(null)
			_activeId.value = null
			dashboard.value = UiState.Idle
			interfaces.value = UiState.Idle
			radios.value = UiState.Idle
			services.value = UiState.Idle
			clients.value = UiState.Idle
			dhcp.value = UiState.Idle
			firewall.value = UiState.Idle
			zones.value = UiState.Idle
			rules.value = UiState.Idle
			routes.value = UiState.Idle
			vpnIfaces.value = UiState.Idle
			vpnPeers.value = UiState.Idle
			vpnBusy.value = false
			ztNetworks.value = UiState.Idle
			ztBusy.value = false
			logs.value = UiState.Idle
			zapret.value = null
		zapretCheck.value = null
		zapretTestStatus.value = null
		zapretTestResult.value = null
		zapretTestProgress.value = null
		zapretTestJob?.cancel()
		zapretProfiles.value = null
		zapretLists.value = UiState.Idle
		zapretListContent.value = null
		zapretDoh.value = null
		zapretTelegram.value = null
		zapretModules.value = UiState.Idle
		zapretMaintenance.value = null
		zapretMonitor.value = null
		zapretSteer.value = null
		steerDiag.value = UiState.Idle
		steerDevices.value = UiState.Idle
		z2Finder.value = null
		z2FinderBusy.value = false
		z2Test.value = null
		z2TestBusy.value = false
		dnsProxy.value = null
		interfaceConfig.value = null
		wifi.value = UiState.Idle
		wifiStations.value = UiState.Idle
		wifiScan.value = UiState.Idle
		}
	}

	fun refreshDashboard(silent: Boolean = false) {
		load(dashboard, silent) { repo.dashboard(it) }
	}

	fun refreshInterfaces() {
		load(interfaces) { repo.interfaces(it) }
	}

	fun refreshRadios() {
		load(radios) { repo.radios(it) }
	}

	fun refreshServices() {
		load(services) { repo.services(it) }
	}

	fun refreshClients() {
		load(clients) { repo.clients(it) }
	}

	fun wakeClient(mac: String) {
		viewModelScope.launch {
			val ok = WakeOnLan.send(mac)
			messages.emit(if (ok) "Magic packet отправлен" else "Не удалось отправить WoL")
		}
	}

	fun refreshDhcp() {
		load(dhcp) { repo.dhcpLeases(it) }
	}

	fun refreshFirewall() {
		load(firewall) { repo.firewallRedirects(it) }
	}

	fun refreshZones() {
		load(zones) { repo.firewallZones(it) }
	}

	fun refreshRules() {
		load(rules) { repo.firewallRules(it) }
	}

	fun refreshRoutes() {
		load(routes) { repo.networkRoutes(it) }
	}

	fun refreshVpnInterfaces() {
		load(vpnIfaces) { repo.vpnInterfaces(it) }
	}

	fun loadVpnPeers(iface: String, proto: String) {
		val profile = activeProfile() ?: run {
			vpnPeers.value = UiState.Error("Сначала выберите роутер")
			return
		}
		viewModelScope.launch {
			vpnPeers.value = UiState.Loading
			try {
				vpnPeers.value = UiState.Data(repo.vpnPeers(profile, iface, proto))
			} catch (e: SessionExpiredException) {
				vpnPeers.value = UiState.Error("Сессия истекла — войдите заново")
				sessionExpired.emit(Unit)
			} catch (e: Exception) {
				vpnPeers.value = UiState.Error(e.userMessage())
			}
		}
	}

	fun refreshZeroTier() {
		load(ztNetworks) { repo.zerotierNetworks(it) }
	}

	fun refreshLogs(silent: Boolean = false) {
		load(logs, silent) { repo.logs(it) }
	}

	fun refreshZapret() {
		val profile = activeProfile() ?: return
		viewModelScope.launch { reloadZapret(profile) }
	}

	private suspend fun reloadZapret(profile: RouterProfile) {
		zapret.value = runCatching { repo.zapret(profile) }.getOrNull()
	}

	fun zapretAction(action: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretBusy.value = true
			try {
				repo.zapretAction(profile, action)
				delay(1800)
				reloadZapret(profile)
				messages.emit(
					when (action) {
						"start" -> "Zapret запущен"
						"stop" -> "Zapret остановлен"
						"restart" -> "Zapret перезапущен"
						"boot_on" -> "Автозапуск Zapret включён"
						"boot_off" -> "Автозапуск Zapret выключен"
						else -> "Zapret: готово"
					}
				)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretBusy.value = false
			}
		}
	}

	fun setZapretStrategy(version: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretBusy.value = true
			try {
				repo.zapretSetStrategy(profile, version)
				delay(1800)
				reloadZapret(profile)
				messages.emit("Стратегия $version применена")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretBusy.value = false
			}
		}
	}

	fun setZapretSystem(method: String, enabled: Boolean, label: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretBusy.value = true
			try {
				repo.zapretToggle(profile, method, enabled)
				delay(1200)
				reloadZapret(profile)
				messages.emit("$label: ${if (enabled) "включено" else "выключено"}")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretBusy.value = false
			}
		}
	}

	fun checkZapretConnectivity() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretBusy.value = true
			try {
				zapretCheck.value = repo.zapretCheck(profile)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretBusy.value = false
			}
		}
	}

	fun refreshZapretTest(loadResults: Boolean = true) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			val status = runCatching { repo.zapretTestStatus(profile) }.getOrNull()
			zapretTestStatus.value = status
			if (status?.running == true) {
				val mode = status.mode ?: "v"
				if (zapretTestJob?.isActive != true) {
					zapretTestJob = viewModelScope.launch { monitorZapretTest(profile, mode) }
				}
				return@launch
			}
			if (loadResults && status != null) {
				val mode = pickTestMode(status)
				if (mode != null && zapretTestResult.value?.mode != mode) {
					zapretTestResult.value = runCatching {
						repo.zapretTestResults(profile, mode)
					}.getOrNull()
				}
			}
		}
	}

	fun loadZapretTestResults(mode: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretTestBusy.value = true
			try {
				zapretTestResult.value = repo.zapretTestResults(profile, mode)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretTestBusy.value = false
			}
		}
	}

	fun startZapretTest(mode: String) {
		val profile = activeProfile() ?: return
		if (zapretTestJob?.isActive == true) return
		zapretTestJob = viewModelScope.launch {
			zapretTestBusy.value = true
			zapretTestProgress.value = "Запускаю тест…"
			try {
				repo.zapretTestStart(profile, mode)
				zapretTestStatus.value = ZapretTestStatus(
					running = true,
					mode = mode,
					availableModes = zapretTestStatus.value?.availableModes.orEmpty()
				)
				monitorZapretTest(profile, mode)
				reloadZapret(profile)
				messages.emit("Тест стратегий завершён")
			} catch (e: CancellationException) {
				// Экран закрыли/сменили роутер — тест на роутере продолжается.
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretTestBusy.value = false
				zapretTestProgress.value = null
			}
		}
	}

	fun stopZapretTest() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretTestBusy.value = true
			try {
				repo.zapretTestStop(profile)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretTestBusy.value = false
			}
		}
	}

	private suspend fun monitorZapretTest(profile: RouterProfile, mode: String) {
		var idle = 0
		for (step in 0 until 480) {
			delay(2500)
			val status = runCatching { repo.zapretTestStatus(profile) }.getOrNull()
			val job = runCatching { repo.zapretTestJob(profile) }.getOrNull()
			if (job?.progress != null) zapretTestProgress.value = job.progress
			if (status != null) {
				zapretTestStatus.value = status
				if (status.running) idle = 0 else idle++
			} else {
				idle++
			}
			if (job?.done == true || idle >= 8) break
		}
		zapretTestProgress.value = null
		zapretTestStatus.value = runCatching { repo.zapretTestStatus(profile) }.getOrNull()
		zapretTestResult.value = runCatching { repo.zapretTestResults(profile, mode) }.getOrNull()
	}

	private fun pickTestMode(status: ZapretTestStatus): String? {
		val preferred = listOf("v", "v_flowseal", "current", "flowseal", "youtube")
		val shown = zapretTestResult.value?.mode
		if (shown != null && shown in status.availableModes) return shown
		return preferred.firstOrNull { it in status.availableModes }
	}

	fun refreshZapretProfiles() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			val data = runCatching { repo.zapretProfiles(profile) }.getOrNull()
			if (data != null) zapretProfiles.value = data
		}
	}

	fun setFlowsealStrategy(name: String) {
		zapretProfileAction("Flowseal: $name применена") { profile ->
			repo.zapretSetFlowseal(profile, name)
		}
	}

	fun setYoutubeStrategy(name: String) {
		zapretProfileAction("YouTube: $name применена") { profile ->
			repo.zapretSetYoutube(profile, name)
		}
	}

	fun setYoutubeQuic(enabled: Boolean) {
		zapretProfileAction(if (enabled) "QUIC для YouTube включён" else "QUIC для YouTube выключен") { profile ->
			repo.zapretSetYoutubeQuic(profile, enabled)
		}
	}

	fun setDiscordProfile(num: String) {
		zapretProfileAction("Discord: Dv$num применена") { profile ->
			repo.zapretSetDiscord(profile, num)
		}
	}

	fun setGameProfile(choice: String) {
		val label = if (choice == "off") "Игровая стратегия выключена" else "Игры: Gv$choice применена"
		zapretProfileAction(label) { profile ->
			repo.zapretSetGame(profile, choice)
		}
	}

	fun toggleGameXtreme() {
		zapretProfileAction("Игровой режим Xtreme переключён") { profile ->
			repo.zapretToggleGameXtreme(profile)
		}
	}

	fun setExclusions(ips: List<String>) {
		zapretProfileAction("Исключено устройств: ${ips.size}") { profile ->
			repo.zapretSetExclusions(profile, ips)
		}
	}

	private fun zapretProfileAction(message: String, block: suspend (RouterProfile) -> Unit) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretProfilesBusy.value = true
			try {
				block(profile)
				delay(1500)
				reloadZapret(profile)
				zapretProfiles.value = runCatching { repo.zapretProfiles(profile) }.getOrNull()
				messages.emit(message)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretProfilesBusy.value = false
			}
		}
	}

	fun refreshZapretLists() {
		load(zapretLists) { repo.zapretLists(it) }
	}

	fun selectZapretList(id: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretListBusy.value = true
			try {
				zapretListContent.value = repo.zapretListGet(profile, id)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretListBusy.value = false
			}
		}
	}

	fun saveZapretList(id: String, content: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretListBusy.value = true
			try {
				repo.zapretListSet(profile, id, content)
				zapretListContent.value = ZapretListContent(id, content, big = false)
				refreshZapretLists()
				messages.emit("Список сохранён, Zapret перезапущен")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretListBusy.value = false
			}
		}
	}

	fun restoreZapretList(id: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretListBusy.value = true
			try {
				zapretListContent.value = repo.zapretListRestore(profile, id)
				refreshZapretLists()
				messages.emit("Список восстановлен, Zapret перезапущен")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretListBusy.value = false
			}
		}
	}

	fun loadZapretNfqws() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretListBusy.value = true
			try {
				zapretListContent.value = ZapretListContent(
					id = ZAPRET_NFQWS_ID,
					content = repo.zapretNfqwsGet(profile),
					big = false
				)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretListBusy.value = false
			}
		}
	}

	fun saveZapretNfqws(content: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretListBusy.value = true
			try {
				repo.zapretNfqwsSet(profile, content)
				zapretListContent.value = ZapretListContent(ZAPRET_NFQWS_ID, content, big = false)
				messages.emit("Стратегия сохранена, Zapret перезапущен")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretListBusy.value = false
			}
		}
	}

	fun refreshZapretServices() {
		val profile = activeProfile() ?: return
		viewModelScope.launch { reloadZapretServices(profile) }
	}

	private suspend fun reloadZapretServices(profile: RouterProfile) {
		zapretDoh.value = runCatching { repo.zapretDoh(profile) }.getOrNull()
		zapretTelegram.value = runCatching { repo.zapretTelegram(profile) }.getOrNull()
	}

	fun setDohPower(enabled: Boolean) {
		zapretServiceAction(if (enabled) "DoH запущен" else "DoH остановлен") { profile ->
			repo.zapretDohPower(profile, enabled)
		}
	}

	fun setDohForce(enabled: Boolean) {
		zapretServiceAction(
			if (enabled) "Перехват DNS включён" else "Перехват DNS выключен"
		) { profile ->
			repo.zapretDohForce(profile, if (enabled) "auto" else "off")
		}
	}

	fun setDohProvider(provider: String) {
		zapretServiceAction("DoH: $provider применён") { profile ->
			repo.zapretDohSet(profile, provider)
		}
	}

	fun telegramAction(variant: String, title: String, action: String) {
		val label = when (action) {
			"install" -> "$title: установка…"
			"reinstall" -> "$title: переустановка…"
			"update" -> "$title: обновление…"
			"remove" -> "$title: удаление…"
			"restart" -> "$title: перезапуск…"
			else -> "$title: $action…"
		}
		zapretServiceAction(label) { profile ->
			val ref = repo.zapretTgAction(profile, variant, action)
			repo.zapretWaitJob(profile, ref.job)
		}
	}

	fun telegramWsAction(action: String) {
		val label = when (action) {
			"install" -> "sTGWS: установка…"
			"remove" -> "sTGWS: удаление…"
			"restart" -> "sTGWS: перезапуск…"
			"reconfigure" -> "sTGWS: подбор домена…"
			"update" -> "sTGWS: обновление…"
			else -> "sTGWS: $action…"
		}
		zapretServiceAction(label) { profile ->
			val ref = repo.zapretTgwsAction(profile, action)
			repo.zapretWaitJob(profile, ref.job)
		}
	}

	private fun zapretServiceAction(message: String, block: suspend (RouterProfile) -> Unit) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretServicesBusy.value = true
			try {
				block(profile)
				delay(1200)
				reloadZapretServices(profile)
				messages.emit(message)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretServicesBusy.value = false
			}
		}
	}

	fun refreshZapretModules() {
		load(zapretModules) { repo.zapretModules(it) }
	}

	fun runZapretModuleAction(moduleId: String, title: String, action: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretModulesBusy.value = true
			try {
				val ref = repo.zapretModuleAction(profile, moduleId, action)
				repo.zapretWaitJob(profile, ref.job)
				delay(1200)
				val updated = runCatching { repo.zapretModules(profile) }.getOrNull()
				if (updated != null) zapretModules.value = UiState.Data(updated)
				messages.emit("$title: ${moduleActionLabel(action)}")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretModulesBusy.value = false
			}
		}
	}

	private fun moduleActionLabel(action: String): String = when (action) {
		"install" -> "установлен"
		"remove" -> "удалён"
		"restart" -> "перезапущен"
		"update" -> "обновлён"
		"start" -> "запущен"
		"stop" -> "остановлен"
		"on" -> "включён"
		"off" -> "выключен"
		"apply" -> "применён"
		"reinstall" -> "переустановлен"
		else -> action
	}

	fun refreshZapretMaintenance() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretMaintenanceBusy.value = true
			try {
				zapretMaintenance.value = repo.zapretMaintenance(profile)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretMaintenanceBusy.value = false
			}
		}
	}

	fun refreshVersions() {
		zapretMaintenanceAction("Версии проверены") { profile ->
			repo.zapretVersionsRefresh(profile)
			null
		}
	}

	fun runAutoUpdate() {
		zapretMaintenanceAction("Обновление запущено") { profile ->
			repo.zapretAutoUpdate(profile)
		}
	}

	fun createBackup() {
		zapretMaintenanceAction("Резервная копия создана") { profile ->
			repo.zapretBackupCreate(profile)
		}
	}

	fun restoreBackup(id: String) {
		zapretMaintenanceAction("Резервная копия восстановлена") { profile ->
			repo.zapretBackupRestore(profile, id)
		}
	}

	fun deleteBackup(id: String) {
		zapretMaintenanceAction("Резервная копия удалена") { profile ->
			repo.zapretBackupDelete(profile, id)
			null
		}
	}

	fun runCleanup() {
		zapretMaintenanceAction("Очистка выполнена") { profile ->
			repo.zapretCleanup(profile)
			null
		}
	}

	fun clearEvents() {
		zapretMaintenanceAction("Журнал событий очищен") { profile ->
			repo.zapretEventsClear(profile)
			null
		}
	}

	private fun zapretMaintenanceAction(
		message: String,
		block: suspend (RouterProfile) -> ZapretJobRef?
	) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretMaintenanceBusy.value = true
			try {
				val ref = block(profile)
				if (ref?.job != null) repo.zapretWaitJob(profile, ref.job)
				delay(1200)
				zapretMaintenance.value = repo.zapretMaintenance(profile)
				messages.emit(message)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretMaintenanceBusy.value = false
			}
		}
	}

	fun refreshZapretMonitor() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			if (zapretMonitor.value == null) zapretMonitorBusy.value = true
			try {
				zapretMonitor.value = repo.zapretMonitor(profile)
			} catch (e: Exception) {
				if (zapretMonitor.value == null) messages.emit(e.userMessage())
			} finally {
				zapretMonitorBusy.value = false
			}
		}
	}

	fun killZapretProcess(pid: Int, name: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				repo.killZapretProcess(profile, pid)
				delay(600)
				zapretMonitor.value = repo.zapretMonitor(profile)
				messages.emit("Процесс $name завершён")
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun refreshZapretSteer() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretSteer.value = runCatching { repo.zapretSteer(profile) }.getOrNull()
		}
	}

	fun steerInstall() = steerAction("install", "", "Steer установлен")
	fun steerStart() = steerAction("start", "", "Steer включён")
	fun steerStop() = steerAction("stop", "", "Steer выключен")
	fun steerRestart() = steerAction("apply", "", "Туннели и правила перезапущены")
	fun steerRemove() = steerAction("remove", "", "Steer удалён")
	fun steerWarpSetup() = steerAction("warp_setup", "", "WARP подключается…")
	fun steerWarpRestart() = steerAction("warp_restart", "", "Туннель WARP перезапущен")
	fun steerWarpEndpoint() = steerAction("warp_endpoint", "", "Подбираем точки входа WARP…")
	fun steerWarpRecreate() = steerAction("warp_recreate", "", "Создаём новые ключи WARP…")
	fun steerWarpAuto() = steerAction("warp_mode", "auto", "WARP переключён в автоматический режим")

	fun setSteerOnFail(mode: String) =
		steerAction("onfail", mode, if (mode == "drop") "Без туннеля сервисы остановятся" else "Без туннеля сервисы пойдут напрямую")

	fun setSteerDnsMode(mode: String) =
		steerAction("dnsmode", mode, if (mode == "tun") "DNS сервисов — через туннель" else "DNS сервисов — через роутер")

	fun setSteerRealIp(enabled: Boolean) =
		steerAction("realip", if (enabled) "on" else "off", if (enabled) "Точно по IP включено" else "Точно по IP выключено")

	fun setSteerTorrent(mode: String) = steerAction("torrent", mode, "Торренты: $mode")
	fun setSteerQuic(mode: String) = steerAction("quic", mode, "QUIC в туннелях: $mode")
	fun setSteerNopq(mode: String) = steerAction("nopq", mode, "ClientHello: $mode")

	private fun steerAction(action: String, mode: String, message: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zapretSteerBusy.value = true
			try {
				val ref = repo.zapretSteerAction(profile, action, mode)
				repo.zapretWaitJob(profile, ref.job)
				delay(1500)
				zapretSteer.value = repo.zapretSteer(profile)
				messages.emit(message)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zapretSteerBusy.value = false
			}
		}
	}

	fun refreshSteerDiagnostics() {
		load(steerDiag) { repo.steerDiagnostics(it) ?: throw IllegalStateException("Steer не отвечает") }
	}

	fun refreshSteerDevices() {
		load(steerDevices) { repo.steerDevices(it) ?: throw IllegalStateException("Steer не отвечает") }
	}

	fun saveSteerDevices(devices: List<String>) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			steerExtraBusy.value = true
			try {
				repo.setSteerDevices(profile, devices)
				messages.emit("Список устройств Steer сохранён")
				refreshSteerDevices()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				steerExtraBusy.value = false
			}
		}
	}

	fun refreshZapret2Finder() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				z2Finder.value = repo.zapret2FinderStatus(profile)
			} catch (_: Exception) {
				// Фоновое обновление: ошибки не показываем
			}
		}
	}

	fun startZapret2Finder(request: Zapret2FinderRequest) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			z2FinderBusy.value = true
			try {
				repo.zapret2FinderStart(profile, request)
				messages.emit("Подбор запущен")
				refreshZapret2Finder()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				z2FinderBusy.value = false
			}
		}
	}

	fun stopZapret2Finder() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			z2FinderBusy.value = true
			try {
				repo.zapret2FinderStop(profile)
				messages.emit("Подбор остановлен")
				refreshZapret2Finder()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				z2FinderBusy.value = false
			}
		}
	}

	fun applyZapret2Finder(strategy: String, exclusive: Boolean) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			z2FinderBusy.value = true
			try {
				repo.zapret2FinderApply(profile, strategy, exclusive)
				messages.emit("Стратегия применена (wrt_finder)")
				refreshZapret2Finder()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				z2FinderBusy.value = false
			}
		}
	}

	fun removeZapret2FinderStrategy() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			z2FinderBusy.value = true
			try {
				repo.zapret2FinderRemove(profile)
				messages.emit("Стратегия wrt_finder удалена")
				refreshZapret2Finder()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				z2FinderBusy.value = false
			}
		}
	}

	fun refreshZapret2Test() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				z2Test.value = repo.zapret2TestStatus(profile)
			} catch (_: Exception) {
				// Фоновое обновление: ошибки не показываем (состояние само содержит error)
			}
		}
	}

	fun startZapret2Test(mode: String, scope: String, domains: List<String>) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			z2TestBusy.value = true
			try {
				repo.zapret2TestStart(profile, mode, scope, domains)
				messages.emit("Тест стратегий запущен")
				refreshZapret2Test()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				z2TestBusy.value = false
			}
		}
	}

	fun stopZapret2Test() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			z2TestBusy.value = true
			try {
				repo.zapret2TestStop(profile)
				messages.emit("Тест остановлен")
				refreshZapret2Test()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				z2TestBusy.value = false
			}
		}
	}

	fun applyZapret2Test(name: String, exclusive: Boolean) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			z2TestBusy.value = true
			try {
				repo.zapret2TestApply(profile, name, exclusive)
				messages.emit("Стратегия «$name» применена")
				refreshZapret2Test()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				z2TestBusy.value = false
			}
		}
	}

	fun clearZapret2Test() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			z2TestBusy.value = true
			try {
				repo.zapret2TestClear(profile)
				messages.emit("Результаты очищены")
				refreshZapret2Test()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				z2TestBusy.value = false
			}
		}
	}

	fun refreshDnsProxy() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			dnsProxy.value = runCatching { repo.dnsProxy(profile) }.getOrNull()
		}
	}

	fun saveDnsProxy(config: DnsProxyConfig) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			dnsProxyBusy.value = true
			try {
				repo.saveDnsProxy(profile, config)?.let { dnsProxy.value = it }
				messages.emit("DNSProxy сохранён")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				dnsProxyBusy.value = false
			}
		}
	}

	fun applyDnsProxyProfile(section: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			dnsProxyBusy.value = true
			try {
				repo.applyDnsProxyProfile(profile, section)?.let { dnsProxy.value = it }
				messages.emit("Профиль DNSProxy применён")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				dnsProxyBusy.value = false
			}
		}
	}

	fun loadInterfaceConfig(name: String) {
		val profile = activeProfile() ?: return
		interfaceConfig.value = null
		viewModelScope.launch {
			interfaceConfigBusy.value = true
			try {
				interfaceConfig.value = repo.interfaceConfig(profile, name)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				interfaceConfigBusy.value = false
			}
		}
	}

	fun saveInterfaceConfig(config: IfaceConfig) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			interfaceConfigBusy.value = true
			try {
				repo.saveInterfaceConfig(profile, config)?.let { interfaceConfig.value = it }
				refreshInterfaces()
				messages.emit("Интерфейс ${config.name} сохранён")
			} catch (e: Exception) {
				handleError(e)
			} finally {
				interfaceConfigBusy.value = false
			}
		}
	}

	fun refreshWifi() {
		load(wifi) { repo.wifiRadios(it) }
	}

	fun refreshWifiStations() {
		load(wifiStations) { repo.wifiStations(it) }
	}

	fun scanWifi(device: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			wifiExtraBusy.value = true
			try {
				wifiScan.value = UiState.Data(repo.wifiScan(profile, device))
			} catch (e: Exception) {
				wifiScan.value = UiState.Error(e.userMessage())
				messages.emit(e.userMessage())
			} finally {
				wifiExtraBusy.value = false
			}
		}
	}

	fun saveWifiRadio(config: WifiRadioConfig) {
		wifiAction("Радио ${config.device} сохранено") { profile ->
			repo.saveWifiRadio(profile, config)
		}
	}

	fun saveWifiNetwork(config: WifiNetworkConfig) {
		wifiAction("Сеть ${config.ssid} сохранена") { profile ->
			repo.saveWifiNetwork(profile, config)
		}
	}

	fun addWifiNetwork(device: String, network: String, ssid: String, key: String, isolate: Boolean, guest: Boolean) {
		wifiAction("Сеть $ssid добавлена") { profile ->
			repo.addWifiNetwork(profile, device, network, ssid, key, isolate, guest)
		}
	}

	fun deleteWifiNetwork(section: String, ssid: String) {
		wifiAction("Сеть $ssid удалена") { profile ->
			repo.deleteWifiNetwork(profile, section)
		}
	}

	private fun wifiAction(message: String, block: suspend (RouterProfile) -> Unit) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			wifiBusy.value = true
			try {
				block(profile)
				wifi.value = UiState.Data(repo.wifiRadios(profile))
				messages.emit(message)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				wifiBusy.value = false
			}
		}
	}

	fun addDhcpReservation(mac: String, ip: String, name: String?) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				repo.addDhcpReservation(profile, mac, ip, name)
				messages.emit("Резерв $ip добавлен")
				refreshDhcp()
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun deleteDhcpReservation(section: String?, ip: String) {
		val profile = activeProfile() ?: return
		val target = section ?: return
		viewModelScope.launch {
			try {
				repo.deleteDhcpReservation(profile, target)
				messages.emit("Резерв $ip снят")
				refreshDhcp()
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun saveFirewallRedirect(config: FirewallRedirectConfig) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			firewallBusy.value = true
			try {
				repo.saveFirewallRedirect(profile, config)
				messages.emit(if (config.section == null) "Правило добавлено" else "Правило сохранено")
				refreshFirewall()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				firewallBusy.value = false
			}
		}
	}

	fun deleteFirewallRedirect(section: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			firewallBusy.value = true
			try {
				repo.deleteFirewallRedirect(profile, section)
				messages.emit("Правило удалено")
				refreshFirewall()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				firewallBusy.value = false
			}
		}
	}

	fun saveFirewallZone(config: FirewallZoneConfig) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zonesBusy.value = true
			try {
				repo.saveFirewallZone(profile, config)
				messages.emit(if (config.section == null) "Зона добавлена" else "Зона сохранена")
				refreshZones()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zonesBusy.value = false
			}
		}
	}

	fun deleteFirewallZone(section: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			zonesBusy.value = true
			try {
				repo.deleteFirewallZone(profile, section)
				messages.emit("Зона удалена")
				refreshZones()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				zonesBusy.value = false
			}
		}
	}

	fun saveFirewallRule(config: FirewallRuleConfig) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			rulesBusy.value = true
			try {
				repo.saveFirewallRule(profile, config)
				messages.emit(if (config.section == null) "Правило добавлено" else "Правило сохранено")
				refreshRules()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				rulesBusy.value = false
			}
		}
	}

	fun deleteFirewallRule(section: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			rulesBusy.value = true
			try {
				repo.deleteFirewallRule(profile, section)
				messages.emit("Правило удалено")
				refreshRules()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				rulesBusy.value = false
			}
		}
	}

	fun saveNetworkRoute(config: NetworkRouteConfig) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			routesBusy.value = true
			try {
				repo.saveNetworkRoute(profile, config)
				messages.emit(if (config.section == null) "Маршрут добавлен" else "Маршрут сохранён")
				refreshRoutes()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				routesBusy.value = false
			}
		}
	}

	fun deleteNetworkRoute(section: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			routesBusy.value = true
			try {
				repo.deleteNetworkRoute(profile, section)
				messages.emit("Маршрут удалён")
				refreshRoutes()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				routesBusy.value = false
			}
		}
	}

	fun saveVpnPeer(config: VpnPeerConfig) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			vpnBusy.value = true
			try {
				repo.saveVpnPeer(profile, config)
				messages.emit(if (config.section == null) "Пир добавлен" else "Пир сохранён")
				loadVpnPeers(config.iface, config.proto)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				vpnBusy.value = false
			}
		}
	}

	fun deleteVpnPeer(section: String, iface: String, proto: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			vpnBusy.value = true
			try {
				repo.deleteVpnPeer(profile, section)
				messages.emit("Пир удалён")
				loadVpnPeers(iface, proto)
			} catch (e: Exception) {
				handleError(e)
			} finally {
				vpnBusy.value = false
			}
		}
	}

	fun saveZeroTierNetwork(config: ZeroTierNetworkConfig) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			ztBusy.value = true
			try {
				repo.saveZeroTierNetwork(profile, config)
				messages.emit(if (config.section == null) "Сеть ZeroTier добавлена" else "Сеть ZeroTier сохранена")
				refreshZeroTier()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				ztBusy.value = false
			}
		}
	}

	fun deleteZeroTierNetwork(section: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			ztBusy.value = true
			try {
				repo.deleteZeroTierNetwork(profile, section)
				messages.emit("Сеть ZeroTier удалена")
				refreshZeroTier()
			} catch (e: Exception) {
				handleError(e)
			} finally {
				ztBusy.value = false
			}
		}
	}

	fun restartInterface(name: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				repo.restartInterface(profile, name)
				messages.emit("Интерфейс $name перезапущен")
				refreshInterfaces()
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun setInterface(name: String, up: Boolean) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				repo.interfaceAction(profile, name, if (up) "up" else "down")
				messages.emit(if (up) "Интерфейс $name включён" else "Интерфейс $name выключен")
				refreshInterfaces()
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun setWifi(sectionId: String, ssid: String, password: String?) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				repo.setWifi(profile, sectionId, ssid, password)
				messages.emit("Wi-Fi сохранён")
				refreshRadios()
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun setGuest(sectionId: String, enabled: Boolean) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				repo.setGuest(profile, sectionId, enabled)
				messages.emit(if (enabled) "Гостевая сеть включена" else "Гостевая сеть выключена")
				refreshRadios()
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun restartService(name: String) {
		serviceAction(name, "restart")
	}

	fun serviceAction(name: String, action: String) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				val result = repo.serviceAction(profile, name, action)
				val verb = when (action) {
					"start" -> "запущена"
					"stop" -> "остановлена"
					"restart" -> "перезапущена"
					else -> "обновлена"
				}
				if (result.code == 0) messages.emit("Служба $name $verb")
				else messages.emit(result.stderr.ifBlank { "Не удалось выполнить $action для $name" })
				refreshServices()
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun reboot() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				repo.reboot(profile)
				messages.emit("Команда перезагрузки отправлена")
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun updateLists() {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				val output = repo.updateLists(profile)
				messages.emit(output.lineSequence().firstOrNull().orEmpty().ifBlank { "Списки обновлены" })
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun backup(uri: Uri) {
		val profile = activeProfile() ?: return
		viewModelScope.launch {
			try {
				val bytes = repo.backup(profile)
				getApplication<Application>().contentResolver.openOutputStream(uri)?.use { out ->
					out.write(bytes)
				}
				messages.emit("Бэкап сохранён")
			} catch (e: Exception) {
				handleError(e)
			}
		}
	}

	fun setBiometric(enabled: Boolean) {
		settings.biometricEnabled = enabled
		biometricEnabled.value = enabled
	}

	fun setTheme(mode: String) {
		settings.themeMode = mode
		themeMode.value = mode
	}

	fun setMonitor(enabled: Boolean) {
		settings.monitorEnabled = enabled
		monitorEnabled.value = enabled
		val ctx = getApplication<Application>()
		if (enabled) MonitorService.start(ctx) else MonitorService.stop(ctx)
	}

	fun setRefreshSeconds(seconds: Int) {
		settings.refreshSeconds = seconds
		refreshSeconds.value = settings.refreshSeconds
	}

	/** Подтянуть настройки, изменённые вне UI (например, кнопкой «Остановить» в уведомлении). */
	fun syncSettings() {
		biometricEnabled.value = settings.biometricEnabled
		themeMode.value = settings.themeMode
		monitorEnabled.value = settings.monitorEnabled
		refreshSeconds.value = settings.refreshSeconds
	}

	private fun <T> load(
		state: MutableStateFlow<UiState<T>>,
		silent: Boolean = false,
		block: suspend (RouterProfile) -> T
	) {
		val profile = activeProfile() ?: run {
			state.value = UiState.Error("Сначала выберите роутер")
			return
		}

		viewModelScope.launch {
			if (!silent || state.value !is UiState.Data) {
				state.value = UiState.Loading
			}
			try {
				state.value = UiState.Data(block(profile))
			} catch (e: SessionExpiredException) {
				state.value = UiState.Error("Сессия истекла — войдите заново")
				sessionExpired.emit(Unit)
			} catch (e: Exception) {
				if (!silent || state.value !is UiState.Data) {
					state.value = UiState.Error(e.userMessage())
				} else {
					messages.emit(e.userMessage())
				}
			}
		}
	}

	private suspend fun handleError(e: Exception) {
		if (e is SessionExpiredException) {
			sessionExpired.emit(Unit)
		}
		messages.emit(e.userMessage())
	}
}

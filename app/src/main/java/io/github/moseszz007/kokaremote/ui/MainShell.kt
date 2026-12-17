package io.github.moseszz007.kokaremote.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AltRoute
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CallSplit
import androidx.compose.material.icons.outlined.Article
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Logout
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.NetworkCheck
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Rule
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.moseszz007.kokaremote.BuildConfig
import io.github.moseszz007.kokaremote.data.RouterProfile
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.KokaSwitch
import io.github.moseszz007.kokaremote.ui.components.SectionTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainShell(
	vm: MainViewModel,
	profile: RouterProfile,
	onSwitch: () -> Unit
) {
	var tab by remember { mutableIntStateOf(0) }
	var showWeb by remember { mutableStateOf(false) }
	var showSettings by remember { mutableStateOf(false) }
	var showDiagnostics by remember { mutableStateOf(false) }
	var showDhcp by remember { mutableStateOf(false) }
	var showFirewall by remember { mutableStateOf(false) }
	var showZones by remember { mutableStateOf(false) }
	var showRules by remember { mutableStateOf(false) }
	var showRoutes by remember { mutableStateOf(false) }
	var showVpnPeers by remember { mutableStateOf(false) }
	var showZeroTier by remember { mutableStateOf(false) }
	var showLogs by remember { mutableStateOf(false) }
	var showZapret by remember { mutableStateOf(false) }
	var showZapretProfiles by remember { mutableStateOf(false) }
	var showZapretLists by remember { mutableStateOf(false) }
	var showZapretServices by remember { mutableStateOf(false) }
	var showZapretModules by remember { mutableStateOf(false) }
	var showZapretMaintenance by remember { mutableStateOf(false) }
	var showZapretMonitor by remember { mutableStateOf(false) }
	var showZapretSteer by remember { mutableStateOf(false) }
	var showZapret2Finder by remember { mutableStateOf(false) }
	var showZapret2Test by remember { mutableStateOf(false) }
	var showDnsProxy by remember { mutableStateOf(false) }
	var askLogin by remember { mutableStateOf(vm.needsLogin()) }

	LaunchedEffect(vm) {
		vm.sessionExpired.collect { askLogin = true }
	}

	LaunchedEffect(tab, profile.id) {
		when (tab) {
			0 -> if (vm.dashboard.value is UiState.Idle) vm.refreshDashboard()
			1 -> if (vm.interfaces.value is UiState.Idle) vm.refreshInterfaces()
			2 -> if (vm.wifi.value is UiState.Idle) vm.refreshWifi()
			3 -> if (vm.services.value is UiState.Idle) vm.refreshServices()
		}
	}

	if (showWeb) {
		WebSettingsScreen(vm = vm, profile = profile, onBack = { showWeb = false })
		return
	}

	if (showSettings) {
		SettingsScreen(vm = vm, onBack = { showSettings = false })
		return
	}

	if (showDiagnostics) {
		DiagnosticsScreen(vm = vm, profile = profile, onBack = { showDiagnostics = false })
		return
	}

	if (showDhcp) {
		DhcpScreen(vm = vm, onBack = { showDhcp = false })
		return
	}

	if (showFirewall) {
		FirewallScreen(vm = vm, onBack = { showFirewall = false })
		return
	}

	if (showZones) {
		FirewallZonesScreen(vm = vm, onBack = { showZones = false })
		return
	}

	if (showRules) {
		FirewallRulesScreen(vm = vm, onBack = { showRules = false })
		return
	}

	if (showRoutes) {
		RoutesScreen(vm = vm, onBack = { showRoutes = false })
		return
	}

	if (showVpnPeers) {
		VpnPeersScreen(vm = vm, onBack = { showVpnPeers = false })
		return
	}

	if (showZeroTier) {
		ZeroTierScreen(vm = vm, onBack = { showZeroTier = false })
		return
	}

	if (showLogs) {
		LogScreen(vm = vm, onBack = { showLogs = false })
		return
	}

	if (showZapretProfiles) {
		ZapretProfilesScreen(vm = vm, onBack = { showZapretProfiles = false })
		return
	}

	if (showZapretLists) {
		ZapretListsScreen(vm = vm, onBack = { showZapretLists = false })
		return
	}

	if (showZapretServices) {
		ZapretServicesScreen(vm = vm, onBack = { showZapretServices = false })
		return
	}

	if (showZapretModules) {
		ZapretModulesScreen(vm = vm, onBack = { showZapretModules = false })
		return
	}

	if (showZapretMaintenance) {
		ZapretMaintenanceScreen(vm = vm, onBack = { showZapretMaintenance = false })
		return
	}

	if (showZapretMonitor) {
		ZapretMonitorScreen(vm = vm, onBack = { showZapretMonitor = false })
		return
	}

	if (showZapretSteer) {
		ZapretSteerScreen(vm = vm, onBack = { showZapretSteer = false })
		return
	}

	if (showZapret2Finder) {
		Zapret2FinderScreen(vm = vm, onBack = { showZapret2Finder = false })
		return
	}

	if (showZapret2Test) {
		Zapret2TestScreen(vm = vm, onBack = { showZapret2Test = false })
		return
	}

	if (showDnsProxy) {
		DnsProxyScreen(vm = vm, onBack = { showDnsProxy = false })
		return
	}

	if (showZapret) {
		ZapretScreen(
			vm = vm,
			onOpenProfiles = { showZapretProfiles = true },
			onOpenLists = { showZapretLists = true },
			onOpenServices = { showZapretServices = true },
			onOpenModules = { showZapretModules = true },
			onOpenMaintenance = { showZapretMaintenance = true },
			onOpenMonitor = { showZapretMonitor = true },
			onOpenSteer = { showZapretSteer = true },
			onBack = { showZapret = false }
		)
		return
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = {
					Row(verticalAlignment = Alignment.CenterVertically) {
						Box(
							modifier = Modifier
								.size(38.dp)
								.border(
									width = 1.5.dp,
									color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
									shape = CircleShape
								)
								.clip(CircleShape)
						) {
							RouterAvatarArt(
								avatar = avatarForProfile(profile),
								modifier = Modifier.fillMaxSize()
							)
						}

						Spacer(Modifier.width(10.dp))

						Column(modifier = Modifier.weight(1f)) {
							Text(
								profile.name,
								style = MaterialTheme.typography.titleMedium,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis
							)
							Text(
								profile.displayAddress,
								style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
								color = MaterialTheme.colorScheme.onSurfaceVariant,
								maxLines = 1,
								overflow = TextOverflow.Ellipsis
							)
						}
					}
				},
				actions = {
					IconButton(onClick = {
						when (tab) {
							0 -> vm.refreshDashboard()
							1 -> vm.refreshInterfaces()
							2 -> vm.refreshWifi()
							3 -> vm.refreshServices()
						}
					}) {
						Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
					}
					IconButton(onClick = onSwitch) {
						Icon(Icons.Outlined.SwapHoriz, contentDescription = "Сменить роутер")
					}
				}
			)
		},
		bottomBar = {
			NavigationBar {
				NavigationBarItem(
					selected = tab == 0,
					onClick = { tab = 0 },
					icon = { Icon(Icons.Outlined.Dashboard, contentDescription = null) },
					label = { Text("Дашборд") }
				)
				NavigationBarItem(
					selected = tab == 1,
					onClick = { tab = 1 },
					icon = { Icon(Icons.Outlined.Router, contentDescription = null) },
					label = { Text("Сеть") }
				)
				NavigationBarItem(
					selected = tab == 2,
					onClick = { tab = 2 },
					icon = { Icon(Icons.Outlined.Wifi, contentDescription = null) },
					label = { Text("Wi-Fi") }
				)
				NavigationBarItem(
					selected = tab == 3,
					onClick = { tab = 3 },
					icon = { Icon(Icons.Outlined.Tune, contentDescription = null) },
					label = { Text("Службы") }
				)
				NavigationBarItem(
					selected = tab == 4,
					onClick = { tab = 4 },
					icon = { Icon(Icons.Outlined.MoreHoriz, contentDescription = null) },
					label = { Text("Ещё") }
				)
			}
		}
	) { padding ->
		Box(
			modifier = Modifier
				.padding(padding)
				.fillMaxSize()
		) {
			when (tab) {
				0 -> DashboardScreen(
					vm = vm,
					onOpenWeb = { showWeb = true },
					onOpenServices = { tab = 3 },
					onOpenDhcp = { showDhcp = true },
					onLogin = { askLogin = true }
				)
				1 -> InterfacesScreen(vm = vm)
				2 -> WifiScreen(vm = vm)
				3 -> ServicesScreen(vm = vm, onOpenZapret = { showZapret = true })
				else -> MoreScreen(
					onWeb = { showWeb = true },
					onDiagnostics = { showDiagnostics = true },
					onDhcp = { showDhcp = true },
					onFirewall = { showFirewall = true },
					onZones = { showZones = true },
					onRules = { showRules = true },
					onRoutes = { showRoutes = true },
					onVpnPeers = { showVpnPeers = true },
					onZeroTier = { showZeroTier = true },
					onLogs = { showLogs = true },
					onZapret = { showZapret = true },
					onZapret2Finder = { showZapret2Finder = true },
					onZapret2Test = { showZapret2Test = true },
					onDnsProxy = { showDnsProxy = true },
					onSettings = { showSettings = true },
					onSwitch = onSwitch,
					onLogout = { vm.logout() }
				)
			}
		}
	}

	if (askLogin) {
		LoginDialog(
			onLogin = {
				vm.login(it)
				askLogin = false
			},
			onDismiss = { askLogin = false }
		)
	}
}

@Composable
private fun LoginDialog(onLogin: (String) -> Unit, onDismiss: () -> Unit) {
	var password by remember { mutableStateOf("") }

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Нужен вход") },
		text = {
			Column {
				Text("Сессия не найдена или истекла. Введите пароль пользователя роутера.")
				Spacer(Modifier.height(10.dp))
				OutlinedTextField(
					value = password,
					onValueChange = { password = it },
					label = { Text("Пароль") },
					singleLine = true,
					visualTransformation = PasswordVisualTransformation(),
					modifier = Modifier.fillMaxWidth()
				)
			}
		},
		confirmButton = {
			Button(onClick = { onLogin(password) }) { Text("Войти") }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Отмена") }
		}
	)
}

@Composable
private fun MoreScreen(
	onWeb: () -> Unit,
	onDiagnostics: () -> Unit,
	onDhcp: () -> Unit,
	onFirewall: () -> Unit,
	onZones: () -> Unit,
	onRules: () -> Unit,
	onRoutes: () -> Unit,
	onVpnPeers: () -> Unit,
	onZeroTier: () -> Unit,
	onLogs: () -> Unit,
	onZapret: () -> Unit,
	onZapret2Finder: () -> Unit,
	onZapret2Test: () -> Unit,
	onDnsProxy: () -> Unit,
	onSettings: () -> Unit,
	onSwitch: () -> Unit,
	onLogout: () -> Unit
) {
	var about by remember { mutableStateOf(false) }

	Column(
		modifier = Modifier
			.fillMaxSize()
			.verticalScroll(rememberScrollState())
			.padding(16.dp),
		verticalArrangement = Arrangement.spacedBy(10.dp)
	) {
		SectionTitle("Ещё")
		MoreRow("Все настройки LuCI", "Полный интерфейс LuCI в теме Koka", Icons.Outlined.Language, onWeb)
		MoreRow("Zapret Manager", "Запуск, стратегии и системные поправки", Icons.Outlined.Bolt, onZapret)
		MoreRow("Подбор стратегий Zapret2", "Автопоиск обхода через zapret2-finder", Icons.Outlined.Explore, onZapret2Finder)
		MoreRow("Тест стратегий Zapret2", "Перебор стратегий: все сайты, YouTube, свои", Icons.Outlined.Rule, onZapret2Test)
		MoreRow("DNSProxy", "DNS over HTTPS, upstream и кэш", Icons.Outlined.Dns, onDnsProxy)
		MoreRow("Диагностика", "Wi-Fi, задержка, WAN и параметры системы", Icons.Outlined.NetworkCheck, onDiagnostics)
		MoreRow("DHCP и резервы", "Аренды и закрепление IP за MAC", Icons.Outlined.Devices, onDhcp)
		MoreRow("Проброс портов", "Правила DNAT: внешний порт → устройство", Icons.Outlined.AltRoute, onFirewall)
		MoreRow("Зоны firewall", "Зоны, input/output, masq", Icons.Outlined.Security, onZones)
		MoreRow("Правила firewall", "Разрешить/запретить трафик", Icons.Outlined.Rule, onRules)
		MoreRow("Маршруты", "Статические маршруты network.route", Icons.Outlined.CallSplit, onRoutes)
		MoreRow("VPN-пиры", "AmneziaWG/WireGuard: пиры и endpoint", Icons.Outlined.VpnKey, onVpnPeers)
		MoreRow("ZeroTier", "Сети ZeroTier: join/leave, allow_*", Icons.Outlined.Hub, onZeroTier)
		MoreRow("Журнал событий", "Системный лог роутера", Icons.Outlined.Article, onLogs)
		MoreRow("Настройки приложения", "Биометрия, тема, оформление", Icons.Outlined.Settings, onSettings)
		MoreRow("Сменить роутер", "Вернуться к списку устройств", Icons.Outlined.SwapHoriz, onSwitch)
		MoreRow("Выйти из сессии", "Забыть cookie и session на этом устройстве", Icons.Outlined.Logout, onLogout)
		MoreRow("О приложении", "WRT Remote ${BuildConfig.VERSION_NAME}", Icons.Outlined.Info, { about = true })
	}

	if (about) {
		AlertDialog(
			onDismissRequest = { about = false },
			title = { Text("WRT Remote") },
			text = {
				Text(
					"Android-клиент для OpenWrt/LuCI в стиле темы Koka.\n\n" +
						"Версия ${BuildConfig.VERSION_NAME}.\n" +
						"Нативные экраны, диагностика сети и WebView для полного LuCI."
				)
			},
			confirmButton = {
				TextButton(onClick = { about = false }) { Text("Закрыть") }
			}
		)
	}
}

@Composable
private fun MoreRow(
	title: String,
	subtitle: String,
	icon: androidx.compose.ui.graphics.vector.ImageVector,
	onClick: () -> Unit
) {
	KokaCard(onClick = onClick) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
			Spacer(Modifier.size(12.dp))
			Column(modifier = Modifier.weight(1f)) {
				Text(title, style = MaterialTheme.typography.titleMedium)
				Text(
					subtitle,
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			Icon(
				Icons.Outlined.ChevronRight,
				contentDescription = null,
				tint = MaterialTheme.colorScheme.onSurfaceVariant
			)
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsScreen(vm: MainViewModel, onBack: () -> Unit) {
	val biometric by vm.biometricEnabled.collectAsStateWithLifecycle()
	val theme by vm.themeMode.collectAsStateWithLifecycle()
	val monitor by vm.monitorEnabled.collectAsStateWithLifecycle()
	val refreshSeconds by vm.refreshSeconds.collectAsStateWithLifecycle()
	val context = androidx.compose.ui.platform.LocalContext.current

	LaunchedEffect(Unit) { vm.syncSettings() }

	val notificationPermission = androidx.activity.compose.rememberLauncherForActivityResult(
		androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
	) { granted ->
		if (granted) vm.setMonitor(true)
		else android.widget.Toast.makeText(context, "Без разрешения уведомления не появятся", android.widget.Toast.LENGTH_LONG).show()
	}

	fun enableMonitor() {
		val needsPermission = android.os.Build.VERSION.SDK_INT >= 33 &&
			androidx.core.content.ContextCompat.checkSelfPermission(
				context,
				android.Manifest.permission.POST_NOTIFICATIONS
			) != android.content.pm.PackageManager.PERMISSION_GRANTED

		if (needsPermission) {
			notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
		} else {
			vm.setMonitor(true)
		}
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Настройки") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				}
			)
		}
	) { padding ->
		Column(
			modifier = Modifier
				.padding(padding)
				.fillMaxSize()
				.verticalScroll(rememberScrollState())
				.padding(16.dp),
			verticalArrangement = Arrangement.spacedBy(14.dp)
		) {
			KokaCard {
				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text("Биометрия", style = MaterialTheme.typography.titleMedium)
						Text(
							"Запрашивать отпечаток при открытии роутера",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
					KokaSwitch(checked = biometric, onCheckedChange = { vm.setBiometric(it) })
				}
			}

			KokaCard {
				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text("Уведомления о падении интернета", style = MaterialTheme.typography.titleMedium)
						Text(
							"Фоновый мониторинг каждые 45 секунд. Приходит уведомление, когда WAN теряет связь и когда возвращается.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
					KokaSwitch(
						checked = monitor,
						onCheckedChange = { enabled ->
							if (enabled) enableMonitor() else vm.setMonitor(false)
						}
					)
				}
			}

			KokaCard {
				Text("Автообновление дашборда", style = MaterialTheme.typography.titleMedium)
				Text(
					"Как часто приложение опрашивает роутер на главном экране.",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				Spacer(Modifier.height(6.dp))
				listOf(
					15 to "15 секунд",
					30 to "30 секунд",
					60 to "1 минута",
					120 to "2 минуты"
				).forEach { (value, label) ->
					Row(
						verticalAlignment = Alignment.CenterVertically,
						modifier = Modifier.fillMaxWidth()
					) {
						RadioButton(
							selected = refreshSeconds == value,
							onClick = { vm.setRefreshSeconds(value) }
						)
						Text(label)
					}
				}
			}

			KokaCard {
				Text("Тема", style = MaterialTheme.typography.titleMedium)
				Spacer(Modifier.height(8.dp))
				listOf(
					"system" to "Как в системе",
					"dark" to "Тёмная",
					"light" to "Светлая"
				).forEach { (value, label) ->
					Row(
						verticalAlignment = Alignment.CenterVertically,
						modifier = Modifier.fillMaxWidth()
					) {
						RadioButton(
							selected = theme == value,
							onClick = { vm.setTheme(value) }
						)
						Text(label)
					}
				}
			}

			HorizontalDivider()

			Text(
				"Пароль не хранится. Сессии и отпечатки сертификатов — в EncryptedSharedPreferences. " +
					"Для самоподписанного HTTPS используется доверие по отпечатку (TOFU).",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
		}
	}
}

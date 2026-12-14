package io.github.moseszz007.kokaremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.moseszz007.kokaremote.data.IfaceConfig
import io.github.moseszz007.kokaremote.data.IfaceInfo
import io.github.moseszz007.kokaremote.data.RadioInfo
import io.github.moseszz007.kokaremote.data.ServiceInfo
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.data.WifiNetworkConfig
import io.github.moseszz007.kokaremote.data.WifiNetworkInfo
import io.github.moseszz007.kokaremote.data.WifiRadioConfig
import io.github.moseszz007.kokaremote.data.WifiRadioInfo
import io.github.moseszz007.kokaremote.data.WifiScanNetwork
import io.github.moseszz007.kokaremote.data.WifiStation
import io.github.moseszz007.kokaremote.data.ZapretStatus
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.EmptyState
import io.github.moseszz007.kokaremote.ui.components.ErrorState
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.KokaSwitch
import io.github.moseszz007.kokaremote.ui.components.LabelValue
import io.github.moseszz007.kokaremote.ui.components.LoadingState
import io.github.moseszz007.kokaremote.ui.components.SectionTitle
import io.github.moseszz007.kokaremote.ui.components.StatusPill
import io.github.moseszz007.kokaremote.ui.components.formatBytes
import io.github.moseszz007.kokaremote.ui.components.formatUptime
import io.github.moseszz007.kokaremote.ui.theme.kokaAmber
import io.github.moseszz007.kokaremote.ui.theme.kokaGreen
import io.github.moseszz007.kokaremote.ui.theme.kokaRed

@Composable
fun InterfacesScreen(vm: MainViewModel) {
	val state by vm.interfaces.collectAsStateWithLifecycle()
	var restart by remember { mutableStateOf<IfaceInfo?>(null) }
	var toggle by remember { mutableStateOf<IfaceInfo?>(null) }
	var edit by remember { mutableStateOf<IfaceInfo?>(null) }

	when (val s = state) {
		UiState.Idle, UiState.Loading -> LoadingState()
		is UiState.Error -> ErrorState(s.message, onRetry = { vm.refreshInterfaces() })
		is UiState.Data -> {
			if (s.value.isEmpty()) {
				EmptyState("Интерфейсы не найдены", "Роутер не вернул список network.interface")
			} else {
				LazyColumn(
					modifier = Modifier.fillMaxSize(),
					contentPadding = PaddingValues(16.dp),
					verticalArrangement = Arrangement.spacedBy(12.dp)
				) {
					items(s.value, key = { it.name }) { iface ->
						InterfaceCard(
							iface = iface,
							onRestart = { restart = iface },
							onToggle = { toggle = iface },
							onEdit = {
								edit = iface
								vm.loadInterfaceConfig(iface.name)
							}
						)
					}
				}
			}
		}
	}

	restart?.let { iface ->
		ConfirmDialog(
			title = "Перезапустить ${iface.name}?",
			text = "Интерфейс кратковременно отключится. Если через него идёт ваш доступ к роутеру, связь прервётся.",
			confirmLabel = "Перезапустить",
			danger = true,
			onConfirm = { vm.restartInterface(iface.name) },
			onDismiss = { restart = null }
		)
	}

	toggle?.let { iface ->
		ConfirmDialog(
			title = if (iface.up) "Выключить ${iface.name}?" else "Включить ${iface.name}?",
			text = if (iface.up) {
				"Интерфейс будет выключен. Если через него идёт ваш доступ к роутеру, связь прервётся."
			} else {
				"Интерфейс будет включён на роутере."
			},
			confirmLabel = if (iface.up) "Выключить" else "Включить",
			danger = iface.up,
			onConfirm = { vm.setInterface(iface.name, !iface.up) },
			onDismiss = { toggle = null }
		)
	}

	edit?.let { iface ->
		InterfaceEditDialog(
			vm = vm,
			iface = iface,
			onDismiss = { edit = null }
		)
	}
}

@Composable
private fun InterfaceCard(
	iface: IfaceInfo,
	onRestart: () -> Unit,
	onToggle: () -> Unit,
	onEdit: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Icon(
				Icons.Outlined.Lan,
				contentDescription = null,
				tint = MaterialTheme.colorScheme.primary
			)
			Spacer(Modifier.width(10.dp))
			Column(modifier = Modifier.weight(1f)) {
				Text(iface.name, style = MaterialTheme.typography.titleMedium)
				Text(
					iface.proto ?: "интерфейс",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			StatusPill(online = iface.up, textOn = "поднят", textOff = "опущен")
		}

		Spacer(Modifier.height(8.dp))
		LabelValue("IPv4", iface.ipv4 ?: "—")
		LabelValue("Устройство", iface.device ?: "—")
		LabelValue("RX", formatBytes(iface.rxBytes))
		LabelValue("TX", formatBytes(iface.txBytes))
		LabelValue("Аптайм", formatUptime(iface.uptime))

		Spacer(Modifier.height(10.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			OutlinedButton(onClick = onRestart) { Text("Перезапустить") }
			TextButton(onClick = onToggle) {
				Text(if (iface.up) "Выключить" else "Включить")
			}
			TextButton(onClick = onEdit) { Text("Настроить") }
		}
	}
}

@Composable
private fun InterfaceEditDialog(vm: MainViewModel, iface: IfaceInfo, onDismiss: () -> Unit) {
	val config by vm.interfaceConfig.collectAsStateWithLifecycle()
	val busy by vm.interfaceConfigBusy.collectAsStateWithLifecycle()
	var saveConfirm by remember { mutableStateOf(false) }
	val c = config

	if (c == null) {
		AlertDialog(
			onDismissRequest = onDismiss,
			title = { Text("Интерфейс ${iface.name}") },
			text = {
				Row(verticalAlignment = Alignment.CenterVertically) {
					CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
					Spacer(Modifier.width(10.dp))
					Text("Читаю конфигурацию…")
				}
			},
			confirmButton = {
				TextButton(onClick = onDismiss) { Text("Закрыть") }
			}
		)
		return
	}

	var proto by remember(c) { mutableStateOf(c.proto) }
	var device by remember(c) { mutableStateOf(c.device) }
	var ipaddr by remember(c) { mutableStateOf(c.ipaddr) }
	var netmask by remember(c) { mutableStateOf(c.netmask) }
	var gateway by remember(c) { mutableStateOf(c.gateway) }
	var dnsText by remember(c) { mutableStateOf(c.dns.joinToString("\n")) }
	var mtu by remember(c) { mutableStateOf(c.mtu) }
	var metric by remember(c) { mutableStateOf(c.metric) }
	var username by remember(c) { mutableStateOf(c.username) }
	var password by remember(c) { mutableStateOf(c.password) }
	var disabled by remember(c) { mutableStateOf(c.disabled) }

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Интерфейс ${c.name}") },
		text = {
			Column(
				modifier = Modifier
					.heightIn(max = 460.dp)
					.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				OutlinedTextField(
					value = proto,
					onValueChange = { proto = it },
					label = { Text("Протокол") },
					supportingText = { Text("static, dhcp, pppoe, none, amneziawg…") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = device,
					onValueChange = { device = it },
					label = { Text("Устройство") },
					supportingText = { Text("eth0, br-lan, pppoe-wan…") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					OutlinedTextField(
						value = ipaddr,
						onValueChange = { ipaddr = it },
						label = { Text("IP") },
						singleLine = true,
						modifier = Modifier.weight(1f)
					)
					OutlinedTextField(
						value = netmask,
						onValueChange = { netmask = it },
						label = { Text("Маска") },
						singleLine = true,
						modifier = Modifier.weight(1f)
					)
				}
				OutlinedTextField(
					value = gateway,
					onValueChange = { gateway = it },
					label = { Text("Шлюз") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = dnsText,
					onValueChange = { dnsText = it },
					label = { Text("DNS") },
					supportingText = { Text("По одному адресу в строке") },
					minLines = 2,
					maxLines = 4,
					modifier = Modifier.fillMaxWidth()
				)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					OutlinedTextField(
						value = mtu,
						onValueChange = { mtu = it.filter(Char::isDigit) },
						label = { Text("MTU") },
						singleLine = true,
						keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
						modifier = Modifier.weight(1f)
					)
					OutlinedTextField(
						value = metric,
						onValueChange = { metric = it.filter(Char::isDigit) },
						label = { Text("Метрика") },
						singleLine = true,
						keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
						modifier = Modifier.weight(1f)
					)
				}
				OutlinedTextField(
					value = username,
					onValueChange = { username = it },
					label = { Text("Пользователь (PPPoE)") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = password,
					onValueChange = { password = it },
					label = { Text("Пароль (PPPoE)") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text("Отключён", style = MaterialTheme.typography.bodyMedium)
						Text(
							"Не поднимать интерфейс при загрузке",
							style = MaterialTheme.typography.labelSmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
					KokaSwitch(checked = disabled, onCheckedChange = { disabled = it })
				}
			}
		},
		confirmButton = {
			Button(onClick = { saveConfirm = true }, enabled = !busy) {
				Text("Сохранить")
			}
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Отмена") }
		}
	)

	if (saveConfirm) {
		val updated = c.copy(
			proto = proto.trim(),
			device = device.trim(),
			ipaddr = ipaddr.trim(),
			netmask = netmask.trim(),
			gateway = gateway.trim(),
			dns = splitList(dnsText),
			mtu = mtu.trim(),
			metric = metric.trim(),
			username = username.trim(),
			password = password,
			disabled = disabled
		)
		ConfirmDialog(
			title = "Применить настройки ${c.name}?",
			text = "Сеть будет перезагружена. Если вы меняете LAN или WAN, соединение с роутером " +
				"может кратко прерваться.",
			confirmLabel = "Применить",
			danger = true,
			onConfirm = {
				vm.saveInterfaceConfig(updated)
				onDismiss()
			},
			onDismiss = { saveConfirm = false }
		)
	}
}

private fun splitList(text: String): List<String> =
	text.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.toList()

@Composable
fun WifiScreen(vm: MainViewModel) {
	val state by vm.wifi.collectAsStateWithLifecycle()
	val busy by vm.wifiBusy.collectAsStateWithLifecycle()
	val stationsState by vm.wifiStations.collectAsStateWithLifecycle()
	val scanState by vm.wifiScan.collectAsStateWithLifecycle()
	val scanBusy by vm.wifiExtraBusy.collectAsStateWithLifecycle()
	var radioEdit by remember { mutableStateOf<WifiRadioInfo?>(null) }
	var networkEdit by remember { mutableStateOf<Pair<WifiRadioInfo, WifiNetworkInfo>?>(null) }
	var addTo by remember { mutableStateOf<WifiRadioInfo?>(null) }
	var deleteNetwork by remember { mutableStateOf<Pair<WifiRadioInfo, WifiNetworkInfo>?>(null) }

	when (val s = state) {
		UiState.Idle, UiState.Loading -> LoadingState()
		is UiState.Error -> ErrorState(s.message, onRetry = { vm.refreshWifi() })
		is UiState.Data -> {
			if (s.value.isEmpty()) {
				EmptyState(
					"Wi-Fi не найден",
					"В UCI нет секций wireless. На этом роутере нет Wi-Fi или он не настроен."
				)
			} else {
				LaunchedEffect(s.value) {
					if (vm.wifiStations.value is UiState.Idle) vm.refreshWifiStations()
				}
				LazyColumn(
					modifier = Modifier.fillMaxSize(),
					contentPadding = PaddingValues(16.dp),
					verticalArrangement = Arrangement.spacedBy(12.dp)
				) {
					items(s.value, key = { it.device }) { radio ->
						WifiRadioCard(
							radio = radio,
							busy = busy,
							onEditRadio = { radioEdit = radio },
							onEditNetwork = { networkEdit = radio to it },
							onAdd = { addTo = radio },
							onDelete = { deleteNetwork = radio to it }
						)
					}
					item {
						WifiClientsCard(
							state = stationsState,
							onRefresh = { vm.refreshWifiStations() }
						)
					}
					item {
						WifiScanCard(
							radios = s.value,
							state = scanState,
							busy = scanBusy,
							onScan = { vm.scanWifi(it) }
						)
					}
				}
			}
		}
	}

	radioEdit?.let { radio ->
		WifiRadioDialog(
			radio = radio,
			onSave = { config ->
				vm.saveWifiRadio(config)
				radioEdit = null
			},
			onDismiss = { radioEdit = null }
		)
	}

	networkEdit?.let { (radio, network) ->
		WifiNetworkDialog(
			radio = radio,
			network = network,
			onSave = { config ->
				vm.saveWifiNetwork(config)
				networkEdit = null
			},
			onDismiss = { networkEdit = null }
		)
	}

	addTo?.let { radio ->
		WifiAddNetworkDialog(
			radio = radio,
			onSave = { network, ssid, key, isolate, guest ->
				vm.addWifiNetwork(radio.device, network, ssid, key, isolate, guest)
				addTo = null
			},
			onDismiss = { addTo = null }
		)
	}

	deleteNetwork?.let { (_, network) ->
		ConfirmDialog(
			title = "Удалить сеть ${network.ssid}?",
			text = "Точка доступа будет удалена из конфигурации. Подключённые устройства отключатся.",
			confirmLabel = "Удалить",
			danger = true,
			onConfirm = { vm.deleteWifiNetwork(network.section, network.ssid) },
			onDismiss = { deleteNetwork = null }
		)
	}
}

@Composable
private fun WifiRadioCard(
	radio: WifiRadioInfo,
	busy: Boolean,
	onEditRadio: () -> Unit,
	onEditNetwork: (WifiNetworkInfo) -> Unit,
	onAdd: () -> Unit,
	onDelete: (WifiNetworkInfo) -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Icon(
				Icons.Outlined.Wifi,
				contentDescription = null,
				tint = MaterialTheme.colorScheme.primary
			)
			Spacer(Modifier.width(10.dp))
			Column(modifier = Modifier.weight(1f)) {
				Text(radio.device, style = MaterialTheme.typography.titleMedium)
				Text(
					listOfNotNull(
						radio.band?.let { "band $it" },
						radio.channel?.let { "канал $it" },
						radio.htmode
					).joinToString(" · ").ifBlank { "радио" },
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			StatusPill(online = !radio.disabled, textOn = "включено", textOff = "выключено")
		}

		Spacer(Modifier.height(6.dp))
		LabelValue("Мощность", radio.txpower?.let { "$it dBm" } ?: "—")
		LabelValue("Страна", radio.country ?: "—")

		if (radio.networks.isEmpty()) {
			Spacer(Modifier.height(6.dp))
			Text(
				"На этом радио нет точек доступа.",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
		} else {
			radio.networks.forEach { network ->
				Spacer(Modifier.height(8.dp))
				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text(
							network.ssid.ifBlank { "скрытая сеть" },
							style = MaterialTheme.typography.bodyLarge
						)
						Text(
							buildString {
								append(network.encryption ?: "—")
								if (network.network != null) append(" · ${network.network}")
								if (network.hidden) append(" · скрыта")
								if (network.isolate) append(" · изолирована")
								if (network.guest) append(" · гостевая")
								if (network.disabled) append(" · выключена")
							},
							style = MaterialTheme.typography.labelSmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
					TextButton(onClick = { onEditNetwork(network) }, enabled = !busy) {
						Text("Изменить")
					}
					TextButton(onClick = { onDelete(network) }, enabled = !busy) {
						Text("Удалить")
					}
				}
			}
		}

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			OutlinedButton(onClick = onEditRadio, enabled = !busy) {
				Text("Настроить радио")
			}
			TextButton(onClick = onAdd, enabled = !busy) {
				Text("Добавить сеть")
			}
		}
	}
}

@Composable
private fun WifiClientsCard(
	state: UiState<List<WifiStation>>,
	onRefresh: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			SectionTitle("Клиенты Wi-Fi", modifier = Modifier.weight(1f))
			IconButton(onClick = onRefresh) {
				Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
			}
		}
		Spacer(Modifier.height(6.dp))
		when (state) {
			UiState.Idle, UiState.Loading -> {
				Row(verticalAlignment = Alignment.CenterVertically) {
					CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
					Spacer(Modifier.width(10.dp))
					Text("Загружаю клиентов…", style = MaterialTheme.typography.bodySmall)
				}
			}
			is UiState.Error -> {
				Text(
					state.message,
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.error
				)
				Spacer(Modifier.height(4.dp))
				Text(
					"Проверьте ACL пользователя: для iwinfo нужны права на чтение Wi-Fi.",
					style = MaterialTheme.typography.labelSmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			is UiState.Data -> {
				if (state.value.isEmpty()) {
					Text(
						"Нет подключённых клиентов",
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				} else {
					state.value.forEachIndexed { index, station ->
						if (index > 0) Spacer(Modifier.height(10.dp))
						WifiStationRow(station)
					}
				}
			}
		}
	}
}

@Composable
private fun WifiStationRow(station: WifiStation) {
	Column(modifier = Modifier.fillMaxWidth()) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					station.hostname?.takeIf { it.isNotBlank() } ?: station.mac,
					style = MaterialTheme.typography.bodyLarge
				)
				Text(
					listOfNotNull(station.mac.takeIf { it.isNotBlank() }, station.ip?.takeIf { it.isNotBlank() })
						.joinToString(" · "),
					style = MaterialTheme.typography.labelSmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					fontFamily = FontFamily.Monospace
				)
			}
			station.signal?.let { sig ->
				val color = when {
					sig >= -55 -> kokaGreen()
					sig >= -70 -> kokaAmber()
					else -> kokaRed()
				}
				Text(
					"$sig dBm",
					style = MaterialTheme.typography.bodySmall,
					color = color,
					fontFamily = FontFamily.Monospace
				)
			}
		}
		val rate = buildString {
			val rx = station.rxMbps
			val tx = station.txMbps
			if (rx != null || tx != null) {
				append("приём/передача ${rx ?: "—"}/${tx ?: "—"} Мбит/с")
			}
		}
		val time = station.connectedSeconds?.let { formatConnectedTime(it) }
		val details = listOfNotNull(rate.takeIf { it.isNotBlank() }, time).joinToString(" · ")
		if (details.isNotBlank()) {
			Spacer(Modifier.height(2.dp))
			Text(
				details,
				style = MaterialTheme.typography.labelSmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
		}
	}
}

private fun formatConnectedTime(seconds: Long): String {
	if (seconds <= 0) return "менее минуты"
	val h = seconds / 3600
	val m = (seconds % 3600) / 60
	return when {
		h > 0 && m > 0 -> "${h} ч ${m} мин"
		h > 0 -> "${h} ч"
		else -> "${m} мин"
	}
}

@Composable
private fun WifiScanCard(
	radios: List<WifiRadioInfo>,
	state: UiState<List<WifiScanNetwork>>,
	busy: Boolean,
	onScan: (String) -> Unit
) {
	val devices = remember(radios) { radios.map { it.device }.distinct() }
	var selected by remember(devices) { mutableStateOf(devices.firstOrNull().orEmpty()) }

	KokaCard {
		SectionTitle("Сканирование сетей")
		Spacer(Modifier.height(8.dp))
		if (devices.isNotEmpty()) {
			Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
				devices.forEach { dev ->
					FilterChip(
						selected = selected == dev,
						onClick = { selected = dev },
						label = { Text(dev) }
					)
				}
			}
			Spacer(Modifier.height(8.dp))
		}
		Row(verticalAlignment = Alignment.CenterVertically) {
			Button(onClick = { onScan(selected) }, enabled = !busy && selected.isNotBlank()) {
				if (busy) {
					CircularProgressIndicator(
						modifier = Modifier.size(16.dp),
						strokeWidth = 2.dp,
						color = MaterialTheme.colorScheme.onPrimary
					)
					Spacer(Modifier.width(8.dp))
				}
				Text("Сканировать")
			}
		}
		Spacer(Modifier.height(6.dp))
		Text(
			"Сканирование может на пару секунд ухудшить связь с клиентами.",
			style = MaterialTheme.typography.labelSmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant
		)
		Spacer(Modifier.height(8.dp))
		when (state) {
			UiState.Idle -> {
				Text(
					"Нажмите „Сканировать“",
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			UiState.Loading -> {
				Row(verticalAlignment = Alignment.CenterVertically) {
					CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
					Spacer(Modifier.width(10.dp))
					Text("Сканирую…", style = MaterialTheme.typography.bodySmall)
				}
			}
			is UiState.Error -> {
				Text(
					state.message,
					style = MaterialTheme.typography.bodyMedium,
					color = MaterialTheme.colorScheme.error
				)
			}
			is UiState.Data -> {
				if (state.value.isEmpty()) {
					Text(
						"Сети не найдены",
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				} else {
					state.value.forEachIndexed { index, net ->
						if (index > 0) Spacer(Modifier.height(10.dp))
						WifiScanRow(net)
					}
				}
			}
		}
	}
}

@Composable
private fun WifiScanRow(net: WifiScanNetwork) {
	Row(verticalAlignment = Alignment.Top) {
		Column(modifier = Modifier.weight(1f)) {
			Text(
				net.ssid.ifBlank { "(скрытая сеть)" },
				style = MaterialTheme.typography.bodyLarge
			)
			Text(
				buildString {
					append(net.bssid)
					val chBand = listOfNotNull(net.channel?.let { "канал $it" }, net.band.takeIf { it.isNotBlank() })
					if (chBand.isNotEmpty()) append(" · ").append(chBand.joinToString(" "))
				},
				style = MaterialTheme.typography.labelSmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				fontFamily = FontFamily.Monospace
			)
			Text(
				net.encryption,
				style = MaterialTheme.typography.labelSmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
		}
		net.signal?.let { sig ->
			val color = when {
				sig >= -55 -> kokaGreen()
				sig >= -70 -> kokaAmber()
				else -> kokaRed()
			}
			Text(
				"$sig dBm",
				style = MaterialTheme.typography.bodySmall,
				color = color,
				fontFamily = FontFamily.Monospace
			)
		}
	}
}

@Composable
private fun WifiRadioDialog(
	radio: WifiRadioInfo,
	onSave: (WifiRadioConfig) -> Unit,
	onDismiss: () -> Unit
) {
	var band by remember(radio) { mutableStateOf(radio.band ?: "2g") }
	var channel by remember(radio) { mutableStateOf(radio.channel ?: "auto") }
	var htmode by remember(radio) { mutableStateOf(radio.htmode ?: "") }
	var txpower by remember(radio) { mutableStateOf(radio.txpower ?: "") }
	var country by remember(radio) { mutableStateOf(radio.country ?: "") }
	var disabled by remember(radio) { mutableStateOf(radio.disabled) }

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Радио ${radio.device}") },
		text = {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				Text("Диапазон", style = MaterialTheme.typography.bodyMedium)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf("2g", "5g", "6g").forEach { value ->
						FilterChip(
							selected = band == value,
							onClick = { band = value },
							label = { Text(value) }
						)
					}
				}
				OutlinedTextField(
					value = channel,
					onValueChange = { channel = it },
					label = { Text("Канал") },
					supportingText = { Text("auto или номер канала") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = htmode,
					onValueChange = { htmode = it },
					label = { Text("Ширина канала") },
					supportingText = { Text("HT20, HT40, VHT80, HE80…") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = txpower,
					onValueChange = { txpower = it.filter(Char::isDigit) },
					label = { Text("Мощность, dBm") },
					keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = country,
					onValueChange = { country = it },
					label = { Text("Страна") },
					supportingText = { Text("RU, DE, US…") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text("Радио выключено", style = MaterialTheme.typography.bodyMedium)
					}
					KokaSwitch(checked = disabled, onCheckedChange = { disabled = it })
				}
			}
		},
		confirmButton = {
			Button(onClick = {
				onSave(
					WifiRadioConfig(
						device = radio.device,
						band = band,
						channel = channel.trim(),
						htmode = htmode.trim(),
						txpower = txpower.trim(),
						country = country.trim().uppercase(),
						disabled = disabled
					)
				)
			}) { Text("Применить") }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Отмена") }
		}
	)
}

@Composable
private fun WifiNetworkDialog(
	radio: WifiRadioInfo,
	network: WifiNetworkInfo,
	onSave: (WifiNetworkConfig) -> Unit,
	onDismiss: () -> Unit
) {
	var ssid by remember(network) { mutableStateOf(network.ssid) }
	var encryption by remember(network) { mutableStateOf(network.encryption ?: "psk2") }
	var password by remember(network) { mutableStateOf("") }
	var hidden by remember(network) { mutableStateOf(network.hidden) }
	var isolate by remember(network) { mutableStateOf(network.isolate) }
	var disabled by remember(network) { mutableStateOf(network.disabled) }

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Сеть ${network.ssid}") },
		text = {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				OutlinedTextField(
					value = ssid,
					onValueChange = { ssid = it },
					label = { Text("SSID") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				Text("Шифрование", style = MaterialTheme.typography.bodyMedium)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf("psk2", "psk", "psk-mixed", "sae", "none").forEach { value ->
						FilterChip(
							selected = encryption == value,
							onClick = { encryption = value },
							label = { Text(value) }
						)
					}
				}
				OutlinedTextField(
					value = password,
					onValueChange = { password = it },
					label = { Text("Новый пароль (необязательно)") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				ToggleWifiLine("Скрыть SSID", hidden) { hidden = it }
				ToggleWifiLine("Изолировать клиентов", isolate) { isolate = it }
				ToggleWifiLine("Сеть выключена", disabled) { disabled = it }
				Text(
					"Пустой пароль оставит текущий. После сохранения Wi-Fi перезагрузится.",
					style = MaterialTheme.typography.labelSmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		},
		confirmButton = {
			Button(onClick = {
				onSave(
					WifiNetworkConfig(
						section = network.section,
						device = radio.device,
						ssid = ssid.trim(),
						network = network.network ?: "lan",
						encryption = encryption,
						key = password,
						hidden = hidden,
						isolate = isolate,
						disabled = disabled,
						guest = network.guest
					)
				)
			}) { Text("Применить") }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Отмена") }
		}
	)
}

@Composable
private fun WifiAddNetworkDialog(
	radio: WifiRadioInfo,
	onSave: (String, String, String, Boolean, Boolean) -> Unit,
	onDismiss: () -> Unit
) {
	var ssid by remember { mutableStateOf("") }
	var password by remember { mutableStateOf("") }
	var network by remember { mutableStateOf("lan") }
	var isolate by remember { mutableStateOf(false) }
	var guest by remember { mutableStateOf(false) }
	val valid = ssid.isNotBlank() && password.length >= 8

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Новая сеть на ${radio.device}") },
		text = {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				OutlinedTextField(
					value = ssid,
					onValueChange = { ssid = it },
					label = { Text("SSID") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = password,
					onValueChange = { password = it },
					label = { Text("Пароль (мин. 8)") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				ToggleWifiLine("Гостевая сеть", guest) { guest = it }
				if (guest) {
					Text(
						"Будет создана сеть guest 192.168.2.1/24 с DHCP и отдельной зоной firewall.",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				} else {
					OutlinedTextField(
						value = network,
						onValueChange = { network = it },
						label = { Text("Сеть (network)") },
						supportingText = { Text("Обычно lan или guest") },
						singleLine = true,
						modifier = Modifier.fillMaxWidth()
					)
				}
				ToggleWifiLine("Изолировать клиентов", isolate) { isolate = it }
				Text(
					if (guest)
						"Сеть guest, DHCP и отдельная зона firewall будут созданы автоматически."
					else
						"Будет создана точка доступа psk2. Сеть guest должна быть настроена в LuCI.",
					style = MaterialTheme.typography.labelSmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		},
		confirmButton = {
			Button(
				onClick = {
					val net = if (guest) "guest" else network.trim().ifBlank { "lan" }
					onSave(net, ssid.trim(), password, isolate, guest)
				},
				enabled = valid
			) { Text("Создать") }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Отмена") }
		}
	)
}

@Composable
private fun ToggleWifiLine(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
	Row(verticalAlignment = Alignment.CenterVertically) {
		Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
		KokaSwitch(checked = checked, onCheckedChange = onChange)
	}
}

@Composable
fun ServicesScreen(vm: MainViewModel, onOpenZapret: () -> Unit) {
	val state by vm.services.collectAsStateWithLifecycle()
	val zapret by vm.zapret.collectAsStateWithLifecycle()
	var restart by remember { mutableStateOf<ServiceInfo?>(null) }
	var toggle by remember { mutableStateOf<ServiceInfo?>(null) }
	var query by remember { mutableStateOf("") }

	val critical = remember {
		setOf("dnsmasq", "network", "firewall", "dropbear", "uhttpd")
	}

	LaunchedEffect(Unit) { vm.refreshZapret() }

	when (val s = state) {
		UiState.Idle, UiState.Loading -> LoadingState()
		is UiState.Error -> ErrorState(s.message, onRetry = { vm.refreshServices() })
		is UiState.Data -> {
			if (s.value.isEmpty()) {
				EmptyState("Службы не найдены", "service list вернул пустой список")
			} else {
				val filtered = s.value.filter { it.name.contains(query, ignoreCase = true) }

				LazyColumn(
					modifier = Modifier.fillMaxSize(),
					contentPadding = PaddingValues(16.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp)
				) {
					val z = zapret
					if (z != null && z.installed) {
						item {
							ZapretCard(
								status = z,
								onRestart = {
									vm.serviceAction("zapret", "restart")
									vm.refreshZapret()
								},
								onOpen = onOpenZapret
							)
						}
					}
					item {
						SectionTitle("Службы procd")
					}
					item {
						OutlinedTextField(
							value = query,
							onValueChange = { query = it },
							label = { Text("Поиск службы") },
							singleLine = true,
							modifier = Modifier.fillMaxWidth()
						)
					}
					if (filtered.isEmpty()) {
						item {
							EmptyState("Ничего не найдено", "Измените запрос")
						}
					}
					items(filtered, key = { it.name }) { service ->
						ServiceCard(
							service = service,
							onRestart = { restart = service },
							onStartStop = {
								if (critical.contains(service.name)) {
									toggle = service
								} else {
									vm.serviceAction(service.name, if (service.running) "stop" else "start")
								}
							}
						)
					}
					item {
						Text(
							"Показаны все службы procd. Перезапуск и запуск выполняются через " +
								"/etc/init.d/<имя>. Некоторым командам нужны расширенные ACL.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}
			}
		}
	}

	restart?.let { service ->
		ConfirmDialog(
			title = "Перезапустить ${service.name}?",
			text = if (critical.contains(service.name)) {
				"Это критичная служба. Кратковременный обрыв связи или DNS возможен."
			} else {
				"Служба будет перезапущена на роутере."
			},
			confirmLabel = "Перезапустить",
			danger = critical.contains(service.name),
			onConfirm = { vm.restartService(service.name) },
			onDismiss = { restart = null }
		)
	}

	toggle?.let { service ->
		ConfirmDialog(
			title = if (service.running) "Остановить ${service.name}?" else "Запустить ${service.name}?",
			text = if (service.running) {
				"Критичная служба будет остановлена — связь, DNS или доступ к LuCI могут прерваться."
			} else {
				"Служба будет запущена на роутере."
			},
			confirmLabel = if (service.running) "Остановить" else "Запустить",
			danger = service.running,
			onConfirm = {
				vm.serviceAction(service.name, if (service.running) "stop" else "start")
			},
			onDismiss = { toggle = null }
		)
	}
}

@Composable
private fun ZapretCard(status: ZapretStatus, onRestart: () -> Unit, onOpen: () -> Unit) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			SectionTitle("Zapret", modifier = Modifier.weight(1f))
			StatusPill(
				online = status.running,
				textOn = "работает",
				textOff = "остановлен"
			)
		}
		Spacer(Modifier.height(6.dp))
		LabelValue("Версия", status.version ?: "—")
		LabelValue("Стратегия", status.strategy ?: status.flowseal ?: "—")
		LabelValue("Пакеты", status.packageManager ?: "—")
		Spacer(Modifier.height(6.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			TextButton(onClick = onOpen) { Text("Управление") }
			TextButton(onClick = onRestart) { Text("Перезапустить") }
		}
	}
}

@Composable
private fun ServiceCard(service: ServiceInfo, onRestart: () -> Unit, onStartStop: () -> Unit) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Icon(
				Icons.Outlined.Dns,
				contentDescription = null,
				tint = MaterialTheme.colorScheme.primary
			)
			Spacer(Modifier.width(10.dp))
			Column(modifier = Modifier.weight(1f)) {
				Text(
					service.name,
					style = MaterialTheme.typography.titleMedium
				)
				if (service.instances > 0) {
					Text(
						"${service.instances} экз.",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}
			StatusPill(online = service.running, textOn = "работает", textOff = "остановлена")
		}
		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			TextButton(onClick = onRestart) { Text("Перезапустить") }
			TextButton(onClick = onStartStop) {
				Text(if (service.running) "Остановить" else "Запустить")
			}
		}
	}
}

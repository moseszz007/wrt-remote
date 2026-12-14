package io.github.moseszz007.kokaremote.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.moseszz007.kokaremote.data.SteerCheck
import io.github.moseszz007.kokaremote.data.SteerCheckGroup
import io.github.moseszz007.kokaremote.data.SteerDevice
import io.github.moseszz007.kokaremote.data.SteerDevices
import io.github.moseszz007.kokaremote.data.SteerDiagnostics
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.data.ZapretSteerState
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.KokaSwitch
import io.github.moseszz007.kokaremote.ui.components.LabelValue
import io.github.moseszz007.kokaremote.ui.components.LoadingState
import io.github.moseszz007.kokaremote.ui.components.SectionTitle
import io.github.moseszz007.kokaremote.ui.components.StatusPill

private data class SteerConfirm(
	val title: String,
	val text: String,
	val danger: Boolean,
	val action: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZapretSteerScreen(vm: MainViewModel, onBack: () -> Unit) {
	val state by vm.zapretSteer.collectAsStateWithLifecycle()
	val busy by vm.zapretSteerBusy.collectAsStateWithLifecycle()
	val diag by vm.steerDiag.collectAsStateWithLifecycle()
	val devices by vm.steerDevices.collectAsStateWithLifecycle()
	val extraBusy by vm.steerExtraBusy.collectAsStateWithLifecycle()
	var confirm by remember { mutableStateOf<SteerConfirm?>(null) }

	LaunchedEffect(Unit) {
		if (vm.zapretSteer.value == null) vm.refreshZapretSteer()
		if (vm.steerDiag.value is UiState.Idle) vm.refreshSteerDiagnostics()
		if (vm.steerDevices.value is UiState.Idle) vm.refreshSteerDevices()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Steer") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				},
				actions = {
					if (busy) {
						CircularProgressIndicator(
							modifier = Modifier.size(20.dp),
							strokeWidth = 2.dp
						)
					}
					IconButton(onClick = { vm.refreshZapretSteer() }, enabled = !busy) {
						Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
					}
				}
			)
		}
	) { padding ->
		val s = state
		if (s == null) {
			LoadingState(Modifier.padding(padding))
		} else {
			LazyColumn(
				modifier = Modifier
					.padding(padding)
					.fillMaxSize(),
				contentPadding = PaddingValues(16.dp),
				verticalArrangement = Arrangement.spacedBy(12.dp)
			) {
				item {
					SteerMainCard(
						state = s,
						busy = busy,
						onInstall = {
							confirm = SteerConfirm(
								title = "Установить Steer?",
								text = "Будет установлено ядро steer. Это займёт пару минут.",
								danger = false,
								action = { vm.steerInstall() }
							)
						},
						onStart = { vm.steerStart() },
						onStop = {
							confirm = SteerConfirm(
								title = "Выключить Steer?",
								text = "Туннели и правила будут остановлены.",
								danger = true,
								action = { vm.steerStop() }
							)
						},
						onRestart = {
							confirm = SteerConfirm(
								title = "Перезапустить Steer?",
								text = "Туннели и правила будут перезапущены, связь может кратко прерваться.",
								danger = false,
								action = { vm.steerRestart() }
							)
						},
						onRemove = {
							confirm = SteerConfirm(
								title = "Удалить Steer?",
								text = "Туннели WARP, списки и выбор сервисов панели удалятся.",
								danger = true,
								action = { vm.steerRemove() }
							)
						}
					)
				}

				item {
					SteerWarpCard(
						state = s,
						busy = busy,
						onSetup = {
							confirm = SteerConfirm(
								title = "Подключить WARP?",
								text = "Поиск и настройка туннелей займут 5–10 минут.",
								danger = false,
								action = { vm.steerWarpSetup() }
							)
						},
						onRestart = { vm.steerWarpRestart() },
						onEndpoint = {
							confirm = SteerConfirm(
								title = "Сменить точки входа WARP?",
								text = "Проверка точек входа займёт 5–10 минут. Туннели могут переподключаться.",
								danger = false,
								action = { vm.steerWarpEndpoint() }
							)
						},
						onRecreate = {
							confirm = SteerConfirm(
								title = "Создать новые ключи WARP?",
								text = "Туннели переподключатся с новыми ключами Cloudflare.",
								danger = true,
								action = { vm.steerWarpRecreate() }
							)
						}
					)
				}

				item {
					SteerSettingsCard(
						state = s,
						busy = busy,
						onFail = { vm.setSteerOnFail(it) },
						onDns = { vm.setSteerDnsMode(it) },
						onRealIp = { vm.setSteerRealIp(it) },
						onTorrent = { vm.setSteerTorrent(it) },
						onQuic = { vm.setSteerQuic(it) },
						onNopq = { vm.setSteerNopq(it) }
					)
				}

				item {
					SteerDiagnosticsCard(
						state = diag,
						busy = busy || extraBusy,
						onRefresh = { vm.refreshSteerDiagnostics() }
					)
				}

				item {
					SteerDevicesCard(
						state = devices,
						busy = busy || extraBusy,
						onRefresh = { vm.refreshSteerDevices() },
						onSave = { vm.saveSteerDevices(it) }
					)
				}

				item {
					Text(
						"Секции, подписки VPN и расширенная настройка Steer пока остаются в LuCI.",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}
		}
	}

	confirm?.let { pending ->
		ConfirmDialog(
			title = pending.title,
			text = pending.text,
			confirmLabel = "Выполнить",
			danger = pending.danger,
			onConfirm = { pending.action() },
			onDismiss = { confirm = null }
		)
	}
}

@Composable
private fun SteerMainCard(
	state: ZapretSteerState,
	busy: Boolean,
	onInstall: () -> Unit,
	onStart: () -> Unit,
	onStop: () -> Unit,
	onRestart: () -> Unit,
	onRemove: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			SectionTitle("Steer", modifier = Modifier.weight(1f))
			StatusPill(
				online = state.running,
				textOn = "работает",
				textOff = if (state.installed) "остановлен" else "не установлен"
			)
		}
		Spacer(Modifier.size(6.dp))
		LabelValue("Версия", state.version ?: "—")
		if (!state.latest.isNullOrBlank() && state.latest != state.version) {
			LabelValue("Доступна", state.latest)
		}
		LabelValue("Каналов", state.channels.toString())
		state.exit?.let { LabelValue("Выход", it) }

		Spacer(Modifier.size(8.dp))
		if (!state.installed) {
			OutlinedButton(onClick = onInstall, enabled = !busy) { Text("Установить") }
		} else {
			Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
				if (state.stopped || !state.running) {
					TextButton(onClick = onStart, enabled = !busy) { Text("Включить") }
				} else {
					TextButton(onClick = onStop, enabled = !busy) { Text("Выключить") }
				}
				TextButton(onClick = onRestart, enabled = !busy) { Text("Перезапустить") }
				TextButton(onClick = onRemove, enabled = !busy) { Text("Удалить") }
			}
		}
	}
}

@Composable
private fun SteerWarpCard(
	state: ZapretSteerState,
	busy: Boolean,
	onSetup: () -> Unit,
	onRestart: () -> Unit,
	onEndpoint: () -> Unit,
	onRecreate: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			SectionTitle("WARP", modifier = Modifier.weight(1f))
			StatusPill(
				online = state.warpUp,
				textOn = "подключён",
				textOff = if (state.warpOn) "не поднят" else "выключен"
			)
		}
		Spacer(Modifier.size(6.dp))
		LabelValue("Режим", state.warpMode ?: "—")
		if (state.warpHost != null) {
			LabelValue("Точка входа", "${state.warpHost}:${state.warpPort ?: "—"}")
		}
		state.warpColo?.let { LabelValue("Colo", it) }
		state.warpActive?.let { LabelValue("Активный", it) }

		Spacer(Modifier.size(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
			if (!state.warpOn) {
				TextButton(onClick = onSetup, enabled = !busy) { Text("Подключить WARP") }
			} else {
				TextButton(onClick = onRestart, enabled = !busy) { Text("Перезапустить") }
				TextButton(onClick = onEndpoint, enabled = !busy) { Text("Точки входа") }
				TextButton(onClick = onRecreate, enabled = !busy) { Text("Новые ключи") }
			}
		}
	}
}

@Composable
private fun SteerSettingsCard(
	state: ZapretSteerState,
	busy: Boolean,
	onFail: (String) -> Unit,
	onDns: (String) -> Unit,
	onRealIp: (Boolean) -> Unit,
	onTorrent: (String) -> Unit,
	onQuic: (String) -> Unit,
	onNopq: (String) -> Unit
) {
	KokaCard {
		SectionTitle("Настройки")
		Spacer(Modifier.size(6.dp))
		SteerChoice(
			title = "Если туннель упал",
			options = listOf("direct" to "Напрямую", "drop" to "Остановить"),
			current = state.onFail,
			busy = busy,
			onPick = onFail
		)
		SteerChoice(
			title = "DNS сервисов",
			options = listOf("tun" to "Через туннель", "router" to "Через роутер"),
			current = state.dnsMode,
			busy = busy,
			onPick = onDns
		)
		SteerChoice(
			title = "Точно по IP",
			options = listOf("on" to "Включено", "off" to "Выключено"),
			current = state.realIp,
			busy = busy,
			onPick = { onRealIp(it == "on") }
		)
		SteerChoice(
			title = "Торренты",
			options = listOf(
				"allow" to "Как весь трафик",
				"direct" to "Напрямую",
				"block" to "Не пускать"
			),
			current = state.torrent,
			busy = busy,
			onPick = onTorrent
		)
		SteerChoice(
			title = "QUIC в туннелях",
			options = listOf("allow" to "Разрешить", "block" to "Запретить"),
			current = state.quic,
			busy = busy,
			onPick = onQuic
		)
		SteerChoice(
			title = "ClientHello",
			options = listOf("auto" to "Авто", "on" to "Короткий", "off" to "Обычный"),
			current = state.nopqMode,
			busy = busy,
			onPick = onNopq
		)
	}
}

@Composable
private fun SteerChoice(
	title: String,
	options: List<Pair<String, String>>,
	current: String?,
	busy: Boolean,
	onPick: (String) -> Unit
) {
	Column(modifier = Modifier.padding(vertical = 4.dp)) {
		Text(
			title,
			style = MaterialTheme.typography.bodyMedium
		)
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.horizontalScroll(rememberScrollState()),
			horizontalArrangement = Arrangement.spacedBy(8.dp)
		) {
			options.forEach { (value, label) ->
				FilterChip(
					selected = current == value,
					onClick = { if (!busy) onPick(value) },
					label = { Text(label) }
				)
			}
		}
	}
}

@Composable
private fun SteerDiagnosticsCard(
	state: UiState<SteerDiagnostics>,
	busy: Boolean,
	onRefresh: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			SectionTitle("Диагностика Steer", modifier = Modifier.weight(1f))
			TextButton(onClick = onRefresh, enabled = !busy) {
				Text("Обновить")
			}
		}
		when (state) {
			UiState.Idle, UiState.Loading -> {
				Row(verticalAlignment = Alignment.CenterVertically) {
					CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
					Spacer(Modifier.width(8.dp))
					Text("Загрузка…", style = MaterialTheme.typography.bodySmall)
				}
			}
			is UiState.Error -> {
				Text(
					state.message,
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.error
				)
			}
			is UiState.Data -> {
				val data = state.value
				if (data.groups.isEmpty()) {
					Text(
						"Нет данных диагностики",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
				data.groups.forEach { group ->
					SteerDiagGroup(group)
				}
				if (data.human.isNotEmpty()) {
					Spacer(Modifier.size(6.dp))
					Text(
						"Итог",
						style = MaterialTheme.typography.bodyMedium
					)
					data.human.forEach { line ->
						Text(
							line,
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}
			}
		}
	}
}

@Composable
private fun SteerDiagGroup(group: SteerCheckGroup) {
	Spacer(Modifier.size(8.dp))
	Text(group.title, style = MaterialTheme.typography.bodyMedium)
	Spacer(Modifier.size(4.dp))
	group.checks.forEach { check ->
		SteerCheckRow(check)
	}
}

@Composable
private fun SteerCheckRow(check: SteerCheck) {
	val color = when (check.level.lowercase()) {
		"ok" -> Color(0xFF4CAF50)
		"warn", "warning" -> Color(0xFFFFA000)
		"bad", "error", "fail" -> Color(0xFFE53935)
		else -> MaterialTheme.colorScheme.outline
	}
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(vertical = 4.dp),
		verticalAlignment = Alignment.Top
	) {
		Box(
			modifier = Modifier
				.padding(top = 5.dp)
				.size(10.dp)
				.clip(CircleShape)
				.background(color)
		)
		Spacer(Modifier.width(8.dp))
		Column(modifier = Modifier.weight(1f)) {
			Text(check.what, style = MaterialTheme.typography.bodySmall)
			val detail = listOfNotNull(check.why?.takeIf { it.isNotBlank() }, check.tip?.takeIf { it.isNotBlank() })
				.joinToString(" · ")
			if (detail.isNotBlank()) {
				Text(
					detail,
					style = MaterialTheme.typography.labelSmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}
	}
}

@Composable
private fun SteerDevicesCard(
	state: UiState<SteerDevices>,
	busy: Boolean,
	onRefresh: () -> Unit,
	onSave: (List<String>) -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			SectionTitle("Сети и устройства", modifier = Modifier.weight(1f))
			TextButton(onClick = onRefresh, enabled = !busy) {
				Text("Обновить")
			}
		}
		when (state) {
			UiState.Idle, UiState.Loading -> {
				Row(verticalAlignment = Alignment.CenterVertically) {
					CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
					Spacer(Modifier.width(8.dp))
					Text("Загрузка…", style = MaterialTheme.typography.bodySmall)
				}
			}
			is UiState.Error -> {
				Text(
					state.message,
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.error
				)
			}
			is UiState.Data -> {
				val data = state.value
				if (data.items.isEmpty()) {
					Text(
						"Устройства не найдены",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				} else {
					Text(
						"Максимум: ${data.max}",
						style = MaterialTheme.typography.bodySmall,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
					Spacer(Modifier.size(4.dp))
					data.items.forEach { item ->
						SteerDeviceRow(
							item = item,
							busy = busy,
							onToggle = { enabled ->
								val selected = data.items.mapNotNull { dev ->
									val on = if (dev.dev == item.dev) enabled else dev.on
									if (on && !dev.auto) dev.dev else null
								}
								onSave(selected)
							}
						)
					}
				}
			}
		}
	}
}

@Composable
private fun SteerDeviceRow(
	item: SteerDevice,
	busy: Boolean,
	onToggle: (Boolean) -> Unit
) {
	Row(
		modifier = Modifier
			.fillMaxWidth()
			.padding(vertical = 6.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		Column(modifier = Modifier.weight(1f)) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text(
					item.label.ifBlank { item.dev },
					style = MaterialTheme.typography.bodyMedium
				)
				if (item.wan) {
					Spacer(Modifier.width(6.dp))
					Text(
						"WAN",
						style = MaterialTheme.typography.labelSmall,
						color = MaterialTheme.colorScheme.tertiary
					)
				}
				if (item.auto) {
					Spacer(Modifier.width(6.dp))
					Text(
						"домашняя",
						style = MaterialTheme.typography.labelSmall,
						color = MaterialTheme.colorScheme.primary
					)
				}
			}
			val meta = listOfNotNull(
				item.dev.takeIf { it.isNotBlank() && it != item.label },
				item.net?.takeIf { it.isNotBlank() },
				item.zone?.takeIf { it.isNotBlank() }
			).joinToString(" · ")
			if (meta.isNotBlank()) {
				Text(
					meta,
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}
		KokaSwitch(
			checked = item.on || item.auto,
			onCheckedChange = { if (!busy && !item.auto) onToggle(it) },
			enabled = !busy && !item.auto
		)
	}
}

package io.github.moseszz007.kokaremote.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDownload
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Thermostat
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.moseszz007.kokaremote.data.ClientInfo
import io.github.moseszz007.kokaremote.data.Dashboard
import io.github.moseszz007.kokaremote.data.ServiceInfo
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.ErrorState
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.LabelValue
import io.github.moseszz007.kokaremote.ui.components.LoadingState
import io.github.moseszz007.kokaremote.ui.components.SectionTitle
import io.github.moseszz007.kokaremote.ui.components.StatusPill
import io.github.moseszz007.kokaremote.ui.components.formatBytes
import io.github.moseszz007.kokaremote.ui.components.formatUptime
import io.github.moseszz007.kokaremote.ui.theme.kokaAmber
import io.github.moseszz007.kokaremote.ui.theme.kokaGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DashboardScreen(
	vm: MainViewModel,
	onOpenWeb: () -> Unit,
	onOpenServices: () -> Unit,
	onOpenDhcp: () -> Unit,
	onLogin: () -> Unit
) {
	val state by vm.dashboard.collectAsStateWithLifecycle()
	val servicesState by vm.services.collectAsStateWithLifecycle()
	val clientsState by vm.clients.collectAsStateWithLifecycle()
	val refreshSeconds by vm.refreshSeconds.collectAsStateWithLifecycle()

	var confirmReboot by remember { mutableStateOf(false) }
	var confirmUpdate by remember { mutableStateOf(false) }
	var showClients by remember { mutableStateOf(false) }

	LaunchedEffect(Unit) {
		if (vm.services.value is UiState.Idle) vm.refreshServices()
	}

	LaunchedEffect(refreshSeconds) {
		while (isActive) {
			delay(refreshSeconds * 1000L)
			if (vm.dashboard.value !is UiState.Loading) vm.refreshDashboard(silent = true)
		}
	}

	val backupLauncher = rememberLauncherForActivityResult(
		ActivityResultContracts.CreateDocument("application/gzip")
	) { uri ->
		if (uri != null) vm.backup(uri)
	}

	val services = when (val s = servicesState) {
		is UiState.Data -> (s.value as? List<ServiceInfo>) ?: emptyList()
		else -> emptyList()
	}

	when (val s = state) {
		UiState.Idle, UiState.Loading -> LoadingState()

		is UiState.Error -> Column(
			modifier = Modifier
				.fillMaxSize()
				.padding(16.dp),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.Center
		) {
			ErrorState(s.message, onRetry = { vm.refreshDashboard() })
			if (vm.needsLogin()) {
				Button(onClick = onLogin) { Text("Войти заново") }
			}
		}

		is UiState.Data -> DashboardContent(
			data = s.value,
			services = services,
			refreshSeconds = refreshSeconds,
			onReboot = { confirmReboot = true },
			onBackup = { backupLauncher.launch("wrt-remote-backup.tar.gz") },
			onUpdate = { confirmUpdate = true },
			onOpenWeb = onOpenWeb,
			onOpenServices = onOpenServices,
			onOpenClients = {
				vm.refreshClients()
				showClients = true
			}
		)
	}

	if (confirmReboot) {
		ConfirmDialog(
			title = "Перезагрузить роутер?",
			text = "Соединение прервётся на 40–90 секунд. Интернет и Wi-Fi отключатся.",
			confirmLabel = "Перезагрузить",
			danger = true,
			onConfirm = { vm.reboot() },
			onDismiss = { confirmReboot = false }
		)
	}

	if (confirmUpdate) {
		ConfirmDialog(
			title = "Обновить списки и правила?",
			text = "Будет выполнена команда обновления на роутере. Это может занять до минуты.",
			confirmLabel = "Обновить",
			onConfirm = { vm.updateLists() },
			onDismiss = { confirmUpdate = false }
		)
	}

	if (showClients) {
		ClientsDialog(
			state = clientsState,
			onRetry = { vm.refreshClients() },
			onWake = { vm.wakeClient(it) },
			onOpenDhcp = {
				showClients = false
				onOpenDhcp()
			},
			onDismiss = { showClients = false }
		)
	}
}

@Composable
private fun DashboardContent(
	data: Dashboard,
	services: List<ServiceInfo>,
	refreshSeconds: Int,
	onReboot: () -> Unit,
	onBackup: () -> Unit,
	onUpdate: () -> Unit,
	onOpenWeb: () -> Unit,
	onOpenServices: () -> Unit,
	onOpenClients: () -> Unit
) {
	var now by remember { mutableStateOf(System.currentTimeMillis()) }
	LaunchedEffect(Unit) {
		while (isActive) {
			delay(1_000)
			now = System.currentTimeMillis()
		}
	}
	val liveUptime = data.uptime + ((now - data.updatedAt).coerceAtLeast(0) / 1000)

	Column(
		modifier = Modifier
			.fillMaxSize()
			.verticalScroll(rememberScrollState())
			.padding(16.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp)
	) {
		HeroCard(data, liveUptime)

		Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
			MetricTile(
				label = "Нагрузка ЦП",
				value = "${data.cpuPercent}%",
				icon = Icons.Outlined.Speed,
				tint = MaterialTheme.colorScheme.primary,
				modifier = Modifier.weight(1f)
			)
			MetricTile(
				label = "Память",
				value = "%.0f%%".format(Locale.US, data.memUsedRatio * 100),
				icon = Icons.Outlined.Memory,
				tint = MaterialTheme.colorScheme.tertiary,
				modifier = Modifier.weight(1f)
			)
		}

		Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
			MetricTile(
				label = "Температура",
				value = data.temperature?.let { "%.1f°".format(Locale.US, it) } ?: "—",
				icon = Icons.Outlined.Thermostat,
				tint = kokaAmber(),
				modifier = Modifier.weight(1f)
			)
			MetricTile(
				label = "Клиенты",
				value = data.clients?.toString() ?: "—",
				icon = Icons.Outlined.Devices,
				tint = kokaGreen(),
				modifier = Modifier.weight(1f),
				onClick = onOpenClients
			)
		}

		KokaCard {
			SectionTitle("Интернет")
			Spacer(Modifier.height(8.dp))
			Row(verticalAlignment = Alignment.CenterVertically) {
				Text("WAN", style = MaterialTheme.typography.titleMedium)
				Spacer(Modifier.width(8.dp))
				StatusPill(online = data.wanUp)
			}
			Spacer(Modifier.height(6.dp))
			LabelValue("IP-адрес", data.wanIp ?: "—")
			LabelValue("Протокол", data.wanProto ?: "—")
			LabelValue("LAN IP", data.lanIp ?: "—")
			LabelValue("Устройство", data.wanDevice ?: "—")
			LabelValue("Шлюз", data.gateway ?: "—")
			if (data.dns.isNotEmpty()) {
				LabelValue("DNS", data.dns.joinToString(", "))
			}
		}

		KokaCard {
			Row(verticalAlignment = Alignment.CenterVertically) {
				SectionTitle("Трафик", modifier = Modifier.weight(1f))
				Icon(
					Icons.Outlined.SwapVert,
					contentDescription = null,
					tint = MaterialTheme.colorScheme.secondary,
					modifier = Modifier.size(18.dp)
				)
			}
			Spacer(Modifier.height(8.dp))
			LabelValue("Приём", "${formatRate(data.rxSpeed)} · ${formatBytes(data.rxBytes)}")
			LabelValue("Передача", "${formatRate(data.txSpeed)} · ${formatBytes(data.txBytes)}")
			Text(
				"Скорость считается между обновлениями дашборда. Всего — с момента загрузки роутера.",
				style = MaterialTheme.typography.labelSmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
		}

		KokaCard {
			Row(verticalAlignment = Alignment.CenterVertically) {
				SectionTitle("Система", modifier = Modifier.weight(1f))
				Icon(
					Icons.Outlined.Info,
					contentDescription = null,
					tint = MaterialTheme.colorScheme.primary,
					modifier = Modifier.size(18.dp)
				)
			}
			Spacer(Modifier.height(6.dp))
			LabelValue("OpenWrt", data.openWrtRelease ?: "—")
			LabelValue("Ядро", data.kernel ?: "—")
			LabelValue("Архитектура", data.architecture ?: "—")
			LabelValue("CPU", data.cpuModel ?: "—")
			LabelValue("Ядер ЦП", data.cpuCores.toString())
			LabelValue(
				"Load 1/5/15",
				"%.2f / %.2f / %.2f".format(Locale.US, data.load1, data.load5, data.load15)
			)
		}

		if (services.isNotEmpty()) {
			KokaCard {
				Row(verticalAlignment = Alignment.CenterVertically) {
					SectionTitle("Службы", modifier = Modifier.weight(1f))
					TextButton(onClick = onOpenServices) { Text("Все") }
				}
				Spacer(Modifier.height(4.dp))
				val runningCount = services.count { it.running }
				Text(
					"$runningCount работают · ${services.size - runningCount} остановлены",
					style = MaterialTheme.typography.labelSmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				Spacer(Modifier.height(4.dp))
				services.take(6).forEach { service ->
					Row(
						modifier = Modifier
							.fillMaxWidth()
							.padding(vertical = 4.dp),
						verticalAlignment = Alignment.CenterVertically
					) {
						Box(
							modifier = Modifier
								.size(8.dp)
								.background(
									if (service.running) kokaGreen() else MaterialTheme.colorScheme.error,
									CircleShape
								)
						)
						Spacer(Modifier.width(8.dp))
						Text(
							service.name,
							style = MaterialTheme.typography.bodyMedium,
							modifier = Modifier.weight(1f),
							maxLines = 1,
							overflow = TextOverflow.Ellipsis
						)
						Text(
							if (service.running) "работает" else "остановлена",
							style = MaterialTheme.typography.labelSmall,
							color = if (service.running) kokaGreen() else MaterialTheme.colorScheme.onSurfaceVariant,
							maxLines = 1
						)
					}
				}
			}
		}

		KokaCard {
			SectionTitle("Быстрые действия")
			Spacer(Modifier.height(10.dp))
			Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
				ActionTile("Все настройки", Icons.Outlined.Language, MaterialTheme.colorScheme.primary, Modifier.weight(1f), onOpenWeb)
				ActionTile("Бэкап", Icons.Outlined.CloudDownload, MaterialTheme.colorScheme.secondary, Modifier.weight(1f), onBackup)
			}
			Spacer(Modifier.height(10.dp))
			Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
				ActionTile("Обновить списки", Icons.Outlined.Sync, kokaAmber(), Modifier.weight(1f), onUpdate)
				ActionTile("Перезагрузка", Icons.Outlined.PowerSettingsNew, MaterialTheme.colorScheme.error, Modifier.weight(1f), onReboot)
			}
		}

		Text(
			"Обновлено " + SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(data.updatedAt)) +
				" · автообновление $refreshSeconds с",
			style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
			color = MaterialTheme.colorScheme.onSurfaceVariant,
			modifier = Modifier.fillMaxWidth(),
			textAlign = androidx.compose.ui.text.style.TextAlign.Center
		)
	}
}

@Composable
private fun ClientsDialog(
	state: UiState<List<ClientInfo>>,
	onRetry: () -> Unit,
	onWake: (String) -> Unit,
	onOpenDhcp: () -> Unit,
	onDismiss: () -> Unit
) {
	var query by remember { mutableStateOf("") }

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text("Клиенты сети") },
		text = {
			when (state) {
				UiState.Idle, UiState.Loading -> Box(
					modifier = Modifier
						.fillMaxWidth()
						.height(120.dp),
					contentAlignment = Alignment.Center
				) {
					CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
				}

				is UiState.Error -> Column {
					Text(
						state.message,
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.error
					)
					Spacer(Modifier.height(8.dp))
					TextButton(onClick = onRetry) { Text("Повторить") }
				}

				is UiState.Data -> {
					val filtered = state.value.filter { client ->
						query.isBlank() ||
							client.ip.contains(query, ignoreCase = true) ||
							client.mac.contains(query, ignoreCase = true) ||
							client.hostname?.contains(query, ignoreCase = true) == true
					}
					if (state.value.isEmpty()) {
						Text("Активных клиентов не найдено", style = MaterialTheme.typography.bodyMedium)
					} else {
						Column {
							OutlinedTextField(
								value = query,
								onValueChange = { query = it },
								label = { Text("Поиск по имени, IP или MAC") },
								singleLine = true,
								modifier = Modifier.fillMaxWidth()
							)
							Spacer(Modifier.height(6.dp))
							Text(
								"Найдено ${filtered.size} из ${state.value.size}",
								style = MaterialTheme.typography.labelSmall,
								color = MaterialTheme.colorScheme.onSurfaceVariant
							)
							Spacer(Modifier.height(8.dp))
							if (filtered.isEmpty()) {
								Text(
									"Ничего не найдено",
									style = MaterialTheme.typography.bodyMedium,
									color = MaterialTheme.colorScheme.onSurfaceVariant
								)
							} else {
								LazyColumn(
									modifier = Modifier.heightIn(max = 340.dp),
									verticalArrangement = Arrangement.spacedBy(10.dp)
								) {
									items(filtered, key = { it.mac }) { client ->
										ClientRow(client = client, onWake = onWake)
									}
								}
							}
						}
					}
				}
			}
		},
		confirmButton = {
			TextButton(onClick = onDismiss) { Text("Закрыть") }
		},
		dismissButton = {
			TextButton(onClick = onOpenDhcp) { Text("Резервы IP") }
		}
	)
}

@Composable
private fun ClientRow(client: ClientInfo, onWake: (String) -> Unit) {
	val macClean = client.mac.replace(":", "").replace("-", "").replace(".", "").trim()
	val canWake = macClean.length == 12 && macClean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

	Row(verticalAlignment = Alignment.CenterVertically) {
		Box(
			modifier = Modifier
				.size(34.dp)
				.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f), CircleShape),
			contentAlignment = Alignment.Center
		) {
			Icon(
				Icons.Outlined.Devices,
				contentDescription = null,
				tint = MaterialTheme.colorScheme.primary,
				modifier = Modifier.size(18.dp)
			)
		}
		Spacer(Modifier.width(10.dp))
		Column(modifier = Modifier.weight(1f)) {
			Text(
				client.hostname ?: "Неизвестное устройство",
				style = MaterialTheme.typography.bodyMedium,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis
			)
			Text(
				client.ip,
				style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				maxLines = 1
			)
			Text(
				client.mac,
				style = MaterialTheme.typography.labelSmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				maxLines = 1
			)
		}
		if (canWake) {
			IconButton(onClick = { onWake(client.mac) }) {
				Icon(
					Icons.Outlined.PowerSettingsNew,
					contentDescription = "Разбудить по WoL",
					tint = MaterialTheme.colorScheme.primary
				)
			}
		}
	}
}

@Composable
private fun HeroCard(data: Dashboard, liveUptime: Long) {
	val gradient = Brush.linearGradient(
		listOf(
			Color(0xFF1B2F55),
			Color(0xFF163B4A),
			Color(0xFF121B2E)
		)
	)

	val shine = rememberInfiniteTransition(label = "hero-shine")
	val shimmer by shine.animateFloat(
		initialValue = 0f,
		targetValue = 1f,
		animationSpec = infiniteRepeatable(
			animation = tween(8000, easing = LinearEasing),
			repeatMode = RepeatMode.Restart
		),
		label = "shine"
	)

	Box(
		modifier = Modifier
			.fillMaxWidth()
			.clip(RoundedCornerShape(24.dp))
			.background(gradient)
	) {
		Canvas(Modifier.matchParentSize()) {
			val band = size.width * 0.40f
			val x = -band + (size.width + band * 2f) * shimmer
			drawRect(
				brush = Brush.linearGradient(
					colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.05f), Color.Transparent),
					start = Offset(x - band, 0f),
					end = Offset(x + band, size.height)
				)
			)
		}

		Column(modifier = Modifier.padding(20.dp)) {
			Row(verticalAlignment = Alignment.CenterVertically) {
				Box(
					modifier = Modifier
						.size(54.dp)
						.clip(RoundedCornerShape(16.dp))
						.background(Color.White.copy(alpha = 0.10f)),
					contentAlignment = Alignment.Center
				) {
					KokaRouterMark(modifier = Modifier.size(38.dp))
				}

				Spacer(Modifier.width(12.dp))

				Column(modifier = Modifier.weight(1f)) {
					Text(
						text = data.hostname,
						style = MaterialTheme.typography.headlineSmall,
						color = Color.White,
						maxLines = 1,
						overflow = TextOverflow.Ellipsis
					)
					Text(
						text = data.model ?: "OpenWrt",
						style = MaterialTheme.typography.bodySmall,
						color = Color.White.copy(alpha = 0.66f),
						maxLines = 1,
						overflow = TextOverflow.Ellipsis
					)
				}

				Spacer(Modifier.width(8.dp))
				StatusPill(online = data.wanUp)
			}

			Spacer(Modifier.height(18.dp))

			Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
				HeroStat("Аптайм", formatUptime(liveUptime), Modifier.weight(1f))
				HeroStat("Темп.", data.temperature?.let { "%.1f °C".format(Locale.US, it) } ?: "—", Modifier.weight(1f))
				HeroStat("Сеть", if (data.wanUp) "онлайн" else "нет", Modifier.weight(1f))
			}
		}
	}
}

@Composable
private fun HeroStat(label: String, value: String, modifier: Modifier = Modifier) {
	Column(modifier = modifier) {
		Text(
			label.uppercase(),
			style = MaterialTheme.typography.labelSmall,
			color = Color.White.copy(alpha = 0.55f),
			maxLines = 1
		)
		Text(
			value,
			style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
			color = Color.White,
			maxLines = 1,
			overflow = TextOverflow.Ellipsis
		)
	}
}

@Composable
private fun KokaRouterMark(modifier: Modifier = Modifier) {
	val transition = rememberInfiniteTransition(label = "wrt-signal")
	val phase by transition.animateFloat(
		initialValue = 0f,
		targetValue = 1f,
		animationSpec = infiniteRepeatable(
			animation = tween(4200, easing = LinearEasing),
			repeatMode = RepeatMode.Restart
		),
		label = "phase"
	)

	Canvas(modifier) {
		val w = size.width
		val h = size.height
		val cx = w / 2f
		val arcCenterY = h * 0.56f
		val gradient = Brush.verticalGradient(
			listOf(Color(0xFF7FE7FF), Color(0xFF9AB8FF), Color(0xFFC9A7FF))
		)

		for (i in 0..2) {
			val radius = w * (0.16f + i * 0.13f)
			val local = (phase + i * 0.18f) % 1f
			val breathe = 0.5f - 0.5f * kotlin.math.cos(local * 2.0 * Math.PI).toFloat()
			val alpha = 0.32f + 0.50f * breathe

			drawArc(
				brush = gradient,
				alpha = alpha,
				startAngle = 205f,
				sweepAngle = 130f,
				useCenter = false,
				topLeft = Offset(cx - radius, arcCenterY - radius),
				size = Size(radius * 2f, radius * 2f),
				style = Stroke(
					width = (2.4f - i * 0.35f).dp.toPx(),
					cap = StrokeCap.Round
				)
			)
		}

		// «Пакеты», бегущие по внешней дуге (плавно растворяются на концах).
		val outerRadius = w * 0.42f
		for (p in 0..1) {
			val local = (phase + p * 0.5f) % 1f
			val angle = 205f + 130f * local
			val rad = Math.toRadians(angle.toDouble())
			val px = cx + outerRadius * kotlin.math.cos(rad).toFloat()
			val py = arcCenterY + outerRadius * kotlin.math.sin(rad).toFloat()
			val fade = kotlin.math.sin(local * Math.PI).toFloat()
			drawCircle(
				color = Color(0xFFBFF4FF).copy(alpha = 0.55f * fade),
				radius = 1.4.dp.toPx(),
				center = Offset(px, py)
			)
		}

		val pulse = 0.5f - 0.5f * kotlin.math.cos(phase * 2.0 * Math.PI).toFloat()
		drawCircle(
			color = Color(0xFF9FE8FF).copy(alpha = 0.30f + 0.30f * pulse),
			radius = 4.2.dp.toPx(),
			center = Offset(cx, arcCenterY)
		)
		drawCircle(
			color = Color.White.copy(alpha = 0.9f),
			radius = 2.dp.toPx(),
			center = Offset(cx, arcCenterY)
		)

		val baseY = h * 0.78f
		drawRoundRect(
			brush = gradient,
			topLeft = Offset(w * 0.26f, baseY),
			size = Size(w * 0.48f, h * 0.10f),
			cornerRadius = CornerRadius(h * 0.03f),
			style = Stroke(width = 2.dp.toPx())
		)
		drawCircle(
			color = Color(0xFF7FE7FF),
			radius = 1.8.dp.toPx(),
			center = Offset(w * 0.37f, baseY + h * 0.05f)
		)
	}
}

@Composable
private fun MetricTile(
	label: String,
	value: String,
	icon: ImageVector,
	tint: Color,
	modifier: Modifier = Modifier,
	onClick: (() -> Unit)? = null
) {
	val clickable = if (onClick != null) Modifier.clickable { onClick() } else Modifier
	Column(
		modifier = modifier
			.clip(RoundedCornerShape(18.dp))
			.background(tint.copy(alpha = 0.13f))
			.then(clickable)
			.padding(14.dp)
	) {
		Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
		Spacer(Modifier.height(8.dp))
		Row(verticalAlignment = Alignment.CenterVertically) {
			Text(
				label.uppercase(),
				style = MaterialTheme.typography.labelSmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				maxLines = 1,
				overflow = TextOverflow.Ellipsis,
				modifier = Modifier.weight(1f)
			)
			if (onClick != null) {
				Icon(
					Icons.Outlined.ChevronRight,
					contentDescription = null,
					tint = tint,
					modifier = Modifier.size(14.dp)
				)
			}
		}
		Text(
			value,
			style = MaterialTheme.typography.titleLarge.copy(
				fontFamily = FontFamily.Monospace,
				fontWeight = FontWeight.Bold
			),
			maxLines = 1,
			overflow = TextOverflow.Ellipsis
		)
	}
}

@Composable
private fun ActionTile(
	title: String,
	icon: ImageVector,
	tint: Color,
	modifier: Modifier = Modifier,
	onClick: () -> Unit
) {
	Row(
		modifier = modifier
			.clip(RoundedCornerShape(16.dp))
			.background(tint.copy(alpha = 0.12f))
			.clickable { onClick() }
			.padding(14.dp),
		verticalAlignment = Alignment.CenterVertically
	) {
		Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
		Spacer(Modifier.width(8.dp))
		Text(
			title,
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurface,
			modifier = Modifier.weight(1f),
			maxLines = 2,
			overflow = TextOverflow.Ellipsis
		)
	}
}

private fun formatRate(bytesPerSecond: Long): String {
	if (bytesPerSecond <= 0) return "0 Б/с"
	val units = listOf("Б/с", "КБ/с", "МБ/с", "ГБ/с")
	var value = bytesPerSecond.toDouble()
	var index = 0
	while (value >= 1024 && index < units.lastIndex) {
		value /= 1024
		index++
	}
	return if (index == 0) "${bytesPerSecond} ${units[index]}"
	else "%.1f %s".format(Locale.US, value, units[index])
}


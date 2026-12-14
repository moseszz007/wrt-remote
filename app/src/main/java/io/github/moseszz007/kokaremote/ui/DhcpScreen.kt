package io.github.moseszz007.kokaremote.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.moseszz007.kokaremote.data.DhcpLease
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.EmptyState
import io.github.moseszz007.kokaremote.ui.components.ErrorState
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.LabelValue
import io.github.moseszz007.kokaremote.ui.components.LoadingState
import io.github.moseszz007.kokaremote.ui.components.SectionTitle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DhcpScreen(vm: MainViewModel, onBack: () -> Unit) {
	val state by vm.dhcp.collectAsStateWithLifecycle()
	var edit by remember { mutableStateOf<DhcpLease?>(null) }
	var adding by remember { mutableStateOf(false) }
	var removing by remember { mutableStateOf<DhcpLease?>(null) }

	LaunchedEffect(Unit) {
		if (vm.dhcp.value is UiState.Idle) vm.refreshDhcp()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("DHCP и резервы") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				},
				actions = {
					IconButton(onClick = { vm.refreshDhcp() }) {
						Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
					}
					IconButton(onClick = { adding = true }) {
						Icon(Icons.Outlined.Add, contentDescription = "Добавить резерв")
					}
				}
			)
		}
	) { padding ->
		when (val s = state) {
			UiState.Idle, UiState.Loading -> LoadingState(Modifier.padding(padding))

			is UiState.Error -> ErrorState(
				message = s.message,
				onRetry = { vm.refreshDhcp() },
				modifier = Modifier.padding(padding)
			)

			is UiState.Data -> {
				LazyColumn(
					modifier = Modifier
						.padding(padding)
						.fillMaxSize(),
					contentPadding = PaddingValues(16.dp),
					verticalArrangement = Arrangement.spacedBy(10.dp)
				) {
					item {
						Text(
							"Активные аренды из dnsmasq и постоянные резервы из UCI. " +
								"Резерв закрепляет IP за MAC-адресом.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}

					if (s.value.isEmpty()) {
						item {
							EmptyState(
								"Клиентов нет",
								"Нет активных аренд и статических резервов"
							)
						}
					} else {
						items(s.value, key = { it.mac.lowercase() }) { lease ->
							LeaseCard(
								lease = lease,
								onReserve = { edit = lease },
								onRemove = { removing = lease },
								onWake = { vm.wakeClient(it) }
							)
						}
					}

					item {
						Text(
							"После изменения резервов dnsmasq перезапускается — " +
								"активные клиенты на несколько секунд могут потерять DNS.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}
			}
		}
	}

	edit?.let { lease ->
		ReserveDialog(
			initial = lease,
			onSave = { mac, ip, name ->
				vm.addDhcpReservation(mac, ip, name)
				edit = null
			},
			onDismiss = { edit = null }
		)
	}

	if (adding) {
		ReserveDialog(
			initial = null,
			onSave = { mac, ip, name ->
				vm.addDhcpReservation(mac, ip, name)
				adding = false
			},
			onDismiss = { adding = false }
		)
	}

	removing?.let { lease ->
		ConfirmDialog(
			title = "Снять резерв?",
			text = "IP ${lease.ip} перестанет быть закреплён за ${lease.mac}. " +
				"Роутер снова сможет выдать этот адрес другому устройству.",
			confirmLabel = "Снять",
			danger = true,
			onConfirm = { vm.deleteDhcpReservation(lease.section, lease.ip) },
			onDismiss = { removing = null }
		)
	}
}

@Composable
private fun LeaseCard(
	lease: DhcpLease,
	onReserve: () -> Unit,
	onRemove: () -> Unit,
	onWake: (String) -> Unit
) {
	val canWake = !lease.isStatic && isValidWakeMac(lease.mac)

	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Icon(
				Icons.Outlined.Devices,
				contentDescription = null,
				tint = MaterialTheme.colorScheme.primary
			)
			Spacer(Modifier.width(10.dp))
			Column(modifier = Modifier.weight(1f)) {
				Text(
					lease.hostname ?: lease.reservationName ?: lease.mac,
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				Text(
					lease.ip,
					style = MaterialTheme.typography.bodySmall.copy(
						fontFamily = FontFamily.Monospace,
						fontWeight = FontWeight.SemiBold
					),
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			if (canWake) {
				IconButton(onClick = { onWake(lease.mac) }, modifier = Modifier.size(32.dp)) {
					Icon(
						Icons.Outlined.PowerSettingsNew,
						contentDescription = "Разбудить по WoL",
						tint = MaterialTheme.colorScheme.primary,
						modifier = Modifier.size(18.dp)
					)
				}
				Spacer(Modifier.width(4.dp))
			}
			Text(
				if (lease.isStatic) "резерв" else "аренда",
				style = MaterialTheme.typography.labelSmall,
				color = if (lease.isStatic) MaterialTheme.colorScheme.primary
				else MaterialTheme.colorScheme.onSurfaceVariant
			)
		}

		Spacer(Modifier.height(8.dp))
		LabelValue("MAC", lease.mac)
		if (lease.isStatic) {
			LabelValue("Тип", "постоянный резерв")
		} else if (lease.expires != null) {
			LabelValue("Осталось", formatLeaseTime(lease.expires))
		}
		if (!lease.hostname.isNullOrBlank() && lease.hostname != lease.reservationName) {
			LabelValue("Имя", lease.hostname)
		}

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			if (lease.isStatic && lease.section != null) {
				TextButton(onClick = onRemove) { Text("Снять резерв") }
			} else {
				TextButton(onClick = onReserve) { Text("Закрепить IP") }
			}
		}
	}
}

@Composable
private fun ReserveDialog(
	initial: DhcpLease?,
	onSave: (String, String, String?) -> Unit,
	onDismiss: () -> Unit
) {
	var mac by remember(initial) { mutableStateOf(initial?.mac ?: "") }
	var ip by remember(initial) { mutableStateOf(initial?.ip ?: "") }
	var name by remember(initial) { mutableStateOf(initial?.hostname ?: "") }

	val valid = mac.contains(":") && Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(ip.trim())

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(if (initial == null) "Новый резерв" else "Закрепить IP") },
		text = {
			Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
				OutlinedTextField(
					value = mac,
					onValueChange = { mac = it.uppercase() },
					label = { Text("MAC-адрес") },
					placeholder = { Text("00:11:22:33:44:55") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = ip,
					onValueChange = { ip = it },
					label = { Text("IP-адрес") },
					placeholder = { Text("192.168.1.100") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = name,
					onValueChange = { name = it },
					label = { Text("Имя (необязательно)") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				Text(
					"Если для MAC уже есть резерв, сначала снимите старый.",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		},
		confirmButton = {
			Button(
				onClick = { onSave(mac.trim(), ip.trim(), name.trim().ifBlank { null }) },
				enabled = valid
			) { Text("Сохранить") }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Отмена") }
		}
	)
}

private fun isValidWakeMac(mac: String): Boolean {
	val clean = mac.replace(":", "").replace("-", "").replace(".", "").trim()
	return clean.length == 12 && clean.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }
}

private fun formatLeaseTime(seconds: Long): String {
	if (seconds <= 0) return "истекла"
	val hours = seconds / 3600
	val minutes = (seconds % 3600) / 60
	return when {
		hours > 0 -> "${hours}ч ${minutes}м"
		minutes > 0 -> "${minutes}м"
		else -> "${seconds}с"
	}
}

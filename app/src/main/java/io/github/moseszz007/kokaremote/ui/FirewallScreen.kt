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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import io.github.moseszz007.kokaremote.data.FirewallRedirect
import io.github.moseszz007.kokaremote.data.FirewallRedirectConfig
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.EmptyState
import io.github.moseszz007.kokaremote.ui.components.ErrorState
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.KokaSwitch
import io.github.moseszz007.kokaremote.ui.components.LabelValue
import io.github.moseszz007.kokaremote.ui.components.LoadingState
import io.github.moseszz007.kokaremote.ui.components.StatusPill

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirewallScreen(vm: MainViewModel, onBack: () -> Unit) {
	val state by vm.firewall.collectAsStateWithLifecycle()
	val busy by vm.firewallBusy.collectAsStateWithLifecycle()
	var edit by remember { mutableStateOf<FirewallRedirect?>(null) }
	var adding by remember { mutableStateOf(false) }
	var removing by remember { mutableStateOf<FirewallRedirect?>(null) }

	LaunchedEffect(Unit) {
		if (vm.firewall.value is UiState.Idle) vm.refreshFirewall()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Проброс портов") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				},
				actions = {
					IconButton(onClick = { vm.refreshFirewall() }) {
						Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
					}
					IconButton(onClick = { adding = true }) {
						Icon(Icons.Outlined.Add, contentDescription = "Добавить")
					}
				}
			)
		}
	) { padding ->
		when (val s = state) {
			UiState.Idle, UiState.Loading -> LoadingState(Modifier.padding(padding))

			is UiState.Error -> ErrorState(
				message = s.message,
				onRetry = { vm.refreshFirewall() },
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
							"Правила DNAT перенаправляют входящие подключения с внешнего порта на устройство в локальной сети.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}

					if (s.value.isEmpty()) {
						item {
							EmptyState(
								"Правил проброса пока нет",
								"Добавьте правило, чтобы открыть доступ к устройству из внешней сети"
							)
						}
					} else {
						items(s.value, key = { it.section }) { rule ->
							RedirectCard(
								rule = rule,
								onEdit = { edit = rule },
								onDelete = { removing = rule }
							)
						}
					}
				}
			}
		}
	}

	if (adding) {
		RedirectDialog(
			initial = null,
			busy = busy,
			onSave = { config ->
				vm.saveFirewallRedirect(config)
				adding = false
			},
			onDismiss = { adding = false }
		)
	}

	edit?.let { rule ->
		RedirectDialog(
			initial = rule,
			busy = busy,
			onSave = { config ->
				vm.saveFirewallRedirect(config)
				edit = null
			},
			onDismiss = { edit = null }
		)
	}

	removing?.let { rule ->
		ConfirmDialog(
			title = "Удалить правило?",
			text = "Правило «${rule.name.ifBlank { rule.section }}» будет удалено. " +
				"Проброс ${rule.srcDport} → ${rule.destIp}:${rule.destPort} перестанет работать.",
			confirmLabel = "Удалить",
			danger = true,
			onConfirm = { vm.deleteFirewallRedirect(rule.section) },
			onDismiss = { removing = null }
		)
	}
}

@Composable
private fun RedirectCard(
	rule: FirewallRedirect,
	onEdit: () -> Unit,
	onDelete: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					rule.name.ifBlank { "Правило ${rule.srcDport}" },
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				Text(
					"${rule.src}:${rule.srcDport} → ${rule.destIp}:${rule.destPort}/${rule.proto}",
					style = MaterialTheme.typography.bodySmall.copy(
						fontFamily = FontFamily.Monospace,
						fontWeight = FontWeight.SemiBold
					),
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			StatusPill(
				online = rule.enabled,
				textOn = "включено",
				textOff = "выключено"
			)
		}

		Spacer(Modifier.height(8.dp))
		LabelValue("Зона источника", rule.src)
		LabelValue("Зона назначения", rule.dest)
		LabelValue("Протокол", rule.proto)

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			TextButton(onClick = onEdit) { Text("Изменить") }
			TextButton(onClick = onDelete) { Text("Удалить") }
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RedirectDialog(
	initial: FirewallRedirect?,
	busy: Boolean,
	onSave: (FirewallRedirectConfig) -> Unit,
	onDismiss: () -> Unit
) {
	var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
	var src by remember(initial) { mutableStateOf(initial?.src ?: "wan") }
	var dest by remember(initial) { mutableStateOf(initial?.dest ?: "lan") }
	var srcDport by remember(initial) { mutableStateOf(initial?.srcDport ?: "") }
	var destIp by remember(initial) { mutableStateOf(initial?.destIp ?: "") }
	var destPort by remember(initial) { mutableStateOf(initial?.destPort ?: "") }
	var proto by remember(initial) { mutableStateOf(initial?.proto?.ifBlank { "tcp udp" } ?: "tcp udp") }
	var enabled by remember(initial) { mutableStateOf(initial?.enabled ?: true) }

	val ipRegex = Regex("""\d{1,3}(\.\d{1,3}){3}""")
	val valid = srcDport.isNotBlank() && destIp.isNotBlank() && destPort.isNotBlank() && ipRegex.matches(destIp.trim())

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(if (initial == null) "Новое правило" else "Изменить правило") },
		text = {
			Column(
				modifier = Modifier.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				OutlinedTextField(
					value = name,
					onValueChange = { name = it },
					label = { Text("Имя") },
					placeholder = { Text("Например, SSH") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = src,
					onValueChange = { src = it },
					label = { Text("Зона источника (src)") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = dest,
					onValueChange = { dest = it },
					label = { Text("Зона назначения (dest)") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = srcDport,
					onValueChange = { srcDport = it },
					label = { Text("Внешний порт (src_dport)") },
					placeholder = { Text("443") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = destIp,
					onValueChange = { destIp = it },
					label = { Text("IP назначения (dest_ip)") },
					placeholder = { Text("192.168.1.100") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = destPort,
					onValueChange = { destPort = it },
					label = { Text("Порт назначения (dest_port)") },
					placeholder = { Text("443") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)

				Text(
					"Протокол",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf("tcp", "udp", "tcp udp").forEach { option ->
						FilterChip(
							selected = proto == option,
							onClick = { proto = option },
							label = { Text(option) }
						)
					}
				}

				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text("Включено", style = MaterialTheme.typography.bodyMedium)
						Text(
							"Отключённое правило остаётся в конфиге, но не работает",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
					Spacer(Modifier.width(8.dp))
					KokaSwitch(checked = enabled, onCheckedChange = { enabled = it })
				}
			}
		},
		confirmButton = {
			Button(
				onClick = {
					onSave(
						FirewallRedirectConfig(
							section = initial?.section,
							name = name.trim(),
							src = src.trim().ifBlank { "wan" },
							dest = dest.trim().ifBlank { "lan" },
							srcDport = srcDport.trim(),
							destIp = destIp.trim(),
							destPort = destPort.trim(),
							proto = proto,
							enabled = enabled
						)
					)
				},
				enabled = valid && !busy
			) { Text("Сохранить") }
		},
		dismissButton = {
			TextButton(onClick = onDismiss) { Text("Отмена") }
		}
	)
}

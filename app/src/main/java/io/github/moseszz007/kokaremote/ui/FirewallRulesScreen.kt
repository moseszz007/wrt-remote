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
import io.github.moseszz007.kokaremote.data.FirewallRule
import io.github.moseszz007.kokaremote.data.FirewallRuleConfig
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
fun FirewallRulesScreen(vm: MainViewModel, onBack: () -> Unit) {
	val state by vm.rules.collectAsStateWithLifecycle()
	val busy by vm.rulesBusy.collectAsStateWithLifecycle()
	var edit by remember { mutableStateOf<FirewallRule?>(null) }
	var adding by remember { mutableStateOf(false) }
	var removing by remember { mutableStateOf<FirewallRule?>(null) }

	LaunchedEffect(Unit) {
		if (vm.rules.value is UiState.Idle) vm.refreshRules()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Правила firewall") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				},
				actions = {
					IconButton(onClick = { vm.refreshRules() }) {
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
				onRetry = { vm.refreshRules() },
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
							"Правила разрешают или запрещают трафик между зонами по протоколу и портам.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}

					if (s.value.isEmpty()) {
						item {
							EmptyState(
								"Правил firewall пока нет",
								"Добавьте правило, чтобы разрешить или запретить трафик"
							)
						}
					} else {
						items(s.value, key = { it.section }) { rule ->
							RuleCard(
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
		RuleDialog(
			initial = null,
			busy = busy,
			onSave = { config ->
				vm.saveFirewallRule(config)
				adding = false
			},
			onDismiss = { adding = false }
		)
	}

	edit?.let { rule ->
		RuleDialog(
			initial = rule,
			busy = busy,
			onSave = { config ->
				vm.saveFirewallRule(config)
				edit = null
			},
			onDismiss = { edit = null }
		)
	}

	removing?.let { rule ->
		ConfirmDialog(
			title = "Удалить правило?",
			text = "Правило «${rule.name.ifBlank { rule.section }}» будет удалено. " +
				"Поведение трафика ${rule.src.ifBlank { "*" }} → ${rule.dest.ifBlank { "*" }} может измениться.",
			confirmLabel = "Удалить",
			danger = true,
			onConfirm = { vm.deleteFirewallRule(rule.section) },
			onDismiss = { removing = null }
		)
	}
}

@Composable
private fun RuleCard(
	rule: FirewallRule,
	onEdit: () -> Unit,
	onDelete: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					rule.name.ifBlank { "Правило" },
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				Text(
					"${rule.src.ifBlank { "*" }} → ${rule.dest.ifBlank { "*" }}",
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
		LabelValue("Источник → назначение", "${rule.src.ifBlank { "*" }} → ${rule.dest.ifBlank { "*" }}")
		LabelValue("Протокол", rule.proto.ifBlank { "any" }.let { if (it == "all") "any" else it })
		LabelValue("Порт источника", rule.srcPort.ifBlank { "любой" })
		LabelValue("Порт назначения", rule.destPort.ifBlank { "любой" })
		LabelValue("Действие", rule.target.ifBlank { "—" })

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			TextButton(onClick = onEdit) { Text("Изменить") }
			TextButton(onClick = onDelete) { Text("Удалить") }
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RuleDialog(
	initial: FirewallRule?,
	busy: Boolean,
	onSave: (FirewallRuleConfig) -> Unit,
	onDismiss: () -> Unit
) {
	var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
	var src by remember(initial) { mutableStateOf(initial?.src ?: "wan") }
	var dest by remember(initial) { mutableStateOf(initial?.dest ?: "lan") }
	var proto by remember(initial) {
		val p = initial?.proto?.ifBlank { "any" } ?: "tcp udp"
		mutableStateOf(if (p == "all") "any" else p)
	}
	var srcPort by remember(initial) { mutableStateOf(initial?.srcPort ?: "") }
	var destPort by remember(initial) { mutableStateOf(initial?.destPort ?: "") }
	var target by remember(initial) { mutableStateOf(initial?.target?.ifBlank { "ACCEPT" } ?: "ACCEPT") }
	var enabled by remember(initial) { mutableStateOf(initial?.enabled ?: true) }

	val valid = isValidPort(srcPort) && isValidPort(destPort)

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
					placeholder = { Text("Например, Allow-SSH") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = src,
					onValueChange = { src = it },
					label = { Text("Источник (src)") },
					placeholder = { Text("wan") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = dest,
					onValueChange = { dest = it },
					label = { Text("Назначение (dest)") },
					placeholder = { Text("lan") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)

				Text(
					"Протокол",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf("tcp", "udp", "tcp udp", "any").forEach { option ->
						FilterChip(
							selected = proto == option,
							onClick = { proto = option },
							label = { Text(option) }
						)
					}
				}

				OutlinedTextField(
					value = srcPort,
					onValueChange = { srcPort = it },
					label = { Text("Порт источника (src_port)") },
					placeholder = { Text("пусто = любой") },
					singleLine = true,
					isError = !isValidPort(srcPort),
					supportingText = if (!isValidPort(srcPort)) {
						{ Text("Порт: 1–65535 или диапазон (например, 1000-2000)") }
					} else null,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = destPort,
					onValueChange = { destPort = it },
					label = { Text("Порт назначения (dest_port)") },
					placeholder = { Text("пусто = любой") },
					singleLine = true,
					isError = !isValidPort(destPort),
					supportingText = if (!isValidPort(destPort)) {
						{ Text("Порт: 1–65535 или диапазон (например, 1000-2000)") }
					} else null,
					modifier = Modifier.fillMaxWidth()
				)

				Text(
					"Действие (target)",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
					listOf("ACCEPT", "REJECT", "DROP").forEach { option ->
						FilterChip(
							selected = target == option,
							onClick = { target = option },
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
						FirewallRuleConfig(
							section = initial?.section,
							name = name.trim(),
							src = src.trim(),
							dest = dest.trim(),
							proto = if (proto == "any") "all" else proto,
							srcPort = srcPort.trim(),
							destPort = destPort.trim(),
							target = target,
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

private fun isValidPort(value: String): Boolean {
	val v = value.trim()
	if (v.isEmpty()) return true
	val range = Regex("""(\d{1,5})-(\d{1,5})""")
	val m = range.matchEntire(v)
	if (m != null) {
		val a = m.groupValues[1].toIntOrNull() ?: return false
		val b = m.groupValues[2].toIntOrNull() ?: return false
		return a in 1..65535 && b in 1..65535 && a <= b
	}
	val single = v.toIntOrNull() ?: return false
	return single in 1..65535
}

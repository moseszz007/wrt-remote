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
import io.github.moseszz007.kokaremote.data.FirewallZone
import io.github.moseszz007.kokaremote.data.FirewallZoneConfig
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.EmptyState
import io.github.moseszz007.kokaremote.ui.components.ErrorState
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.KokaSwitch
import io.github.moseszz007.kokaremote.ui.components.LabelValue
import io.github.moseszz007.kokaremote.ui.components.LoadingState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FirewallZonesScreen(vm: MainViewModel, onBack: () -> Unit) {
	val state by vm.zones.collectAsStateWithLifecycle()
	val busy by vm.zonesBusy.collectAsStateWithLifecycle()
	var edit by remember { mutableStateOf<FirewallZone?>(null) }
	var adding by remember { mutableStateOf(false) }
	var removing by remember { mutableStateOf<FirewallZone?>(null) }

	LaunchedEffect(Unit) {
		if (vm.zones.value is UiState.Idle) vm.refreshZones()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Зоны firewall") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				},
				actions = {
					IconButton(onClick = { vm.refreshZones() }) {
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
				onRetry = { vm.refreshZones() },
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
							"Зоны объединяют сетевые интерфейсы и задают политики входящего, исходящего и транзитного трафика.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}

					if (s.value.isEmpty()) {
						item {
							EmptyState(
								"Зон firewall пока нет",
								"Добавьте зону, чтобы задать политику для группы интерфейсов"
							)
						}
					} else {
						items(s.value, key = { it.section }) { zone ->
							ZoneCard(
								zone = zone,
								onEdit = { edit = zone },
								onDelete = { removing = zone }
							)
						}
					}
				}
			}
		}
	}

	if (adding) {
		ZoneDialog(
			initial = null,
			busy = busy,
			onSave = { config ->
				vm.saveFirewallZone(config)
				adding = false
			},
			onDismiss = { adding = false }
		)
	}

	edit?.let { zone ->
		ZoneDialog(
			initial = zone,
			busy = busy,
			onSave = { config ->
				vm.saveFirewallZone(config)
				edit = null
			},
			onDismiss = { edit = null }
		)
	}

	removing?.let { zone ->
		ConfirmDialog(
			title = "Удалить зону?",
			text = "Зона «${zone.name.ifBlank { zone.section }}» будет удалена. " +
				"Правила и пересылки, ссылающиеся на эту зону, могут перестать работать.",
			confirmLabel = "Удалить",
			danger = true,
			onConfirm = { vm.deleteFirewallZone(zone.section) },
			onDismiss = { removing = null }
		)
	}
}

@Composable
private fun ZoneCard(
	zone: FirewallZone,
	onEdit: () -> Unit,
	onDelete: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					zone.name.ifBlank { zone.section },
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				Text(
					zone.network.joinToString(", ").ifBlank { "—" },
					style = MaterialTheme.typography.bodySmall.copy(
						fontFamily = FontFamily.Monospace,
						fontWeight = FontWeight.SemiBold
					),
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}

		Spacer(Modifier.height(8.dp))
		LabelValue("Сети", zone.network.joinToString(", ").ifBlank { "—" })
		LabelValue("Input", zone.input.ifBlank { "—" })
		LabelValue("Output", zone.output.ifBlank { "—" })
		LabelValue("Forward", zone.forward.ifBlank { "—" })
		LabelValue("Masquerade", if (zone.masq) "включён" else "выключен")
		LabelValue("MSS/MTU fix", if (zone.mtuFix) "включён" else "выключен")

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			TextButton(onClick = onEdit) { Text("Изменить") }
			TextButton(onClick = onDelete) { Text("Удалить") }
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZoneDialog(
	initial: FirewallZone?,
	busy: Boolean,
	onSave: (FirewallZoneConfig) -> Unit,
	onDismiss: () -> Unit
) {
	var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
	var network by remember(initial) { mutableStateOf(initial?.network?.joinToString(" ") ?: "") }
	var input by remember(initial) { mutableStateOf(initial?.input?.ifBlank { "ACCEPT" } ?: "ACCEPT") }
	var output by remember(initial) { mutableStateOf(initial?.output?.ifBlank { "ACCEPT" } ?: "ACCEPT") }
	var forward by remember(initial) { mutableStateOf(initial?.forward?.ifBlank { "REJECT" } ?: "REJECT") }
	var masq by remember(initial) { mutableStateOf(initial?.masq ?: false) }
	var mtuFix by remember(initial) { mutableStateOf(initial?.mtuFix ?: false) }

	val valid = name.isNotBlank()

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(if (initial == null) "Новая зона" else "Изменить зону") },
		text = {
			Column(
				modifier = Modifier.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				OutlinedTextField(
					value = name,
					onValueChange = { name = it },
					label = { Text("Имя") },
					placeholder = { Text("Например, lan") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = network,
					onValueChange = { network = it },
					label = { Text("Сети (через пробел)") },
					placeholder = { Text("lan wan guest") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)

				Text(
					"Input",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				PolicyChips(selected = input, onSelect = { input = it })

				Text(
					"Output",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				PolicyChips(selected = output, onSelect = { output = it })

				Text(
					"Forward",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
				PolicyChips(selected = forward, onSelect = { forward = it })

				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text("Masquerade", style = MaterialTheme.typography.bodyMedium)
						Text(
							"NAT для исходящего трафика зоны",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
					Spacer(Modifier.width(8.dp))
					KokaSwitch(checked = masq, onCheckedChange = { masq = it })
				}

				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text("MSS/MTU fix", style = MaterialTheme.typography.bodyMedium)
						Text(
							"Корректировка MSS для путей с меньшим MTU",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
					Spacer(Modifier.width(8.dp))
					KokaSwitch(checked = mtuFix, onCheckedChange = { mtuFix = it })
				}
			}
		},
		confirmButton = {
			Button(
				onClick = {
					onSave(
						FirewallZoneConfig(
							section = initial?.section,
							name = name.trim(),
							network = network.trim(),
							input = input,
							output = output,
							forward = forward,
							masq = masq,
							mtuFix = mtuFix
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PolicyChips(selected: String, onSelect: (String) -> Unit) {
	Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
		listOf("ACCEPT", "REJECT", "DROP").forEach { option ->
			FilterChip(
				selected = selected == option,
				onClick = { onSelect(option) },
				label = { Text(option) }
			)
		}
	}
}

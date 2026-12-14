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
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.data.ZeroTierNetwork
import io.github.moseszz007.kokaremote.data.ZeroTierNetworkConfig
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.EmptyState
import io.github.moseszz007.kokaremote.ui.components.ErrorState
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.KokaSwitch
import io.github.moseszz007.kokaremote.ui.components.LabelValue
import io.github.moseszz007.kokaremote.ui.components.LoadingState
import io.github.moseszz007.kokaremote.util.Validation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ZeroTierScreen(vm: MainViewModel, onBack: () -> Unit) {
	val state by vm.ztNetworks.collectAsStateWithLifecycle()
	val busy by vm.ztBusy.collectAsStateWithLifecycle()
	var edit by remember { mutableStateOf<ZeroTierNetwork?>(null) }
	var adding by remember { mutableStateOf(false) }
	var removing by remember { mutableStateOf<ZeroTierNetwork?>(null) }

	LaunchedEffect(Unit) {
		if (vm.ztNetworks.value is UiState.Idle) vm.refreshZeroTier()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("ZeroTier") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				},
				actions = {
					IconButton(onClick = { vm.refreshZeroTier() }) {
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
				onRetry = { vm.refreshZeroTier() },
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
							"Сети ZeroTier: join/leave и флаги allow_* для управления маршрутами и DNS.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}

					if (s.value.isEmpty()) {
						item {
							EmptyState(
								"Сетей ZeroTier нет",
								"Добавьте сеть, чтобы подключить роутер к ZeroTier"
							)
						}
					} else {
						items(s.value, key = { it.section }) { net ->
							ZeroTierCard(
								net = net,
								onEdit = { edit = net },
								onDelete = { removing = net }
							)
						}
					}
				}
			}
		}
	}

	if (adding) {
		ZeroTierDialog(
			initial = null,
			busy = busy,
			onSave = { config ->
				vm.saveZeroTierNetwork(config)
				adding = false
			},
			onDismiss = { adding = false }
		)
	}

	edit?.let { net ->
		ZeroTierDialog(
			initial = net,
			busy = busy,
			onSave = { config ->
				vm.saveZeroTierNetwork(config)
				edit = null
			},
			onDismiss = { edit = null }
		)
	}

	removing?.let { net ->
		ConfirmDialog(
			title = "Удалить сеть?",
			text = "Сеть «${net.name.ifBlank { net.id }}» будет удалена из ZeroTier.",
			confirmLabel = "Удалить",
			danger = true,
			onConfirm = { vm.deleteZeroTierNetwork(net.section) },
			onDismiss = { removing = null }
		)
	}
}

@Composable
private fun ZeroTierCard(
	net: ZeroTierNetwork,
	onEdit: () -> Unit,
	onDelete: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					net.name.ifBlank { "Сеть ZeroTier" },
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				Text(
					net.id.ifBlank { "—" },
					style = MaterialTheme.typography.bodySmall.copy(
						fontFamily = FontFamily.Monospace,
						fontWeight = FontWeight.SemiBold
					),
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}

		Spacer(Modifier.height(8.dp))
		LabelValue("allow_managed", if (net.allowManaged) "включён" else "выключен")
		LabelValue("allow_global", if (net.allowGlobal) "включён" else "выключен")
		LabelValue("allow_default", if (net.allowDefault) "включён" else "выключен")
		LabelValue("allow_dns", if (net.allowDns) "включён" else "выключен")

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			TextButton(onClick = onEdit) { Text("Изменить") }
			TextButton(onClick = onDelete) { Text("Удалить") }
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ZeroTierDialog(
	initial: ZeroTierNetwork?,
	busy: Boolean,
	onSave: (ZeroTierNetworkConfig) -> Unit,
	onDismiss: () -> Unit
) {
	var id by remember(initial) { mutableStateOf(initial?.id ?: "") }
	var name by remember(initial) { mutableStateOf(initial?.name ?: "") }
	var allowManaged by remember(initial) { mutableStateOf(initial?.allowManaged ?: false) }
	var allowGlobal by remember(initial) { mutableStateOf(initial?.allowGlobal ?: false) }
	var allowDefault by remember(initial) { mutableStateOf(initial?.allowDefault ?: false) }
	var allowDns by remember(initial) { mutableStateOf(initial?.allowDns ?: false) }

	val idTrimmed = id.trim()
	val valid = Validation.isValidZeroTierId(idTrimmed)

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(if (initial == null) "Новая сеть ZeroTier" else "Изменить сеть ZeroTier") },
		text = {
			Column(
				modifier = Modifier.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				OutlinedTextField(
					value = id,
					onValueChange = { id = it },
					label = { Text("ID сети (16 hex) *") },
					placeholder = { Text("0123456789abcdef") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = name,
					onValueChange = { name = it },
					label = { Text("Имя") },
					placeholder = { Text("Например, домашняя сеть") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)

				AllowSwitch(
					title = "allow_managed",
					subtitle = "Принимать управляемые маршруты сети",
					checked = allowManaged,
					onCheckedChange = { allowManaged = it }
				)
				AllowSwitch(
					title = "allow_global",
					subtitle = "Разрешить глобальные маршруты ZeroTier",
					checked = allowGlobal,
					onCheckedChange = { allowGlobal = it }
				)
				AllowSwitch(
					title = "allow_default",
					subtitle = "Разрешить маршрут по умолчанию",
					checked = allowDefault,
					onCheckedChange = { allowDefault = it }
				)
				AllowSwitch(
					title = "allow_dns",
					subtitle = "Принимать DNS-настройки сети",
					checked = allowDns,
					onCheckedChange = { allowDns = it }
				)
			}
		},
		confirmButton = {
			Button(
				onClick = {
					onSave(
						ZeroTierNetworkConfig(
							section = initial?.section,
							name = name.trim(),
							id = idTrimmed.lowercase(),
							allowManaged = allowManaged,
							allowGlobal = allowGlobal,
							allowDefault = allowDefault,
							allowDns = allowDns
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

@Composable
private fun AllowSwitch(
	title: String,
	subtitle: String,
	checked: Boolean,
	onCheckedChange: (Boolean) -> Unit
) {
	Row(verticalAlignment = Alignment.CenterVertically) {
		Column(modifier = Modifier.weight(1f)) {
			Text(title, style = MaterialTheme.typography.bodyMedium)
			Text(
				subtitle,
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
		}
		Spacer(Modifier.width(8.dp))
		KokaSwitch(checked = checked, onCheckedChange = onCheckedChange)
	}
}

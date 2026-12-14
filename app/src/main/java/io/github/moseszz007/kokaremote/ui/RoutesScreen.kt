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
import io.github.moseszz007.kokaremote.data.NetworkRoute
import io.github.moseszz007.kokaremote.data.NetworkRouteConfig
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
fun RoutesScreen(vm: MainViewModel, onBack: () -> Unit) {
	val state by vm.routes.collectAsStateWithLifecycle()
	val busy by vm.routesBusy.collectAsStateWithLifecycle()
	var edit by remember { mutableStateOf<NetworkRoute?>(null) }
	var adding by remember { mutableStateOf(false) }
	var removing by remember { mutableStateOf<NetworkRoute?>(null) }

	LaunchedEffect(Unit) {
		if (vm.routes.value is UiState.Idle) vm.refreshRoutes()
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Маршруты") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				},
				actions = {
					IconButton(onClick = { vm.refreshRoutes() }) {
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
				onRetry = { vm.refreshRoutes() },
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
							"Статические маршруты network.route задают путь для трафика в определённые сети.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}

					if (s.value.isEmpty()) {
						item {
							EmptyState(
								"Статических маршрутов нет",
								"Добавьте маршрут, чтобы направить трафик через нужный шлюз или интерфейс"
							)
						}
					} else {
						items(s.value, key = { it.section }) { route ->
							RouteCard(
								route = route,
								onEdit = { edit = route },
								onDelete = { removing = route }
							)
						}
					}
				}
			}
		}
	}

	if (adding) {
		RouteDialog(
			initial = null,
			busy = busy,
			onSave = { config ->
				vm.saveNetworkRoute(config)
				adding = false
			},
			onDismiss = { adding = false }
		)
	}

	edit?.let { route ->
		RouteDialog(
			initial = route,
			busy = busy,
			onSave = { config ->
				vm.saveNetworkRoute(config)
				edit = null
			},
			onDismiss = { edit = null }
		)
	}

	removing?.let { route ->
		ConfirmDialog(
			title = "Удалить маршрут?",
			text = "Маршрут «${route.target}/${route.netmask}» через ${route.gateway.ifBlank { route.iface.ifBlank { "—" } }} будет удалён.",
			confirmLabel = "Удалить",
			danger = true,
			onConfirm = { vm.deleteNetworkRoute(route.section) },
			onDismiss = { removing = null }
		)
	}
}

@Composable
private fun RouteCard(
	route: NetworkRoute,
	onEdit: () -> Unit,
	onDelete: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					"${route.target}/${route.netmask}",
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				Text(
					"→ ${route.gateway.ifBlank { "—" }}",
					style = MaterialTheme.typography.bodySmall.copy(
						fontFamily = FontFamily.Monospace,
						fontWeight = FontWeight.SemiBold
					),
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			StatusPill(
				online = route.enabled,
				textOn = "включён",
				textOff = "выключен"
			)
		}

		Spacer(Modifier.height(8.dp))
		LabelValue("Интерфейс", route.iface.ifBlank { "—" })
		LabelValue("Метрика", route.metric.ifBlank { "—" })

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			TextButton(onClick = onEdit) { Text("Изменить") }
			TextButton(onClick = onDelete) { Text("Удалить") }
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RouteDialog(
	initial: NetworkRoute?,
	busy: Boolean,
	onSave: (NetworkRouteConfig) -> Unit,
	onDismiss: () -> Unit
) {
	var target by remember(initial) { mutableStateOf(initial?.target ?: "0.0.0.0") }
	var netmask by remember(initial) { mutableStateOf(initial?.netmask ?: "255.255.255.0") }
	var gateway by remember(initial) { mutableStateOf(initial?.gateway ?: "") }
	var iface by remember(initial) { mutableStateOf(initial?.iface ?: "lan") }
	var metric by remember(initial) { mutableStateOf(initial?.metric ?: "0") }
	var enabled by remember(initial) { mutableStateOf(initial?.enabled ?: true) }

	val ipRegex = Regex("""\d{1,3}(\.\d{1,3}){3}""")
	val valid = ipRegex.matches(target.trim()) &&
		ipRegex.matches(netmask.trim()) &&
		ipRegex.matches(gateway.trim()) &&
		metric.trim().toIntOrNull() != null

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(if (initial == null) "Новый маршрут" else "Изменить маршрут") },
		text = {
			Column(
				modifier = Modifier.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				OutlinedTextField(
					value = target,
					onValueChange = { target = it },
					label = { Text("Цель (target)") },
					placeholder = { Text("0.0.0.0") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = netmask,
					onValueChange = { netmask = it },
					label = { Text("Маска (netmask)") },
					placeholder = { Text("255.255.255.0") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = gateway,
					onValueChange = { gateway = it },
					label = { Text("Шлюз (gateway)") },
					placeholder = { Text("192.168.1.1") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = iface,
					onValueChange = { iface = it },
					label = { Text("Интерфейс (interface)") },
					placeholder = { Text("lan") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = metric,
					onValueChange = { metric = it },
					label = { Text("Метрика (metric)") },
					placeholder = { Text("0") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)

				Row(verticalAlignment = Alignment.CenterVertically) {
					Column(modifier = Modifier.weight(1f)) {
						Text("Включён", style = MaterialTheme.typography.bodyMedium)
						Text(
							"Отключённый маршрут остаётся в конфиге, но не применяется",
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
						NetworkRouteConfig(
							section = initial?.section,
							target = target.trim(),
							netmask = netmask.trim(),
							gateway = gateway.trim(),
							iface = iface.trim(),
							metric = metric.trim(),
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

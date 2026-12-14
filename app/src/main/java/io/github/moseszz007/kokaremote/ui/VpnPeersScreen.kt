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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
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
import io.github.moseszz007.kokaremote.data.UiState
import io.github.moseszz007.kokaremote.data.VpnInterface
import io.github.moseszz007.kokaremote.data.VpnPeer
import io.github.moseszz007.kokaremote.data.VpnPeerConfig
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.EmptyState
import io.github.moseszz007.kokaremote.ui.components.ErrorState
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.LabelValue
import io.github.moseszz007.kokaremote.ui.components.LoadingState
import io.github.moseszz007.kokaremote.util.Validation

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VpnPeersScreen(vm: MainViewModel, onBack: () -> Unit) {
	val ifacesState by vm.vpnIfaces.collectAsStateWithLifecycle()
	val peersState by vm.vpnPeers.collectAsStateWithLifecycle()
	val busy by vm.vpnBusy.collectAsStateWithLifecycle()

	var selected by remember { mutableStateOf<VpnInterface?>(null) }
	var edit by remember { mutableStateOf<VpnPeer?>(null) }
	var adding by remember { mutableStateOf(false) }
	var removing by remember { mutableStateOf<VpnPeer?>(null) }

	LaunchedEffect(Unit) {
		if (vm.vpnIfaces.value is UiState.Idle) vm.refreshVpnInterfaces()
	}

	LaunchedEffect(ifacesState) {
		val data = (ifacesState as? UiState.Data)?.value ?: return@LaunchedEffect
		if (data.isEmpty()) {
			selected = null
			return@LaunchedEffect
		}
		val current = selected
		val next = if (current != null) data.firstOrNull { it.section == current.section && it.proto == current.proto } else null
		val target = next ?: data.first()
		if (current?.section != target.section || current?.proto != target.proto) {
			selected = target
			vm.loadVpnPeers(target.section, target.proto)
		}
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("VPN-пиры") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				},
				actions = {
					IconButton(onClick = {
						vm.refreshVpnInterfaces()
						selected?.let { vm.loadVpnPeers(it.section, it.proto) }
					}) {
						Icon(Icons.Outlined.Refresh, contentDescription = "Обновить")
					}
					IconButton(
						onClick = { adding = true },
						enabled = selected != null
					) {
						Icon(Icons.Outlined.Add, contentDescription = "Добавить")
					}
				}
			)
		}
	) { padding ->
		when (val s = ifacesState) {
			UiState.Idle, UiState.Loading -> LoadingState(Modifier.padding(padding))

			is UiState.Error -> ErrorState(
				message = s.message,
				onRetry = { vm.refreshVpnInterfaces() },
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
							"Пиры AmneziaWG/WireGuard. Выберите интерфейс, чтобы управлять его пирами.",
							style = MaterialTheme.typography.bodySmall,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}

					if (s.value.isEmpty()) {
						item {
							EmptyState(
								"VPN-интерфейсы не найдены",
								"На роутере нет настроенных интерфейсов AmneziaWG/WireGuard"
							)
						}
					} else {
						item {
							LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
								items(s.value, key = { "${it.section}:${it.proto}" }) { iface ->
									FilterChip(
										selected = selected?.section == iface.section && selected?.proto == iface.proto,
										onClick = {
											selected = iface
											vm.loadVpnPeers(iface.section, iface.proto)
										},
										label = { Text("${iface.section} · ${iface.proto}") }
									)
								}
							}
						}

						when (val ps = peersState) {
							UiState.Idle, UiState.Loading -> item { LoadingState(Modifier.fillMaxWidth().height(160.dp)) }
							is UiState.Error -> item {
								ErrorState(
									message = ps.message,
									onRetry = { selected?.let { vm.loadVpnPeers(it.section, it.proto) } }
								)
							}
							is UiState.Data -> {
								if (ps.value.isEmpty()) {
									item {
										EmptyState(
											"Пиров нет",
											"Добавьте пир для выбранного интерфейса"
										)
									}
								} else {
									items(ps.value, key = { it.section }) { peer ->
										VpnPeerCard(
											peer = peer,
											onEdit = { edit = peer },
											onDelete = { removing = peer }
										)
									}
								}
							}
						}
					}
				}
			}
		}
	}

	val iface = selected
	if (adding && iface != null) {
		VpnPeerDialog(
			initial = null,
			iface = iface,
			busy = busy,
			onSave = { config ->
				vm.saveVpnPeer(config)
				adding = false
			},
			onDismiss = { adding = false }
		)
	}

	edit?.let { peer ->
		val peerIface = iface ?: VpnInterface(section = peer.iface, proto = peer.proto)
		VpnPeerDialog(
			initial = peer,
			iface = peerIface,
			busy = busy,
			onSave = { config ->
				vm.saveVpnPeer(config)
				edit = null
			},
			onDismiss = { edit = null }
		)
	}

	removing?.let { peer ->
		ConfirmDialog(
			title = "Удалить пир?",
			text = "Пир «${peer.description.ifBlank { shortKey(peer.publicKey) }}» будет удалён.",
			confirmLabel = "Удалить",
			danger = true,
			onConfirm = {
				val target = selected
				if (target != null) vm.deleteVpnPeer(peer.section, target.section, target.proto)
			},
			onDismiss = { removing = null }
		)
	}
}

@Composable
private fun VpnPeerCard(
	peer: VpnPeer,
	onEdit: () -> Unit,
	onDelete: () -> Unit
) {
	KokaCard {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text(
					peer.description.ifBlank { "Пир" },
					style = MaterialTheme.typography.titleMedium,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
				Text(
					shortKey(peer.publicKey),
					style = MaterialTheme.typography.bodySmall.copy(
						fontFamily = FontFamily.Monospace,
						fontWeight = FontWeight.SemiBold
					),
					color = MaterialTheme.colorScheme.onSurfaceVariant,
					maxLines = 1,
					overflow = TextOverflow.Ellipsis
				)
			}
		}

		Spacer(Modifier.height(8.dp))
		LabelValue("Endpoint", endpointLabel(peer.endpointHost, peer.endpointPort))
		LabelValue("Allowed IPs", peer.allowedIps.ifBlank { "—" })
		LabelValue("Keepalive", peer.keepalive.ifBlank { "—" })

		Spacer(Modifier.height(8.dp))
		Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
			TextButton(onClick = onEdit) { Text("Изменить") }
			TextButton(onClick = onDelete) { Text("Удалить") }
		}
	}
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VpnPeerDialog(
	initial: VpnPeer?,
	iface: VpnInterface,
	busy: Boolean,
	onSave: (VpnPeerConfig) -> Unit,
	onDismiss: () -> Unit
) {
	var description by remember(initial) { mutableStateOf(initial?.description ?: "") }
	var publicKey by remember(initial) { mutableStateOf(initial?.publicKey ?: "") }
	var endpointHost by remember(initial) { mutableStateOf(initial?.endpointHost ?: "") }
	var endpointPort by remember(initial) { mutableStateOf(initial?.endpointPort ?: "") }
	var allowedIps by remember(initial) { mutableStateOf(initial?.allowedIps ?: "") }
	var keepalive by remember(initial) { mutableStateOf(initial?.keepalive ?: "") }
	var presharedKey by remember(initial) { mutableStateOf(initial?.presharedKey ?: "") }

	val valid = publicKey.isNotBlank() && endpointHost.isNotBlank() && endpointPort.isNotBlank()

	AlertDialog(
		onDismissRequest = onDismiss,
		title = { Text(if (initial == null) "Новый пир" else "Изменить пир") },
		text = {
			Column(
				modifier = Modifier.verticalScroll(rememberScrollState()),
				verticalArrangement = Arrangement.spacedBy(8.dp)
			) {
				OutlinedTextField(
					value = description,
					onValueChange = { description = it },
					label = { Text("Описание") },
					placeholder = { Text("Например, телефон") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = publicKey,
					onValueChange = { publicKey = it },
					label = { Text("Public key *") },
					placeholder = { Text("Базовый ключ пира") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = endpointHost,
					onValueChange = { endpointHost = it },
					label = { Text("Endpoint host *") },
					placeholder = { Text("host или IP") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = endpointPort,
					onValueChange = { endpointPort = it },
					label = { Text("Endpoint port *") },
					placeholder = { Text("51820") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = allowedIps,
					onValueChange = { allowedIps = it },
					label = { Text("Allowed IPs") },
					placeholder = { Text("0.0.0.0/0, ::/0") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = keepalive,
					onValueChange = { keepalive = it },
					label = { Text("Keepalive") },
					placeholder = { Text("25") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
				OutlinedTextField(
					value = presharedKey,
					onValueChange = { presharedKey = it },
					label = { Text("Preshared key") },
					placeholder = { Text("Необязательно") },
					singleLine = true,
					modifier = Modifier.fillMaxWidth()
				)
			}
		},
		confirmButton = {
			Button(
				onClick = {
					onSave(
						VpnPeerConfig(
							section = initial?.section,
							iface = iface.section,
							proto = iface.proto,
							description = description.trim(),
							publicKey = publicKey.trim(),
							endpointHost = endpointHost.trim(),
							endpointPort = endpointPort.trim(),
							allowedIps = allowedIps.trim(),
							keepalive = keepalive.trim(),
							presharedKey = presharedKey.trim()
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

private fun shortKey(key: String): String {
	val trimmed = key.trim()
	if (trimmed.isEmpty()) return "—"
	return Validation.abbreviateKey(trimmed)
}

private fun endpointLabel(host: String, port: String): String {
	val h = host.trim()
	val p = port.trim()
	return when {
		h.isEmpty() && p.isEmpty() -> "—"
		p.isEmpty() -> h
		h.isEmpty() -> p
		else -> "$h:$p"
	}
}

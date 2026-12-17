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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.moseszz007.kokaremote.data.Zapret2TestResult
import io.github.moseszz007.kokaremote.ui.components.ConfirmDialog
import io.github.moseszz007.kokaremote.ui.components.KokaCard
import io.github.moseszz007.kokaremote.ui.components.KokaSwitch
import io.github.moseszz007.kokaremote.ui.components.LoadingState
import io.github.moseszz007.kokaremote.ui.components.SectionTitle
import io.github.moseszz007.kokaremote.ui.theme.kokaAmber
import io.github.moseszz007.kokaremote.ui.theme.kokaGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Zapret2TestScreen(vm: MainViewModel, onBack: () -> Unit) {
	val st by vm.z2Test.collectAsStateWithLifecycle()
	val busy by vm.z2TestBusy.collectAsStateWithLifecycle()

	var mode by rememberSaveable { mutableStateOf("all") }
	var scopeOn by rememberSaveable { mutableStateOf(false) }
	var exclusive by rememberSaveable { mutableStateOf(true) }
	var domainsText by rememberSaveable { mutableStateOf("") }
	var elapsedSec by remember { mutableIntStateOf(0) }
	var pendingApplyName by remember { mutableStateOf<String?>(null) }

	LaunchedEffect(Unit) {
		while (isActive) {
			vm.refreshZapret2Test()
			delay(2000)
		}
	}

	val running = st?.running == true
	LaunchedEffect(running) {
		if (!running) {
			elapsedSec = 0
			return@LaunchedEffect
		}
		elapsedSec = 0
		while (isActive) {
			delay(1000)
			elapsedSec++
		}
	}

	Scaffold(
		topBar = {
			TopAppBar(
				title = { Text("Тест стратегий Zapret2") },
				navigationIcon = {
					IconButton(onClick = onBack) {
						Icon(Icons.Outlined.ArrowBack, contentDescription = "Назад")
					}
				}
			)
		}
	) { padding ->
		val state = st
		if (state == null) {
			LoadingState(Modifier.padding(padding))
			return@Scaffold
		}

		LazyColumn(
			modifier = Modifier
				.padding(padding)
				.fillMaxSize(),
			contentPadding = PaddingValues(16.dp),
			verticalArrangement = Arrangement.spacedBy(12.dp)
		) {
			if (!state.available) {
				item {
					KokaCard {
						SectionTitle("Недоступно")
						Spacer(Modifier.height(8.dp))
						Text(
							state.error ?: "Тест стратегий Zapret2 не установлен на роутере. Запустите router/zapret-manager/install.sh на роутере.",
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}
				return@LazyColumn
			}

			item {
				ParamsCard(
					mode = mode,
					onMode = { mode = it },
					scopeOn = scopeOn,
					onScopeOn = { scopeOn = it },
					exclusive = exclusive,
					onExclusive = { exclusive = it },
					domainsText = domainsText,
					onDomainsText = { domainsText = it },
					busy = busy,
					running = running,
					onStart = {
						val domains = parseDomains(domainsText)
						val scope = if (mode == "current") "off" else if (scopeOn) "on" else "off"
						vm.startZapret2Test(mode, scope, domains)
					}
				)
			}

			if (running) {
				item {
					RunningCard(
						index = state.index,
						total = state.total,
						current = state.current,
						elapsedSec = elapsedSec,
						busy = busy,
						onStop = { vm.stopZapret2Test() }
					)
				}
			}

			if (state.log.isNotBlank()) {
				item {
					LogCard(log = state.log)
				}
			}

			if (state.error != null && !running) {
				item {
					KokaCard {
						SectionTitle("Ошибка")
						Spacer(Modifier.height(8.dp))
						Text(
							state.error,
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.error
						)
						Spacer(Modifier.height(8.dp))
						OutlinedButton(onClick = { vm.refreshZapret2Test() }, enabled = !busy) {
							Text("Обновить")
						}
					}
				}
			}

			if (state.done && !running && state.results.isNotEmpty()) {
				if (state.rc == 130) {
					item {
						Text(
							"Тест остановлен — показаны частичные результаты",
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}

				val best = state.results.first()
				if (best.name != "current") {
					item {
						BestCard(
							best = best,
							busy = busy,
							onApply = { pendingApplyName = best.name }
						)
					}
				}

				item {
					KokaCard {
						SectionTitle("Результаты")
						Spacer(Modifier.height(8.dp))
						state.results.forEachIndexed { index, result ->
							if (index > 0) {
								Spacer(Modifier.height(10.dp))
							}
							ResultRow(
								position = index + 1,
								result = result,
								busy = busy,
								onApply = { pendingApplyName = result.name }
							)
						}
						Spacer(Modifier.height(10.dp))
						TextButton(onClick = { vm.clearZapret2Test() }, enabled = !busy) {
							Text("Очистить результаты")
						}
					}
				}
			}

			if (state.done && !running && state.results.isEmpty() && state.error == null) {
				item {
					Text(
						"Результатов нет — запустите тест.",
						style = MaterialTheme.typography.bodyMedium,
						color = MaterialTheme.colorScheme.onSurfaceVariant
					)
				}
			}
		}
	}

	val pending = pendingApplyName
	if (pending != null) {
		val confirmText = if (exclusive) {
			"Стратегия «$pending» будет включена вместо других стратегий этой же категории (общие / YouTube / Discord). Стратегии других категорий и UDP/QUIC не трогаются. Zapret2 перезапустится."
		} else {
			"Стратегия «$pending» будет включена дополнительно к текущим. Zapret2 перезапустится."
		}
		ConfirmDialog(
			title = "Применить стратегию «$pending»?",
			text = confirmText,
			confirmLabel = "Применить",
			onConfirm = { vm.applyZapret2Test(pending, exclusive) },
			onDismiss = { pendingApplyName = null }
		)
	}
}

@Composable
private fun ParamsCard(
	mode: String,
	onMode: (String) -> Unit,
	scopeOn: Boolean,
	onScopeOn: (Boolean) -> Unit,
	exclusive: Boolean,
	onExclusive: (Boolean) -> Unit,
	domainsText: String,
	onDomainsText: (String) -> Unit,
	busy: Boolean,
	running: Boolean,
	onStart: () -> Unit
) {
	val domains = parseDomains(domainsText)
	val controlsEnabled = !busy && !running
	val canStart = controlsEnabled && (mode != "custom" || domains.isNotEmpty())

	KokaCard {
		SectionTitle("Параметры")
		Spacer(Modifier.height(8.dp))

		Text(
			"Режим теста",
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant
		)
		Spacer(Modifier.height(6.dp))
		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(8.dp)
		) {
			ModeChip("Все сайты", "all", mode, controlsEnabled, onMode)
			ModeChip("YouTube", "youtube", mode, controlsEnabled, onMode)
		}
		Spacer(Modifier.height(6.dp))
		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(8.dp)
		) {
			ModeChip("Discord", "discord", mode, controlsEnabled, onMode)
			ModeChip("Свои сайты", "custom", mode, controlsEnabled, onMode)
		}
		Spacer(Modifier.height(6.dp))
		Row(
			modifier = Modifier.fillMaxWidth(),
			horizontalArrangement = Arrangement.spacedBy(8.dp)
		) {
			ModeChip("Текущая", "current", mode, controlsEnabled, onMode)
		}

		if (mode == "custom") {
			Spacer(Modifier.height(10.dp))
			OutlinedTextField(
				value = domainsText,
				onValueChange = onDomainsText,
				label = { Text("Свои сайты (через запятую или пробел)") },
				placeholder = { Text("rutracker.org, instagram.com") },
				enabled = controlsEnabled,
				modifier = Modifier.fillMaxWidth(),
				minLines = 2
			)
		}

		Spacer(Modifier.height(10.dp))
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text("Только включённые сейчас стратегии (быстрее)", style = MaterialTheme.typography.bodyMedium)
			}
			Spacer(Modifier.width(8.dp))
			KokaSwitch(
				checked = scopeOn,
				onCheckedChange = onScopeOn,
				enabled = controlsEnabled && mode != "current"
			)
		}

		Spacer(Modifier.height(8.dp))
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text("Менять только стратегии этой же категории (остальные категории не трогать)", style = MaterialTheme.typography.bodyMedium)
			}
			Spacer(Modifier.width(8.dp))
			KokaSwitch(checked = exclusive, onCheckedChange = onExclusive, enabled = controlsEnabled)
		}

		Spacer(Modifier.height(12.dp))
		Button(onClick = onStart, enabled = canStart) {
			Text("Запустить тест")
		}

		Spacer(Modifier.height(8.dp))
		Text(
			"Тест по очереди включает стратегии из /etc/config/zapret2, перезапускает Zapret2 и проверяет сайты с роутера. На время теста Zapret2 работает с одной стратегией; в конце настройки восстанавливаются.",
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant
		)
	}
}

@Composable
private fun ModeChip(
	label: String,
	value: String,
	current: String,
	enabled: Boolean,
	onPick: (String) -> Unit
) {
	FilterChip(
		selected = current == value,
		onClick = { if (enabled) onPick(value) },
		label = { Text(label) },
		enabled = enabled
	)
}

@Composable
private fun RunningCard(
	index: Int,
	total: Int,
	current: String,
	elapsedSec: Int,
	busy: Boolean,
	onStop: () -> Unit
) {
	KokaCard {
		SectionTitle("Идёт тест")
		Spacer(Modifier.height(10.dp))
		Row(verticalAlignment = Alignment.CenterVertically) {
			CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
			Spacer(Modifier.width(10.dp))
			Column {
				Text(
					"Тест $index из $total · $current",
					style = MaterialTheme.typography.bodyMedium
				)
				Text(
					"Прошло: $elapsedSec с",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}
		Spacer(Modifier.height(10.dp))
		OutlinedButton(onClick = onStop, enabled = !busy) {
			Text("Остановить")
		}
	}
}

@Composable
private fun LogCard(log: String) {
	KokaCard {
		SectionTitle("Журнал")
		Spacer(Modifier.height(8.dp))
		val tail = tailLines(log, 18)
		SelectionContainer {
			Text(
				text = tail,
				style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
				color = MaterialTheme.colorScheme.onSurfaceVariant,
				modifier = Modifier
					.fillMaxWidth()
					.heightIn(max = 220.dp)
					.verticalScroll(rememberScrollState())
			)
		}
	}
}

@Composable
private fun BestCard(
	best: Zapret2TestResult,
	busy: Boolean,
	onApply: () -> Unit
) {
	KokaCard {
		SectionTitle("Лучшая стратегия")
		Spacer(Modifier.height(8.dp))
		Text(best.name, style = MaterialTheme.typography.titleMedium)
		Spacer(Modifier.height(4.dp))
		Text(
			"${best.ok} из ${best.total} сайтов",
			style = MaterialTheme.typography.bodyMedium,
			color = if (best.ok == best.total && best.total > 0) kokaGreen() else kokaAmber()
		)
		Spacer(Modifier.height(10.dp))
		Button(onClick = onApply, enabled = !busy) {
			Text("Применить лучшую")
		}
	}
}

@Composable
private fun ResultRow(
	position: Int,
	result: Zapret2TestResult,
	busy: Boolean,
	onApply: () -> Unit
) {
	val label = if (result.name == "current") "Текущие стратегии" else result.name
	val color = when {
		result.ok == result.total && result.total > 0 -> kokaGreen()
		result.ok > 0 -> kokaAmber()
		else -> MaterialTheme.colorScheme.onSurfaceVariant
	}

	Row(
		modifier = Modifier.fillMaxWidth(),
		verticalAlignment = Alignment.CenterVertically
	) {
		Column(modifier = Modifier.weight(1f)) {
			Text(
				"$position. $label",
				style = MaterialTheme.typography.bodyMedium
			)
			Text(
				"${result.ok}/${result.total}",
				style = MaterialTheme.typography.bodySmall,
				color = color
			)
		}
		if (result.name != "current") {
			Spacer(Modifier.width(8.dp))
			OutlinedButton(onClick = onApply, enabled = !busy) {
				Text("Применить")
			}
		}
	}
}

private fun parseDomains(text: String): List<String> {
	return text
		.split(',', ' ', '\n', '\r', '\t', ';')
		.map { it.trim() }
		.filter { it.isNotEmpty() }
}

private fun tailLines(text: String, maxLines: Int): String {
	if (text.isBlank()) return ""
	val lines = text.lines()
	val trimmed = if (lines.size > maxLines) lines.takeLast(maxLines) else lines
	return trimmed.joinToString("\n").trimEnd()
}

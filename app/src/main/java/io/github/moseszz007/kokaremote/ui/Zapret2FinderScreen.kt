package io.github.moseszz007.kokaremote.ui

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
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
import io.github.moseszz007.kokaremote.data.Zapret2FinderRequest
import io.github.moseszz007.kokaremote.data.Zapret2FinderResult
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
fun Zapret2FinderScreen(vm: MainViewModel, onBack: () -> Unit) {
	val st by vm.z2Finder.collectAsStateWithLifecycle()
	val busy by vm.z2FinderBusy.collectAsStateWithLifecycle()

	var builtin by rememberSaveable { mutableStateOf(true) }
	var domainsText by rememberSaveable { mutableStateOf("") }
	var level by rememberSaveable { mutableStateOf("veryquick") }
	var exclusive by rememberSaveable { mutableStateOf(true) }
	var elapsedSec by remember { mutableIntStateOf(0) }
	var confirmRemove by remember { mutableStateOf(false) }

	LaunchedEffect(Unit) {
		while (isActive) {
			vm.refreshZapret2Finder()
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
				title = { Text("Подбор стратегий Zapret2") },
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
						SectionTitle("zapret2-finder не найден")
						Spacer(Modifier.height(8.dp))
						Text(
							"Нужен установленный Zapret2 (/opt/zapret2/zapret2-finder).",
							style = MaterialTheme.typography.bodyMedium,
							color = MaterialTheme.colorScheme.onSurfaceVariant
						)
					}
				}
			} else {
				item {
					ParamsCard(
						builtin = builtin,
						onBuiltin = { builtin = it },
						domainsText = domainsText,
						onDomainsText = { domainsText = it },
						level = level,
						onLevel = { level = it },
						exclusive = exclusive,
						onExclusive = { exclusive = it },
						enabled = !busy && !state.running,
						onStart = {
							val domains = parseDomains(domainsText)
							vm.startZapret2Finder(
								Zapret2FinderRequest(
									builtin = builtin,
									domains = domains,
									level = level,
									jobs = 24,
									timeoutSec = 3,
									maxFound = 5
								)
							)
						}
					)
				}

				if (state.error != null && !state.running) {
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
							OutlinedButton(onClick = { vm.refreshZapret2Finder() }) {
								Text("Обновить")
							}
						}
					}
				}

				if (state.running) {
					item {
						RunningCard(
							elapsedSec = elapsedSec,
							log = state.log,
							busy = busy,
							onStop = { vm.stopZapret2Finder() }
						)
					}
				}

				if (state.done && !state.running) {
					item {
						ResultsCard(
							results = state.results,
							exclusive = exclusive,
							busy = busy,
							onApply = { strategy -> vm.applyZapret2Finder(strategy, exclusive) },
							onRemove = { confirmRemove = true }
						)
					}
				}
			}
		}
	}

	if (confirmRemove) {
		ConfirmDialog(
			title = "Удалить стратегию wrt_finder?",
			text = "Секция wrt_finder будет удалена из конфигурации Zapret2.",
			confirmLabel = "Удалить",
			danger = true,
			onConfirm = { vm.removeZapret2FinderStrategy() },
			onDismiss = { confirmRemove = false }
		)
	}
}

@Composable
private fun ParamsCard(
	builtin: Boolean,
	onBuiltin: (Boolean) -> Unit,
	domainsText: String,
	onDomainsText: (String) -> Unit,
	level: String,
	onLevel: (String) -> Unit,
	exclusive: Boolean,
	onExclusive: (Boolean) -> Unit,
	enabled: Boolean,
	onStart: () -> Unit
) {
	val domains = parseDomains(domainsText)
	val canStart = enabled && (builtin || domains.isNotEmpty())

	KokaCard {
		SectionTitle("Параметры подбора")
		Spacer(Modifier.height(8.dp))

		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text("Встроенный список (33 сайта)", style = MaterialTheme.typography.bodyMedium)
				Text(
					"Проверка на популярных доменах",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			Spacer(Modifier.width(8.dp))
			KokaSwitch(checked = builtin, onCheckedChange = onBuiltin, enabled = enabled)
		}

		Spacer(Modifier.height(10.dp))
		OutlinedTextField(
			value = domainsText,
			onValueChange = onDomainsText,
			label = { Text("Свои домены") },
			placeholder = { Text("rutracker.org, youtube.com") },
			supportingText = { Text("Например: rutracker.org, youtube.com") },
			enabled = enabled,
			modifier = Modifier.fillMaxWidth(),
			minLines = 2
		)

		Spacer(Modifier.height(6.dp))
		Text(
			"Уровень подбора",
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant
		)
		Row(
			modifier = Modifier
				.fillMaxWidth()
				.horizontalScroll(rememberScrollState()),
			horizontalArrangement = Arrangement.spacedBy(8.dp)
		) {
			LevelChip("Очень быстро", "veryquick", level, enabled, onLevel)
			LevelChip("Быстро", "quick", level, enabled, onLevel)
			LevelChip("Стандартно", "standard", level, enabled, onLevel)
			LevelChip("Полно", "force", level, enabled, onLevel)
		}

		Spacer(Modifier.height(8.dp))
		Row(verticalAlignment = Alignment.CenterVertically) {
			Column(modifier = Modifier.weight(1f)) {
				Text("Отключить остальные стратегии при применении", style = MaterialTheme.typography.bodyMedium)
				Text(
					"Останется только найденная стратегия wrt_finder",
					style = MaterialTheme.typography.bodySmall,
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
			Spacer(Modifier.width(8.dp))
			KokaSwitch(checked = exclusive, onCheckedChange = onExclusive, enabled = enabled)
		}

		Spacer(Modifier.height(12.dp))
		Button(onClick = onStart, enabled = canStart) {
			Text("Подобрать")
		}

		Spacer(Modifier.height(8.dp))
		Text(
			"На время подбора Zapret2 останавливается, затем запускается снова. Подбор может занять несколько минут — не закрывайте экран.",
			style = MaterialTheme.typography.bodySmall,
			color = MaterialTheme.colorScheme.onSurfaceVariant
		)
	}
}

@Composable
private fun LevelChip(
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
	elapsedSec: Int,
	log: String,
	busy: Boolean,
	onStop: () -> Unit
) {
	KokaCard {
		SectionTitle("Идёт подбор…")
		Spacer(Modifier.height(10.dp))
		Row(verticalAlignment = Alignment.CenterVertically) {
			CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
			Spacer(Modifier.width(10.dp))
			Text(
				"Прошло: ${elapsedSec} с",
				style = MaterialTheme.typography.bodyMedium
			)
		}
		Spacer(Modifier.height(10.dp))
		OutlinedButton(onClick = onStop, enabled = !busy) {
			Text("Остановить")
		}

		val tail = tailLines(log, 15)
		if (tail.isNotBlank()) {
			Spacer(Modifier.height(10.dp))
			Text(
				"Лог",
				style = MaterialTheme.typography.bodySmall,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
			Spacer(Modifier.height(4.dp))
			SelectionContainer {
				Text(
					tail,
					style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
					color = MaterialTheme.colorScheme.onSurfaceVariant
				)
			}
		}
	}
}

@Composable
private fun ResultsCard(
	results: List<Zapret2FinderResult>,
	exclusive: Boolean,
	busy: Boolean,
	onApply: (String) -> Unit,
	onRemove: () -> Unit
) {
	KokaCard {
		if (results.isNotEmpty()) {
			SectionTitle("Найдено стратегий: ${results.size}")
			Spacer(Modifier.height(8.dp))
			results.forEachIndexed { index, result ->
				if (index > 0) {
					Spacer(Modifier.height(12.dp))
				}
				ResultRow(result = result, busy = busy, onApply = { onApply(result.strategy) })
			}
			Spacer(Modifier.height(10.dp))
			TextButton(onClick = onRemove, enabled = !busy) {
				Text("Удалить стратегию wrt_finder")
			}
		} else {
			SectionTitle("Рабочих стратегий не найдено")
			Spacer(Modifier.height(8.dp))
			Text(
				"Попробуйте выбрать уровень повыше или указать другие домены.",
				style = MaterialTheme.typography.bodyMedium,
				color = MaterialTheme.colorScheme.onSurfaceVariant
			)
		}
	}
}

@Composable
private fun ResultRow(
	result: Zapret2FinderResult,
	busy: Boolean,
	onApply: () -> Unit
) {
	val ok = result.total > 0 && result.fixed == result.total
	val countColor = if (ok) kokaGreen() else kokaAmber()

	Column(modifier = Modifier.fillMaxWidth()) {
		Text(
			"${result.fixed} из ${result.total} хостов",
			style = MaterialTheme.typography.titleSmall,
			color = countColor
		)
		Spacer(Modifier.height(4.dp))
		SelectionContainer {
			Text(
				result.strategy,
				style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
				color = MaterialTheme.colorScheme.onSurface
			)
		}
		Spacer(Modifier.height(6.dp))
		OutlinedButton(onClick = onApply, enabled = !busy) {
			Text("Применить")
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

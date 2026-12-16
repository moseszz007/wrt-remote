		/* WRT-Remote z2f: карточка «Подбор стратегий Zapret2» */
		function z2FinderCard(view) {
			var builtin = true, level = 'veryquick', exclusive = true, busy = false, st = null, timer = null, startedAt = 0;
			var msg = E('p', { 'class': 'zm-hint zm-z2-sum' });
			var pre = E('pre', { 'class': 'zm-log zm-show', 'style': 'margin:8px 0 0;max-height:160px;overflow:auto;white-space:pre-wrap' });
			var resBox = E('div', {});
			var domains = E('input', { 'type': 'text', 'class': 'cbi-input-text', 'style': 'width:100%;box-sizing:border-box', 'placeholder': 'rutracker.org, youtube.com', 'input': function() { sync(); } });
			var lvl = E('select', { 'class': 'cbi-input-select', 'change': function() { level = lvl.value; } }, [
				E('option', { 'value': 'veryquick' }, 'Очень быстро (15 стратегий)'),
				E('option', { 'value': 'quick' }, 'Быстро (40 стратегий)'),
				E('option', { 'value': 'standard' }, 'Стандартно'),
				E('option', { 'value': 'force' }, 'Полно (может идти долго)')
			]);
			lvl.value = level;
			var cbBuiltin = E('input', { 'type': 'checkbox', 'change': function() { builtin = cbBuiltin.checked; sync(); } });
			cbBuiltin.checked = builtin;
			var cbExcl = E('input', { 'type': 'checkbox', 'change': function() { exclusive = cbExcl.checked; } });
			cbExcl.checked = exclusive;
			var startB = E('button', { 'class': 'cbi-button cbi-button-action', 'click': doStart }, 'Подобрать');
			var stopB = E('button', { 'class': 'cbi-button cbi-button-remove', 'click': doStop }, 'Остановить');
			var refB = E('button', { 'class': 'cbi-button', 'click': function() { load(); } }, 'Обновить');
			var node = E('div', { 'class': 'zm-card zm-z2-editor zm-z2-finder' }, [
				E('h3', {}, 'Подбор стратегий Zapret2'),
				E('p', { 'class': 'zm-hint' }, 'Запускает zapret2-finder: перебирает стратегии против заблокированных сайтов и показывает рабочие. На время подбора Zapret2 останавливается, после — запускается снова. Подбор может занять несколько минут.'),
				E('label', { 'style': 'display:flex;gap:8px;align-items:center;margin:6px 0;cursor:pointer' }, [ cbBuiltin, E('span', {}, 'Встроенный список (33 сайта)') ]),
				E('div', { 'class': 'zm-hint' }, 'Свои домены (через запятую, пробел или строку):'),
				domains,
				E('div', { 'style': 'margin-top:6px' }, [ E('span', { 'class': 'zm-hint' }, 'Уровень: '), lvl ]),
				E('label', { 'style': 'display:flex;gap:8px;align-items:center;margin:6px 0;cursor:pointer' }, [ cbExcl, E('span', {}, 'При применении отключить остальные стратегии') ]),
				E('div', { 'class': 'zm-actions' }, [ startB, stopB, refB ]),
				msg, pre, resBox
			]);
			function say(t, bad) { msg.textContent = t || ''; msg.style.color = bad ? '#b00020' : ''; }
			function running() { return !!(st && st.running); }
			function parseDomains() { return String(domains.value || '').split(/[\s,;]+/).map(function(x) { return x.trim().toLowerCase(); }).filter(function(x) { return x; }); }
			function sync() {
				var run = running();
				var avail = !st || st.available !== false;
				startB.disabled = busy || run || !avail || (!cbBuiltin.checked && parseDomains().length === 0);
				stopB.disabled = busy || !run;
				refB.disabled = busy;
				domains.disabled = busy || run;
				lvl.disabled = busy || run;
				cbBuiltin.disabled = busy || run;
				cbExcl.disabled = busy || run;
			}
			function statusText() {
				if (!st) return '';
				if (running()) {
					var lines = String(st.log || '').split('\n').filter(function(x) { return x && x.charAt(0) !== '='; });
					var last = lines.length ? lines[lines.length - 1].replace(/^\*\s*/, '') : '';
					var tested = String(st.log || '').match(/\*\s*testing\s+(\d+)\s+strategies/);
					return 'Идёт подбор… ' + Math.floor((Date.now() - startedAt) / 1000) + ' с' + (last ? ' · ' + last : '') + (tested ? '' : '');
				}
				return '';
			}
			function drawResults() {
				resBox.innerHTML = '';
				if (!st) return;
				if (st.available === false) { say('zapret2-finder не найден — нужен установленный Zapret2.', true); pre.style.display = 'none'; return; }
				if (st.error && !running()) say(st.error, true);
				else if (running()) say(statusText());
				else if (st.done) {
					var tm = String(st.log || '').match(/\*\s*testing\s+(\d+)\s+strategies/);
					var testedCount = tm ? tm[1] : '';
					var cnt = (st.results || []).length;
					say('Подбор завершён' + (testedCount ? ': проверено стратегий ' + testedCount : '') + (st.total_hosts ? ', заблокированных хостов ' + st.total_hosts : '') + ', найдено ' + cnt + '.');
				}
				else say('');
				var lg = String(st.log || '');
				pre.style.display = lg ? 'block' : 'none';
				pre.textContent = lg.split('\n').slice(-18).join('\n');
				pre.scrollTop = pre.scrollHeight;
				if (!(st.done && !running())) return;
				var rs = (st.results || []).slice().sort(function(a, b) {
					if (b.fixed !== a.fixed) return b.fixed - a.fixed;
					return (b.total || 0) - (a.total || 0);
				});
				if (!rs.length) {
					resBox.appendChild(E('p', { 'class': 'zm-hint' }, 'Рабочих стратегий не найдено. Попробуйте уровень повыше (стандартно/полно) или другие домены.'));
					return;
				}
				var best = rs[0];
				resBox.appendChild(E('div', { 'style': 'margin-top:8px;padding:8px 0;border-top:1px solid rgba(128,128,128,.25)' }, [
					E('p', { 'class': 'zm-hint' }, 'Лучшая стратегия (' + best.fixed + ' из ' + best.total + ' хостов):'),
					E('code', { 'style': 'display:block;white-space:pre-wrap;word-break:break-all;font-size:12px;margin:4px 0' }, String(best.strategy || '')),
					E('button', { 'class': 'cbi-button cbi-button-positive', 'click': function() { doApply(best.strategy); } }, 'Применить лучшую')
				]));
				resBox.appendChild(E('p', { 'class': 'zm-hint', 'style': 'margin-top:6px' }, 'Все найденные стратегии (от лучшей к худшей):'));
				rs.forEach(function(r, i) {
					resBox.appendChild(E('div', { 'style': 'border-top:1px solid rgba(128,128,128,.25);padding:8px 0' }, [
						E('div', { 'class': 'zm-hint' }, (i === 0 ? '★ Лучшая · ' : '') + 'Исправлено ' + r.fixed + ' из ' + r.total + ' хостов'),
						E('code', { 'style': 'display:block;white-space:pre-wrap;word-break:break-all;font-size:12px;margin:4px 0' }, String(r.strategy || '')),
						E('button', { 'class': 'cbi-button cbi-button-action', 'click': function() { doApply(r.strategy); } }, 'Применить')
					]));
				});
				resBox.appendChild(E('div', { 'class': 'zm-actions', 'style': 'margin-top:8px' }, [
					E('button', { 'class': 'cbi-button', 'click': function() {
						zm.ask('Удалить стратегию wrt_finder из /etc/config/zapret2 и перезапустить Zapret2?').then(function(ok) {
							if (!ok) return;
							busy = true; sync();
							z2fRemove().then(function(res) {
								busy = false;
								if (res && res.error) { say(res.error, true); zm.toast(res.error, 'error'); sync(); return; }
								zm.toast('Стратегия wrt_finder удалена', 'info');
								zm.changed({ svc: 'zapret2' });
								if (view.z2StratLoad) view.z2StratLoad();
								load();
							}, function() { busy = false; sync(); zm.toast('Роутер не ответил', 'error'); });
						});
					} }, 'Удалить стратегию wrt_finder')
				]));
			}
			function applyState(s) {
				var wasRun = running();
				st = s || {};
				if (running() && !wasRun) startedAt = Date.now();
				if (!running()) startedAt = 0;
				drawResults();
				sync();
			}
			function load() {
				return z2fStatus().then(applyState, function() { say('Роутер не ответил', true); });
			}
			function doStart() {
				if (busy) return;
				busy = true; sync();
				z2fStart(builtin ? '1' : '0', parseDomains().join(' '), level, '24', '3', '5').then(function(res) {
					busy = false;
					if (res && res.error) { say(res.error, true); zm.toast(res.error, 'error'); sync(); return; }
					zm.toast('Подбор запущен', 'info');
					startedAt = Date.now();
					load();
				}, function() { busy = false; sync(); zm.toast('Роутер не ответил', 'error'); });
			}
			function doStop() {
				if (busy) return;
				busy = true; sync();
				z2fStop().then(function(res) {
					busy = false;
					if (res && res.error) { say(res.error, true); zm.toast(res.error, 'error'); sync(); return; }
					zm.toast('Подбор остановлен', 'info');
					zm.changed({ svc: 'zapret2' });
					load();
				}, function() { busy = false; sync(); zm.toast('Роутер не ответил', 'error'); });
			}
			function doApply(strategy) {
				if (busy) return;
				zm.ask((exclusive ? 'Отключить остальные стратегии и применить' : 'Применить') + ' найденную стратегию как wrt_finder и перезапустить Zapret2?').then(function(ok) {
					if (!ok) return;
					busy = true; sync();
					z2fApply(String(strategy || ''), exclusive ? '1' : '0').then(function(res) {
						busy = false;
						if (res && res.error) { say(res.error, true); zm.toast(res.error, 'error'); sync(); return; }
						zm.toast('Стратегия применена (wrt_finder)', 'info');
						zm.changed({ svc: 'zapret2' });
						if (view.z2StratLoad) view.z2StratLoad();
						load();
					}, function() { busy = false; sync(); zm.toast('Роутер не ответил', 'error'); });
				});
			}
			view.z2FinderLoad = function() { load(); };
			// Опрашиваем всегда, пока карточка на странице: так видно и старт из приложения,
			// и паузу после завершения finder-а, пока перезапускается Zapret2 и ставится .done.
			timer = setInterval(function() {
				if (!document.body.contains(node)) { clearInterval(timer); timer = null; return; }
				load();
			}, 2000);
			load();
			return node;
		}


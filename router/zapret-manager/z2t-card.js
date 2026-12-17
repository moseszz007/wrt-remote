		/* WRT-Remote z2t: карточка «Тест стратегий Zapret2» */
		function z2StrategyTestCard(view) {
			var mode = 'all', scopeOn = false, exclusive = true, busy = false, st = null, timer = null, startedAt = 0;
			var msg = E('p', { 'class': 'zm-hint zm-z2-sum' });
			var pre = E('pre', { 'class': 'zm-log zm-show', 'style': 'margin:8px 0 0;max-height:160px;overflow:auto;white-space:pre-wrap' });
			var resBox = E('div', {});
			var domains = E('input', { 'type': 'text', 'class': 'cbi-input-text', 'style': 'width:100%;box-sizing:border-box', 'placeholder': 'rutracker.org, instagram.com', 'input': function() { sync(); } });
			var modeSel = E('select', { 'class': 'cbi-input-select', 'change': function() { mode = modeSel.value; drawResults(); sync(); } }, [
				E('option', { 'value': 'all' }, 'Все сайты (общие стратегии v/V/Default)'),
				E('option', { 'value': 'youtube' }, 'YouTube (стратегии Yt/Yv/YT_*)'),
				E('option', { 'value': 'discord' }, 'Discord (стратегии Discord*)'),
				E('option', { 'value': 'custom' }, 'Свои сайты (общие стратегии)'),
				E('option', { 'value': 'current' }, 'Текущая конфигурация')
			]);
			modeSel.value = mode;
			var cbScope = E('input', { 'type': 'checkbox', 'change': function() { scopeOn = cbScope.checked; } });
			cbScope.checked = scopeOn;
			var cbExcl = E('input', { 'type': 'checkbox', 'change': function() { exclusive = cbExcl.checked; } });
			cbExcl.checked = exclusive;
			var startB = E('button', { 'class': 'cbi-button cbi-button-action', 'click': doStart }, 'Запустить тест');
			var stopB = E('button', { 'class': 'cbi-button cbi-button-remove', 'click': doStop }, 'Остановить');
			var refB = E('button', { 'class': 'cbi-button', 'click': function() { load(); } }, 'Обновить');
			var clrB = E('button', { 'class': 'cbi-button', 'click': doClear }, 'Очистить результаты');
			var node = E('div', { 'class': 'zm-card zm-z2-editor zm-z2-test' }, [
				E('h3', {}, 'Тест стратегий Zapret2'),
				E('p', { 'class': 'zm-hint' }, 'Перебирает стратегии из /etc/config/zapret2: по очереди включает одну, перезапускает Zapret2 и проверяет доступность сайтов. В конце возвращает исходные настройки и показывает, какая стратегия открыла больше сайтов. Стратегии делятся по категориям: «Все сайты»/«Свои сайты» — общие (v/V/Default/…), «YouTube» — стратегии с hostlist YouTube (Yt/Yv/YT_*), «Discord» — Discord-стратегии; UDP/QUIC-стратегии пропускаются (проверка идёт по HTTPS/TCP).'),
				E('div', { 'style': 'margin:6px 0' }, [ E('span', { 'class': 'zm-hint' }, 'Что проверять: '), modeSel ]),
				E('div', { 'id': 'z2t-dom-wrap', 'style': 'margin:6px 0' }, [
					E('div', { 'class': 'zm-hint' }, 'Свои сайты (через запятую, пробел или строку):'),
					domains
				]),
				E('label', { 'style': 'display:flex;gap:8px;align-items:center;margin:6px 0;cursor:pointer' }, [ cbScope, E('span', {}, 'Только включённые сейчас стратегии (быстрее)') ]),
				E('label', { 'style': 'display:flex;gap:8px;align-items:center;margin:6px 0;cursor:pointer' }, [ cbExcl, E('span', {}, 'При применении менять только стратегии этой же категории (остальные категории не трогать)') ]),
				E('div', { 'class': 'zm-actions' }, [ startB, stopB, refB, clrB ]),
				msg, pre, resBox
			]);
			var domWrap = node.querySelector('#z2t-dom-wrap');
			function say(t, bad) { msg.textContent = t || ''; msg.style.color = bad ? '#b00020' : ''; }
			function running() { return !!(st && st.running); }
			function parseDomains() { return String(domains.value || '').split(/[\s,;]+/).map(function(x) { return x.trim().toLowerCase(); }).filter(function(x) { return x; }); }
			function labelOf(name) { return name === 'current' ? 'Текущие стратегии' : name; }
			function modeLabel(m) { return ({ all: 'все сайты · общие стратегии', youtube: 'YouTube · стратегии YouTube', discord: 'Discord · стратегии Discord', custom: 'свои сайты · общие стратегии', current: 'текущая конфигурация' })[m] || m || ''; }
			function sync() {
				var run = running();
				var avail = !st || st.available !== false;
				var custom = mode === 'custom';
				if (domWrap) domWrap.style.display = custom ? '' : 'none';
				domains.disabled = busy || run;
				modeSel.disabled = busy || run;
				cbScope.disabled = busy || run || mode === 'current';
				cbExcl.disabled = busy || run;
				startB.disabled = busy || run || !avail || (custom && parseDomains().length === 0);
				stopB.disabled = busy || !run;
				refB.disabled = busy;
				clrB.disabled = busy || run || !(st && st.done);
			}
			function drawResults() {
				if (!st) return;
				if (st.available === false) { say('Тест стратегий Zapret2 не установлен — запустите install.sh на роутере.', true); pre.style.display = 'none'; return; }
				if (st.error && !running()) say(st.error, true);
				else if (running()) say('Идёт тест: ' + (st.index || 0) + ' из ' + (st.total || 0) + (st.current ? ' · ' + labelOf(st.current) : '') + ' · ' + Math.floor((Date.now() - startedAt) / 1000) + ' с');
				else if (st.done && st.rc === 130) say('Тест остановлен. Показаны частичные результаты.');
				else if (st.done) say('Тест завершён (' + modeLabel(st.mode) + '): проверено стратегий ' + (st.total || 0) + ', найдено рабочих ' + (st.results || []).filter(function(r) { return r.ok > 0; }).length + '.');
				else say('');
				var lg = String(st.log || '');
				pre.style.display = lg ? 'block' : 'none';
				pre.textContent = lg.split('\n').slice(-18).join('\n');
				pre.scrollTop = pre.scrollHeight;
				resBox.innerHTML = '';
				var rs = st.results || [];
				if (!rs.length) return;
				var best = rs[0];
				if (best && best.name !== 'current') {
					resBox.appendChild(E('div', { 'style': 'margin-top:8px;padding:8px 0;border-top:1px solid rgba(128,128,128,.25)' }, [
						E('p', { 'class': 'zm-hint' }, 'Лучшая стратегия: ' + labelOf(best.name) + ' (' + best.ok + ' из ' + best.total + ' сайтов)'),
						E('button', { 'class': 'cbi-button cbi-button-positive', 'click': function() { doApply(best.name); } }, 'Применить лучшую')
					]));
				}
				resBox.appendChild(E('p', { 'class': 'zm-hint', 'style': 'margin-top:6px' }, 'Результаты (от лучшей к худшей):'));
				rs.forEach(function(r, i) {
					var row = [
						E('span', { 'class': 'zm-hint', 'style': 'margin-right:8px' }, (i + 1) + '.'),
						E('b', {}, labelOf(r.name)),
						E('span', { 'class': 'zm-hint' }, ' → ' + r.ok + '/' + r.total)
					];
					if (r.name !== 'current') {
						row.push(E('button', { 'class': 'cbi-button cbi-button-action', 'style': 'margin-left:8px', 'click': function() { doApply(r.name); } }, 'Применить'));
					}
					resBox.appendChild(E('div', { 'style': 'padding:6px 0;border-top:1px solid rgba(128,128,128,.2);display:flex;align-items:center;flex-wrap:wrap;gap:4px' }, row));
				});
			}
			function applyState(s) {
				var wasRun = running();
				st = s || {};
				if (running() && !wasRun) startedAt = Date.now();
				if (!running()) startedAt = 0;
				if (st.mode && !running() && !st.done) modeSel.value = st.mode;
				drawResults();
				sync();
			}
			function load() {
				return z2tStatus().then(applyState, function() { say('Роутер не ответил', true); });
			}
			function doStart() {
				if (busy) return;
				busy = true; sync();
				var sc = (scopeOn && mode !== 'current') ? 'on' : 'all';
				z2tStart(mode, sc, mode === 'custom' ? parseDomains().join(' ') : '').then(function(res) {
					busy = false;
					if (res && res.error) { say(res.error, true); zm.toast(res.error, 'error'); sync(); return; }
					zm.toast('Тест стратегий запущен', 'info');
					startedAt = Date.now();
					load();
				}, function() { busy = false; sync(); zm.toast('Роутер не ответил', 'error'); });
			}
			function doStop() {
				if (busy) return;
				busy = true; sync();
				z2tStop().then(function(res) {
					busy = false;
					if (res && res.error) { say(res.error, true); zm.toast(res.error, 'error'); sync(); return; }
					zm.toast('Тест остановлен', 'info');
					zm.changed({ svc: 'zapret2' });
					load();
				}, function() { busy = false; sync(); zm.toast('Роутер не ответил', 'error'); });
			}
			function doApply(name) {
				if (busy) return;
				var q = exclusive
					? 'Включить «' + labelOf(name) + '» вместо других стратегий этой же категории (стратегии других категорий и UDP/QUIC не трогаются) и перезапустить Zapret2?'
					: 'Включить «' + labelOf(name) + '» дополнительно к текущим стратегиям и перезапустить Zapret2?';
				zm.ask(q).then(function(ok) {
					if (!ok) return;
					busy = true; sync();
					z2tApply(name, exclusive ? '1' : '0').then(function(res) {
						busy = false;
						if (res && res.error) { say(res.error, true); zm.toast(res.error, 'error'); sync(); return; }
						zm.toast('Стратегия «' + labelOf(name) + '» применена', 'info');
						zm.changed({ svc: 'zapret2' });
						if (view.z2StratLoad) view.z2StratLoad();
						load();
					}, function() { busy = false; sync(); zm.toast('Роутер не ответил', 'error'); });
				});
			}
			function doClear() {
				if (busy) return;
				busy = true; sync();
				z2tClear().then(function(res) {
					busy = false;
					if (res && res.error) { say(res.error, true); zm.toast(res.error, 'error'); sync(); return; }
					zm.toast('Результаты очищены', 'info');
					load();
				}, function() { busy = false; sync(); zm.toast('Роутер не ответил', 'error'); });
			}
			view.z2TestLoad = function() { load(); };
			timer = setInterval(function() {
				if (!document.body.contains(node)) { clearInterval(timer); timer = null; return; }
				load();
			}, 2000);
			load();
			return node;
		}


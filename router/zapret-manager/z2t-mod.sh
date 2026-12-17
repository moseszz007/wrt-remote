
# WRT-Remote z2t: тест стратегий Zapret2 (перебор UCI-стратегий по сайтам)
Z2T_DIR="/opt/zapret-manager-luci/state/z2test"
Z2T_WORKER="/opt/zapret-manager-luci/z2t-worker.sh"
Z2T_INIT="/etc/init.d/zapret2"
Z2T_CONF="/etc/config/zapret2"

_z2t_run() {
	local p
	[ -f "$Z2T_DIR/run.pid" ] || return 1
	p="$(cat "$Z2T_DIR/run.pid" 2>/dev/null)"
	[ -n "$p" ] && kill -0 "$p" 2>/dev/null
}

_z2t_restore() {
	local n en t
	[ -s "$Z2T_DIR/backup" ] || return 0
	while IFS='|' read -r n en; do
		[ -n "$n" ] || continue
		uci -q set "zapret2.$n.enabled=$en" 2>/dev/null
	done < "$Z2T_DIR/backup"
	uci commit zapret2 >/dev/null 2>&1
	[ -f "$Z2T_INIT" ] && "$Z2T_INIT" restart >/dev/null 2>&1 </dev/null
	rm -f "$Z2T_DIR/backup"
	return 0
}

z2t_status() {
	local avail=false run=false done=false rc="" rcq="null" error="" log="" results="" sep="" mode="" scope="" idx=0 total=0 cur="" pok=0 ptot=0
	local pdir="$Z2T_DIR" n ok tot rcnum
	[ -x "$Z2T_WORKER" ] && [ -f "$Z2T_INIT" ] && avail=true
	_z2t_run && run=true
	[ -f "$pdir/done" ] && [ "$run" = false ] && done=true
	[ -f "$pdir/rc" ] && rc="$(tr -dc '0-9' < "$pdir/rc" 2>/dev/null)"
	[ -n "$rc" ] && rcq="$rc"
	if [ -f "$pdir/meta" ]; then
		mode="$(sed -n "s/^MODE='\([a-z]*\)'$/\1/p" "$pdir/meta" | head -n1)"
		scope="$(sed -n "s/^SCOPE='\([a-z]*\)'$/\1/p" "$pdir/meta" | head -n1)"
	fi
	if [ -f "$pdir/progress" ]; then
		IFS='|' read -r idx total cur < "$pdir/progress"
		case "$idx" in ''|*[!0-9]*) idx=0 ;; esac
		case "$total" in ''|*[!0-9]*) total=0 ;; esac
	fi
	if [ -f "$pdir/results" ]; then
		while IFS='|' read -r n ok tot; do
			[ -n "$n" ] || continue
			case "$ok" in ''|*[!0-9]*) ok=0 ;; esac
			case "$tot" in ''|*[!0-9]*) tot=0 ;; esac
			results="$results$sep{\"name\":\"$(esc "$n")\",\"ok\":$ok,\"total\":$tot}"
			sep=","
		done < "$pdir/results"
	fi
	[ -f "$pdir/log" ] && log="$(tail -c 3000 "$pdir/log" 2>/dev/null)"
	if [ "$avail" = false ]; then error="тест стратегий Zapret2 не установлен — запустите install.sh"
	elif $done && [ -n "$rc" ] && [ "$rc" != "0" ] && [ "$rc" != "130" ]; then
		error="тест завершился с ошибкой (код $rc)"
	elif $done && [ "$rc" = "130" ]; then
		error=null
	fi
	[ "$error" = "null" ] && error=""
	printf '{"available":%s,"running":%s,"done":%s,"rc":%s,"mode":"%s","scope":"%s","index":%s,"total":%s,"current":"%s","progress_ok":%s,"progress_total":%s,"results":[%s],"log":"%s","error":%s}\n' \
		"$avail" "$run" "$done" "$rcq" "$(esc "$mode")" "$(esc "$scope")" "${idx:-0}" "${total:-0}" "$(esc "$cur")" 0 0 "$results" "$(esc_ml "$log")" \
		"$(if [ -n "$error" ]; then printf '"%s"' "$(esc "$error")"; else printf 'null'; fi)"
}

z2t_start() {
	local mode="$1" scope="${2:-all}" domains="$3" d ndom=0 wd
	[ -x "$Z2T_WORKER" ] && [ -f "$Z2T_INIT" ] && [ -f "$Z2T_CONF" ] || { echo '{"error":"тест стратегий Zapret2 не установлен — запустите install.sh"}'; return 1; }
	_z2t_run && { echo '{"error":"тест уже идёт"}'; return 1; }
	case "$mode" in all|youtube|discord|custom|current) ;; *) echo '{"error":"неверный режим теста"}'; return 1 ;; esac
	case "$scope" in all|on) ;; *) scope=all ;; esac
	mkdir -p "$Z2T_DIR"
	# если прошлый запуск был прерван — сначала вернуть исходные enabled
	_z2t_restore
	if [ "$mode" = "custom" ]; then
		wd="$(printf '%s' "$domains" | tr ',\r\n\t' '    ')"
		: > "$Z2T_DIR/domains"
		for d in $wd; do
			d="$(printf '%s' "$d" | tr 'A-Z' 'a-z')"
			[ -n "$d" ] || continue
			if [ "${#d}" -gt 253 ] || ! printf '%s' "$d" | grep -qE '^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$'; then
				printf '{"error":"некорректный домен: %s"}\n' "$(esc "$d")"; return 1
			fi
			ndom=$((ndom + 1))
			[ "$ndom" -le 50 ] || { echo '{"error":"слишком много доменов (не больше 50)"}'; return 1; }
			printf '%s ' "$d" >> "$Z2T_DIR/domains"
		done
		[ "$ndom" -gt 0 ] || { echo '{"error":"укажите хотя бы один домен для теста"}'; return 1; }
	fi
	if [ "$mode" != "current" ]; then
		[ "$(uci -q show zapret2 2>/dev/null | grep -c '=strategy$')" -gt 0 ] || { echo '{"error":"в конфиге Zapret2 нет стратегий"}'; return 1; }
	fi
	rm -f "$Z2T_DIR/results" "$Z2T_DIR/log" "$Z2T_DIR/progress" "$Z2T_DIR/rc" "$Z2T_DIR/done" "$Z2T_DIR/stop" "$Z2T_DIR/run.pid"
	printf "MODE='%s'\nSCOPE='%s'\n" "$mode" "$scope" > "$Z2T_DIR/meta"
	nohup sh "$Z2T_WORKER" >/dev/null 2>&1 </dev/null &
	echo '{"ok":true,"started":true}'
}

z2t_stop() {
	local i=0 p
	if ! _z2t_run; then
		rm -f "$Z2T_DIR/stop"
		echo '{"ok":true}'
		return 0
	fi
	: > "$Z2T_DIR/stop"
	while [ "$i" -lt 30 ]; do
		_z2t_run || break
		sleep 0.5
		i=$((i + 1))
	done
	if _z2t_run; then
		p="$(cat "$Z2T_DIR/run.pid" 2>/dev/null)"
		[ -n "$p" ] && kill -9 "$p" 2>/dev/null
		_z2t_restore
		rm -f "$Z2T_DIR/stop" "$Z2T_DIR/backup"
		echo 130 > "$Z2T_DIR/rc"
		touch "$Z2T_DIR/done"
		rm -f "$Z2T_DIR/run.pid"
	fi
	echo '{"ok":true}'
}

z2t_apply() {
	local name="$1" excl="$2" n en
	[ -f "$Z2T_CONF" ] || { echo '{"error":"Zapret2 не установлен — нет /etc/config/zapret2"}'; return 1; }
	_z2t_run && { echo '{"error":"идёт тест стратегий — дождитесь окончания"}'; return 1; }
	case "$name" in ''|*[!A-Za-z0-9_.-]*) echo '{"error":"неверное имя стратегии"}'; return 1 ;; esac
	uci -q show zapret2 2>/dev/null | grep -qx "zapret2.$name=strategy" || { echo '{"error":"стратегия не найдена в конфиге Zapret2"}'; return 1; }
	if [ "$excl" = "1" ]; then
		for n in $(uci -q show zapret2 2>/dev/null | sed -n 's/^zapret2\.\([^.=]*\)=strategy$/\1/p'); do
			[ "$n" = "$name" ] && continue
			[ "$(uci -q get "zapret2.$n.enabled" 2>/dev/null)" = "0" ] && continue
			uci -q set "zapret2.$n.enabled=0" 2>/dev/null
		done
	fi
	uci -q set "zapret2.$name.enabled=1" || { echo '{"error":"не удалось включить стратегию"}'; return 1; }
	uci commit zapret2 || { echo '{"error":"не удалось сохранить конфиг Zapret2"}'; return 1; }
	[ -f "$Z2T_INIT" ] && "$Z2T_INIT" restart >/dev/null 2>&1 </dev/null
	printf '{"ok":true,"section":"%s"}\n' "$(esc "$name")"
}

z2t_clear() {
	_z2t_run && { echo '{"error":"идёт тест — сначала остановите его"}'; return 1; }
	rm -f "$Z2T_DIR/results" "$Z2T_DIR/log" "$Z2T_DIR/progress" "$Z2T_DIR/rc" "$Z2T_DIR/done" "$Z2T_DIR/meta" "$Z2T_DIR/domains"
	echo '{"ok":true}'
}

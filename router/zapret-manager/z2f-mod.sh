
# WRT-Remote z2f: автоподбор стратегий Zapret2 через zapret2-finder
Z2F_OUT="/tmp/wrt-z2f.out"
Z2F_RC="/tmp/wrt-z2f.rc"
Z2F_DONE="/tmp/wrt-z2f.done"
Z2F_BIN="/opt/zapret2/zapret2-finder"
Z2F_INIT="/etc/init.d/zapret2"
Z2F_CONF="/etc/config/zapret2"

_z2f_avail() { [ -x "$Z2F_BIN" ] && [ -f "$Z2F_INIT" ]; }
_z2f_run() { pidof zapret2-finder >/dev/null 2>&1 || pgrep -f '^/opt/zapret2/zapret2-finder' >/dev/null 2>&1; }
_z2f_kill() {
	local p
	for p in $(pidof zapret2-finder 2>/dev/null) $(pgrep -f '^/opt/zapret2/zapret2-finder' 2>/dev/null); do kill "$p" 2>/dev/null; done
	sleep 1
	for p in $(pidof zapret2-finder 2>/dev/null) $(pgrep -f '^/opt/zapret2/zapret2-finder' 2>/dev/null); do kill -9 "$p" 2>/dev/null; done
	for p in $(ps w | awk '/nfqws2/ && /--qnum=/ && !/awk/ {print $1}'); do kill -9 "$p" 2>/dev/null; done
}
_z2f_clean_tbl() {
	local t
	for t in $(nft list tables 2>/dev/null | awk '/zapret2_finder_/ {print $3}'); do nft delete table inet "$t" 2>/dev/null; done
}

z2f_status() {
	local avail=false run=false done=false rc="" total=0 results="" sep="" error="" log="" fx tt st rcq="null" total_clean
	_z2f_avail && avail=true
	_z2f_run && run=true
	[ -f "$Z2F_DONE" ] && done=true
	if [ -f "$Z2F_RC" ]; then rc="$(tr -dc '0-9' < "$Z2F_RC" 2>/dev/null)"; fi
	if [ -n "$rc" ] && [ "$rc" -ge 128 ] 2>/dev/null; then
		# подбор отменён (убит сигналом) — прибираем и показываем как простой
		rm -f "$Z2F_RC" "$Z2F_DONE" "$Z2F_OUT"
		rc=""; done=false
	fi
	if [ -f "$Z2F_OUT" ]; then
		log="$(awk '/^\{/{exit} {print}' "$Z2F_OUT" 2>/dev/null | tail -c 2000)"
		total="$(sed -n 's/^[[:space:]]*"total_hosts":[[:space:]]*\([0-9][0-9]*\).*/\1/p' "$Z2F_OUT" | head -n1)"
		[ -n "$total" ] || total=0
		while IFS='|' read -r fx tt st; do
			[ -n "$st" ] || continue
			results="$results$sep{\"fixed\":${fx:-0},\"total\":${tt:-0},\"strategy\":\"$(esc "$st")\"}"
			sep=","
		done <<Z2F_EOF
$(sed -n 's/^[[:space:]]*{ *"fixed": *\([0-9][0-9]*\), *"total": *\([0-9][0-9]*\), *"strategy": *"\(.*\)"}.*$/\1|\2|\3/p' "$Z2F_OUT")
Z2F_EOF
	fi
	[ -n "$rc" ] && rcq="$rc"
	if ! $avail; then error="zapret2-finder не найден — установите Zapret2"
	elif $done && [ -n "$rc" ] && [ "$rc" != "0" ] && [ -z "$results" ]; then error="zapret2-finder завершился с ошибкой (код $rc)"; fi
	total_clean="${total:-0}"
	printf '{"available":%s,"running":%s,"done":%s,"rc":%s,"total_hosts":%s,"results":[%s],"log":"%s","error":%s}\n' \
		"$avail" "$run" "$done" "$rcq" "$total_clean" "$results" "$(esc_ml "$log")" "$(if [ -n "$error" ]; then printf '"%s"' "$(esc "$error")"; else printf 'null'; fi)"
}

z2f_start() {
	local builtin="$1" domains="$2" level="$3" jobs="$4" timeout="$5" maxfound="$6"
	local args="-j" d ndom=0 wd
	_z2f_avail || { echo '{"error":"zapret2-finder не найден — установите Zapret2"}'; return 1; }
	_z2f_run && { echo '{"error":"подбор уже идёт"}'; return 1; }
	case "$level" in veryquick|quick|standard|force) ;; *) echo '{"error":"неверный уровень подбора"}'; return 1 ;; esac
	case "$jobs" in ''|*[!0-9]*) jobs=24 ;; esac
	[ "$jobs" -ge 1 ] 2>/dev/null && [ "$jobs" -le 64 ] 2>/dev/null || jobs=24
	case "$timeout" in ''|*[!0-9]*) timeout=3 ;; esac
	[ "$timeout" -ge 1 ] 2>/dev/null && [ "$timeout" -le 30 ] 2>/dev/null || timeout=3
	case "$maxfound" in ''|*[!0-9]*) maxfound=5 ;; esac
	[ "$maxfound" -ge 1 ] 2>/dev/null && [ "$maxfound" -le 20 ] 2>/dev/null || maxfound=5
	[ "$builtin" = 1 ] && args="$args --builtin"
	wd="$(printf '%s' "$domains" | tr ',\r\n\t' '    ')"
	for d in $wd; do
		d="$(printf '%s' "$d" | tr 'A-Z' 'a-z')"
		[ -n "$d" ] || continue
		if [ "${#d}" -gt 253 ] || ! printf '%s' "$d" | grep -qE '^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$'; then
			printf '{"error":"некорректный домен: %s"}\n' "$(esc "$d")"; return 1
		fi
		ndom=$((ndom + 1))
		[ "$ndom" -le 50 ] || { echo '{"error":"слишком много доменов (не больше 50)"}'; return 1; }
		args="$args -d $d"
	done
	if [ "$builtin" != 1 ] && [ "$ndom" = 0 ]; then echo '{"error":"укажите домены или включите встроенный список"}'; return 1; fi
	args="$args --scan $level --jobs $jobs --timeout $timeout --max-found $maxfound"
	rm -f "$Z2F_OUT" "$Z2F_RC" "$Z2F_DONE"
	nohup sh -c "$Z2F_BIN $args > $Z2F_OUT 2>&1; rc=\$?; if [ \$rc -ge 128 ]; then rm -f $Z2F_OUT $Z2F_RC $Z2F_DONE; else echo \$rc > $Z2F_RC; fi; sleep 1; $Z2F_INIT restart >/dev/null 2>&1; [ -f $Z2F_RC ] && touch $Z2F_DONE" >/dev/null 2>&1 </dev/null &
	echo '{"ok":true,"started":true}'
}

z2f_stop() {
	_z2f_kill
	sleep 1
	_z2f_clean_tbl
	rm -f "$Z2F_OUT" "$Z2F_RC" "$Z2F_DONE"
	[ -f "$Z2F_INIT" ] && "$Z2F_INIT" restart >/dev/null 2>&1 </dev/null
	echo '{"ok":true}'
}

z2f_apply() {
	local raw="$1" excl="$2" clean name sec path pth cand
	[ -f "$Z2F_CONF" ] || { echo '{"error":"Zapret2 не установлен — нет /etc/config/zapret2"}'; return 1; }
	clean="$(printf '%s' "$raw" | tr '\r\n' '  ' | sed 's/[[:space:]]\+/ /g; s/^ //; s/ $//')"
	[ -n "$clean" ] || { echo '{"error":"пустая стратегия"}'; return 1; }
	printf '%s' "$clean" | grep -qE '^[A-Za-z0-9_=:.,/@+ -]+$' || { echo '{"error":"некорректная стратегия"}'; return 1; }
	for name in $(printf '%s' "$clean" | grep -oE 'blob=[A-Za-z0-9_][A-Za-z0-9_.-]*' | sed 's/^blob=//' | awk '!s[$0]++'); do
		case "$name" in fake_default_*) continue ;; esac
		if [ "$(uci -q get "zapret2.$name" 2>/dev/null)" = "blob" ]; then
			uci set "zapret2.$name.enabled=1"
			continue
		fi
		path=""
		for sec in $(uci -q show zapret2 2>/dev/null | sed -n "s/^zapret2\.\([^.=]*\)=blob$/\1/p"); do
			pth="$(uci -q get "zapret2.$sec.path" 2>/dev/null)"
			case "$pth" in */"$name".bin|*/"$name") path="$pth"; break ;; esac
		done
		if [ -z "$path" ]; then
			for cand in "/opt/zapret2/files/fake/$name.bin" "/opt/zapret2/files/fake/$name"; do
				[ -f "$cand" ] && { path="$cand"; break; }
			done
		fi
		[ -n "$path" ] || { printf '{"error":"не найден blob %s"}\n' "$(esc "$name")"; return 1; }
		uci -q set "zapret2.$name=blob" || { echo '{"error":"не удалось добавить blob в конфиг"}'; return 1; }
		uci set "zapret2.$name.path=$path"
		uci set "zapret2.$name.enabled=1"
	done
	if [ "$excl" = 1 ]; then
		for sec in $(uci -q show zapret2 2>/dev/null | sed -n "s/^zapret2\.\([^.=]*\)=strategy$/\1/p"); do
			[ "$sec" = "wrt_finder" ] && continue
			[ "$(uci -q get "zapret2.$sec.enabled" 2>/dev/null)" = "0" ] && continue
			uci set "zapret2.$sec.enabled=0"
		done
	fi
	uci -q delete zapret2.wrt_finder 2>/dev/null
	uci set zapret2.wrt_finder=strategy || { echo '{"error":"не удалось записать стратегию"}'; return 1; }
	uci set zapret2.wrt_finder.enabled=1
	uci set zapret2.wrt_finder.port=80,443
	uci -q delete zapret2.wrt_finder.protocol 2>/dev/null; uci add_list zapret2.wrt_finder.protocol=tcp >/dev/null
	uci -q delete zapret2.wrt_finder.filter_l3 2>/dev/null; uci add_list zapret2.wrt_finder.filter_l3=ipv4 >/dev/null
	uci -q delete zapret2.wrt_finder.filter_l7 2>/dev/null
	uci add_list zapret2.wrt_finder.filter_l7=tls >/dev/null
	uci add_list zapret2.wrt_finder.filter_l7=http >/dev/null
	uci set "zapret2.wrt_finder.script=$clean"
	uci commit zapret2 || { echo '{"error":"не удалось сохранить конфиг Zapret2"}'; return 1; }
	[ -f "$Z2F_INIT" ] && "$Z2F_INIT" restart >/dev/null 2>&1 </dev/null
	echo '{"ok":true,"section":"wrt_finder"}'
}

z2f_remove() {
	[ -f "$Z2F_CONF" ] || { echo '{"error":"Zapret2 не установлен"}'; return 1; }
	uci -q delete zapret2.wrt_finder 2>/dev/null
	uci commit zapret2 || { echo '{"error":"не удалось сохранить конфиг Zapret2"}'; return 1; }
	[ -f "$Z2F_INIT" ] && "$Z2F_INIT" restart >/dev/null 2>&1 </dev/null
	echo '{"ok":true}'
}

#!/bin/sh
# WRT Remote: фоновый тест стратегий Zapret2 (z2t).
# Перебирает `config strategy` из /etc/config/zapret2: временно включает одну,
# перезапускает zapret2, проверяет доступность сайтов (curl с роутера),
# затем восстанавливает исходные enabled и сортирует результаты.
Z=/opt/zapret-manager-luci/state/z2test
INIT=/etc/init.d/zapret2
LOG="$Z/log"
RES="$Z/results"
PRG="$Z/progress"
BAK="$Z/backup"
STOP="$Z/stop"
DONE="$Z/done"
TMP="$Z/tmp"
SUITE_URL="https://raw.githubusercontent.com/hyperion-cs/dpi-checkers/refs/heads/main/ru/tcp-16-20/suite.v2.json"
DISCORD_DOMAINS="discord.com discordapp.com discord.gg discord.media discordapp.net cdn.discordapp.com media.discordapp.net gateway.discord.gg images-ext-1.discordapp.net support.discord.com"
YT_DOMAINS="youtu.be youtube.com i.ytimg.com i9.ytimg.com yt3.ggpht.com yt4.ggpht.com googleapis.com jnn-pa.googleapis.com googleusercontent.com signaler-pa.youtube.com youtubei.googleapis.com manifest.googlevideo.com yt3.googleusercontent.com rr4---sn-q4flrnsl.googlevideo.com rr5---sn-n8v7knez.googlevideo.com rr2---sn-q4fl6ndl.googlevideo.com rr1---sn-q4fl6n6y.googlevideo.com rr1---sn-4axm-n8vs.googlevideo.com rr2---sn-hgn7ynek.googlevideo.com rr14---sn-n8v7kn7r.googlevideo.com rr16---sn-axq7sn76.googlevideo.com rr4---sn-jvhnu5g-c35d.googlevideo.com rr1---sn-8ph2xajvh-5xge.googlevideo.com rr1---sn-xguxaxjvh-gufl.googlevideo.com rr1---sn-gvnuxaxjvh-5gie.googlevideo.com rr1---sn-gvnuxaxjvh-o8ge.googlevideo.com rr5---sn-gvnuxaxjvh-n8vk.googlevideo.com rr10---sn-gvnuxaxjvh-304z.googlevideo.com rr12---sn-gvnuxaxjvh-bvwz.googlevideo.com rr1---sn-ug5onuxaxjvh-p3ul.googlevideo.com rr1---sn-ug5onuxaxjvh-n8v6.googlevideo.com rr1---sn-u5uuxaxjvhg0-ocje.googlevideo.com"

mkdir -p "$Z"
echo $$ > "$Z/run.pid"
rm -f "$DONE" "$STOP" "$Z/rc"
: > "$LOG"; : > "$RES"; : > "$PRG"; : > "$TMP.urls"

log() { printf '%s\n' "$*" >> "$LOG"; }

MODE="all"; SCOPE="all"
[ -f "$Z/meta" ] && . "$Z/meta"

get_strategies() { uci -q show zapret2 2>/dev/null | sed -n 's/^zapret2\.\([^.=]*\)=strategy$/\1/p'; }

build_urls() {
	: > "$TMP.urls"
	case "$MODE" in
		all)
			cat >> "$TMP.urls" <<'EOF'
gosuslugi.ru|https://www.gosuslugi.ru
esia.gosuslugi.ru|https://esia.gosuslugi.ru
nalog.ru|https://nalog.ru
lkfl2.nalog.ru|https://lkfl2.nalog.ru
rutube.ru|https://rutube.ru
ntc.party|https://ntc.party/
instagram.com|https://instagram.com
facebook.com|https://facebook.com
rutracker.org|https://rutracker.org
nnmclub.to|https://nnmclub.to
rutor.info|https://rutor.info
openwrt.org|https://openwrt.org
discord.com|https://discord.com
x.com|https://x.com
forum.ru-board.com|https://forum.ru-board.com
play.google.com|https://play.google.com
downloads.openwrt.org|https://downloads.openwrt.org
EOF
			curl -fsSL --connect-timeout 6 --max-time 12 "$SUITE_URL" 2>/dev/null \
				| sed -n 's/.*"id":[[:space:]]*"\([^"]*\)".*"host":[[:space:]]*"\([^"]*\)".*/\1|\2/p' >> "$TMP.urls"
			;;
		youtube)
			for d in $YT_DOMAINS; do printf '%s|https://%s/\n' "$d" "$d" >> "$TMP.urls"; done
			;;
		discord)
			for d in $DISCORD_DOMAINS; do printf '%s|https://%s/\n' "$d" "$d" >> "$TMP.urls"; done
			;;
		custom)
			for d in $(cat "$Z/domains" 2>/dev/null); do
				h="$(printf '%s' "$d" | sed 's#^[a-zA-Z]*://##; s#[/?#].*##')"
				[ -n "$h" ] && printf '%s|https://%s/\n' "$h" "$h" >> "$TMP.urls"
			done
			;;
	esac
	awk -F'|' 'NF >= 2 && $2 != "" && !s[$2]++ { print }' "$TMP.urls" > "$TMP.urls2" && mv "$TMP.urls2" "$TMP.urls"
}

check_all() {
	local okf="$TMP.ok" run=0 total=0 ok=0 text link
	: > "$okf"
	while IFS='|' read -r text link; do
		[ -n "$link" ] || continue
		[ -f "$STOP" ] && break
		total=$((total + 1))
		(
			curl -sL --connect-timeout 4 --max-time 6 --speed-time 3 --speed-limit 1 --range 0-65535 \
				-A "Mozilla/5.0 (Windows NT 10.0; Win64; x64) curl/8.0" -o /dev/null -w '%{time_connect}' "$link" >/dev/null 2>&1 \
				&& echo 1 >> "$okf"
		) &
		run=$((run + 1))
		if [ "$run" -ge 8 ]; then
			wait
			run=0
			[ -f "$STOP" ] && break
		fi
	done < "$TMP.urls"
	wait
	ok="$(wc -l < "$okf" 2>/dev/null | tr -d ' ')"
	[ -n "$ok" ] || ok=0
	echo "$ok $total"
}

apply_cfg() {
	uci commit zapret2 >/dev/null 2>&1
	"$INIT" restart >/dev/null 2>&1 </dev/null
	local i=0
	while [ "$i" -lt 12 ]; do
		pidof nfqws2 >/dev/null 2>&1 && break
		sleep 0.5
		i=$((i + 1))
	done
	sleep 0.5
}

restore_cfg() {
	local line n en
	[ -s "$BAK" ] || return 0
	while IFS='|' read -r n en; do
		[ -n "$n" ] || continue
		uci -q set "zapret2.$n.enabled=$en" 2>/dev/null
	done < "$BAK"
	uci commit zapret2 >/dev/null 2>&1
	"$INIT" restart >/dev/null 2>&1 </dev/null
	rm -f "$BAK"
}

finish() {
	# $1 = rc
	local raw
	raw="$RES.raw"
	if [ -s "$raw" ]; then
		awk -F'|' '{ printf "%d\t%s|%s|%s\n", $2, $1, $2, $3 }' "$raw" | sort -k1,1nr | cut -f2- > "$RES.s"
		mv -f "$RES.s" "$RES"
	fi
	rm -f "$raw" "$TMP.urls" "$TMP.urls2" "$TMP.ok" "$Z/candidates" "$Z/cand.raw"
	echo "$1" > "$Z/rc"
	touch "$DONE"
	rm -f "$Z/run.pid"
}

RAW="$RES.raw"
: > "$RAW"

if [ "$MODE" = "current" ]; then
	log "==> Проверка текущей конфигурации Zapret2"
	build_urls
	URLN="$(grep -c '|' "$TMP.urls" 2>/dev/null | tr -d ' ')"; [ -n "$URLN" ] || URLN=0
	if [ "$URLN" = 0 ]; then log "!! нет сайтов для проверки"; finish 2; exit 0; fi
	printf '1|1|Текущие стратегии\n' > "$PRG"
	set -- $(check_all)
	ok="$1"; tot="$2"
	echo "current|$ok|$tot" >> "$RAW"
	log "Текущие стратегии → $ok/$tot"
	finish 0
	exit 0
fi

build_urls
URLN="$(grep -c '|' "$TMP.urls" 2>/dev/null | tr -d ' ')"; [ -n "$URLN" ] || URLN=0
if [ "$URLN" = 0 ]; then log "!! нет сайтов для проверки"; finish 2; exit 0; fi
log "==> Сайтов для проверки: $URLN"

: > "$BAK"
for n in $(get_strategies); do
	en="$(uci -q get "zapret2.$n.enabled" 2>/dev/null)"
	[ "$en" = "0" ] && en=0 || en=1
	printf '%s|%s\n' "$n" "$en" >> "$BAK"
done
if [ "$SCOPE" = "on" ]; then
	awk -F'|' '$2 == 1 { print $1 }' "$BAK" > "$Z/cand.raw"
else
	cut -d'|' -f1 "$BAK" > "$Z/cand.raw"
fi

# Категория стратегии по её реальным фильтрам в UCI:
#   youtube — hostlist list_hosts_youtube (Yt, Yv*, YT_*, youtube)
#   discord — hostlist list_hosts_discord / filter_l7 discord / имя discord
#   games   — имя game*
#   service — DoH/DNS (не тестируем через curl)
#   general — общие (v*, V_circular, alt*, Default_*, MAIN_TLS_v1, Routerich_*, default)
#   udp     — только UDP/QUIC (curl проверяет TCP, такие пропускаем)
_z2t_classify() {
	local n="$1" proto hl h l7 nm eyt=0 edc=0
	proto="$(uci -q get "zapret2.$n.protocol" 2>/dev/null)"
	[ -n "$proto" ] || proto="tcp"
	case " $proto " in *" tcp "*) ;; *) echo udp; return 0 ;; esac
	hl="$(uci -q get "zapret2.$n.hostlist" 2>/dev/null)"
	for h in $hl; do
		[ -n "$(uci -q get "zapret2.$h.path" 2>/dev/null)" ] || continue
		case "$h" in
			list_hosts_youtube) eyt=1 ;;
			list_hosts_discord) edc=1 ;;
		esac
	done
	l7="$(uci -q get "zapret2.$n.filter_l7" 2>/dev/null | tr 'A-Z' 'a-z')"
	nm="$(printf '%s' "$n" | tr 'A-Z' 'a-z')"
	if [ "$eyt" = 1 ]; then echo youtube; return 0; fi
	if [ "$edc" = 1 ] || printf '%s' "$l7" | grep -qw discord || printf '%s' "$nm" | grep -q discord; then echo discord; return 0; fi
	if printf '%s' "$nm" | grep -q game; then echo games; return 0; fi
	if printf '%s' "$l7" | grep -qw dns || printf '%s' "$nm" | grep -q '^doh'; then echo service; return 0; fi
	echo general
}

case "$MODE" in
	youtube) TARGET=youtube ;;
	discord) TARGET=discord ;;
	*) TARGET=general ;;
esac
: > "$Z/candidates"
SKIP=0
SKIP_UDP=0
while IFS= read -r name; do
	[ -n "$name" ] || continue
	c="$(_z2t_classify "$name")"
	if [ "$c" = "$TARGET" ]; then
		printf '%s\n' "$name" >> "$Z/candidates"
	else
		SKIP=$((SKIP + 1))
		[ "$c" = "udp" ] && SKIP_UDP=$((SKIP_UDP + 1))
	fi
done < "$Z/cand.raw"
rm -f "$Z/cand.raw"
TOTAL="$(grep -c . "$Z/candidates" 2>/dev/null | tr -d ' ')"; [ -n "$TOTAL" ] || TOTAL=0
if [ "$TOTAL" = 0 ]; then
	log "!! в категории «$TARGET» нет подходящих стратегий для теста"
	restore_cfg
	finish 2
	exit 0
fi
case "$MODE" in
	all) log "==> Режим: все сайты · категория стратегий: общие (v/V/Default/…)" ;;
	youtube) log "==> Режим: YouTube · категория стратегий: YouTube (Yt/Yv/YT_*/youtube)" ;;
	discord) log "==> Режим: Discord · категория стратегий: Discord" ;;
	custom) log "==> Режим: свои сайты · категория стратегий: общие (v/V/Default/…)" ;;
esac
log "==> Кандидатов: $TOTAL$( [ "$SCOPE" = on ] && echo ' (только включённые)' )$( [ "$SKIP" -gt 0 ] && echo ", пропущено других: $SKIP (из них UDP/QUIC: $SKIP_UDP)" )"

# выключаем все стратегии перед перебором
for n in $(get_strategies); do
	en="$(uci -q get "zapret2.$n.enabled" 2>/dev/null)"
	[ "$en" = "0" ] && continue
	uci -q set "zapret2.$n.enabled=0" 2>/dev/null
done
uci commit zapret2 >/dev/null 2>&1

i=0
while IFS= read -r name; do
	[ -n "$name" ] || continue
	[ -f "$STOP" ] && break
	i=$((i + 1))
	printf '%s|%s|%s\n' "$i" "$TOTAL" "$name" > "$PRG"
	log "[$i/$TOTAL] $name"
	uci -q set "zapret2.$name.enabled=1" 2>/dev/null
	apply_cfg
	set -- $(check_all)
	ok="$1"; tot="$2"
	if [ -f "$STOP" ]; then
		uci -q set "zapret2.$name.enabled=0" 2>/dev/null
		break
	fi
	echo "$name|$ok|$tot" >> "$RAW"
	log "   $name → $ok/$tot"
	uci -q set "zapret2.$name.enabled=0" 2>/dev/null
done < "$Z/candidates"

restore_cfg
if [ -f "$STOP" ]; then
	log "==> Тест остановлен пользователем"
	finish 130
else
	log "==> Тест завершён, настройки Zapret2 восстановлены"
	finish 0
fi
exit 0

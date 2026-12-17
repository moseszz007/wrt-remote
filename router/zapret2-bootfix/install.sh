#!/bin/sh
# WRT Remote: фикс запуска Zapret2 после перезагрузки роутера (PPPoE/WAN).
#
# Причина: /etc/init.d/zapret2 стартует через 5 с после boot (START=99/99),
# а PPPoE/WAN поднимается позже. В момент старта default route ещё нет,
# скрипт zapret2 не определяет WAN-интерфейс, nft-сет `wanif` остаётся пустым,
# правила `oifname @wanif`/`iifname @wanif` не срабатывают — обход не работает,
# хотя nfqws2 запущен.
#
# Что делает (идемпотентно, оригинал в /root/wrt-z2f-backup):
#  1) добавляет в /etc/init.d/zapret2 команду reload_ifsets;
#  2) boot(): ждёт появления default route (до 180 с) перед start;
#  3) ставит hotplug /etc/hotplug.d/iface/90-zapret2 (ifup/ifdown → reload_ifsets);
#  4) сразу обновляет nft-сеты, если zapret2 уже запущен.
# Zapret Manager вызывает этот скрипт автоматически после установки/обновления
# Zapret2 (через /opt/zapret-manager-luci/z2-bootfix.sh).

INIT=/etc/init.d/zapret2
HP_SRC=/opt/zapret2/init.d/openwrt/90-zapret2
HP=/etc/hotplug.d/iface/90-zapret2
HK=/root/wrt-z2f-backup
ERR=0

[ -f "$INIT" ] || { echo "!! нет $INIT — Zapret2 не установлен"; exit 1; }

mkdir -p "$HK"
[ -f "$HK/etc_init.d_zapret2.orig" ] || cp -f "$INIT" "$HK/etc_init.d_zapret2.orig"

# 1) reload_ifsets
if ! grep -q "reload_ifsets" "$INIT"; then
	sed -i 's/^EXTRA_COMMANDS="status"$/EXTRA_COMMANDS="status reload_ifsets"/' "$INIT"
	awk '
		/^start\(\) \{$/ && !d {
			print "reload_ifsets() {"
			print "\t[ -x \"$ZAPRET_SCRIPT\" ] && \"$ZAPRET_SCRIPT\" reload_ifsets"
			print "}"
			print ""
			d = 1
		}
		{ print }
	' "$INIT" > "$INIT.tmp" && mv "$INIT.tmp" "$INIT" || ERR=1
	echo "· /etc/init.d/zapret2: reload_ifsets добавлен"
else
	echo "· /etc/init.d/zapret2: reload_ifsets уже есть"
fi

# 2) boot(): ждать default route (до 180 с)
if ! grep -q "grep -q '^default '" "$INIT"; then
	awk '
		function printboot() {
			print "boot() {"
			print "\t("
			print "\t\ti=0"
			print "\t\twhile [ \"$i\" -lt 180 ]; do"
			print "\t\t\tip route 2>/dev/null | grep -q '\''^default '\'' && break"
			print "\t\t\tsleep 1"
			print "\t\t\ti=$((i + 1))"
			print "\t\tdone"
			print "\t\tsleep 1"
			print "\t\tstart"
			print "\t) &"
			print "}"
		}
		/^boot\(\) \{$/ && !done {
			printboot()
			done = 1
			skip = 1
			next
		}
		skip {
			if ($0 == "}") { skip = 0 }
			next
		}
		{ print }
		END {
			if (!done) {
				print ""
				printboot()
			}
		}
	' "$INIT" > "$INIT.tmp" && mv "$INIT.tmp" "$INIT" || ERR=1
	chmod 755 "$INIT"
	sh -n "$INIT" || ERR=1
	echo "· /etc/init.d/zapret2: boot() ждёт default route"
else
	echo "· /etc/init.d/zapret2: boot() уже ждёт WAN"
fi

# 3) hotplug
if [ -f "$HP_SRC" ]; then
	cp -f "$HP_SRC" "$HP"
else
	cat > "$HP" <<'EOF'
#!/bin/sh
ZAPRET=/etc/init.d/zapret2
[ -n "$INTERFACE" ] && [ "$ACTION" = ifup -o "$ACTION" = ifdown ] && [ -x "$ZAPRET" ] && "$ZAPRET" enabled && {
	logger -t zapret reloading nftables ifsets due to $ACTION of $INTERFACE
	"$ZAPRET" reload_ifsets
}
EOF
fi
chmod 755 "$HP"
echo "· hotplug установлен: $HP"
sh -n "$HP" || ERR=1

if [ "$ERR" != 0 ]; then
	echo "!! ошибка при патче $INIT"
	exit 1
fi

# 4) применяем сейчас, если zapret2 уже запущен
if pgrep nfqws2 >/dev/null 2>&1; then
	"$INIT" reload_ifsets >/dev/null 2>&1
fi
echo "· zapret2-bootfix готов"

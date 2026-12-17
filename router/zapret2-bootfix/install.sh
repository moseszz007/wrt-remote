#!/bin/sh
# WRT Remote: фикс запуска Zapret2 после перезагрузки роутера.
#
# Причина проблемы: /etc/init.d/zapret2 стартует через 5 секунд после boot
# (START=99), а PPPoE/WAN на этом роутере поднимается позже (~1-2 минуты).
# В момент старта default route ещё нет, поэтому apt-скрипт zapret2 не может
# определить WAN-интерфейс и nft-сет `wanif` остаётся пустым. Правила
# `oifname @wanif` / `iifname @wanif` не срабатывают — обход не работает,
# хотя nfqws2 запущен и статус «running».
#
# Что делает этот скрипт (идемпотентно, оригинал в /root/wrt-z2f-backup):
#  1) добавляет в /etc/init.d/zapret2 команду reload_ifsets (вызывает
#     /opt/zapret2/init.d/openwrt/zapret2 reload_ifsets);
#  2) меняет boot(): ждёт появления default route (до 180 с) перед start;
#  3) ставит hotplug /etc/hotplug.d/iface/90-zapret2 — при ifup/ifdown
#     обновляет nft-сеты wanif/lanif (работает и при переподключении PPPoE).

INIT=/etc/init.d/zapret2
HP_SRC=/opt/zapret2/init.d/openwrt/90-zapret2
HP=/etc/hotplug.d/iface/90-zapret2
HK=/root/wrt-z2f-backup
ERR=0

[ -f "$INIT" ] || { echo "!! нет $INIT — Zapret2 не установлен"; exit 1; }

if ! grep -q "reload_ifsets" "$INIT"; then
	mkdir -p "$HK"
	[ -f "$HK/etc_init.d_zapret2.orig" ] || cp -f "$INIT" "$HK/etc_init.d_zapret2.orig"
	# 1) extra command
	sed -i 's/^EXTRA_COMMANDS="status"$/EXTRA_COMMANDS="status reload_ifsets"/' "$INIT"
	# 2) функция reload_ifsets перед start()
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
	# 3) boot(): ждать default route до 180 секунд
	awk '
		/^boot\(\) \{$/ && !d {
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
			d = 1
			skip = 1
			next
		}
		skip {
			if ($0 == "}") { skip = 0 }
			next
		}
		{ print }
	' "$INIT" > "$INIT.tmp" && mv "$INIT.tmp" "$INIT" || ERR=1
	chmod 755 "$INIT"
	echo "· /etc/init.d/zapret2: reload_ifsets и ожидание WAN в boot()"
else
	echo "· /etc/init.d/zapret2: уже пропатчен"
fi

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

if [ "$ERR" != 0 ]; then
	echo "!! ошибка при патче $INIT"
	exit 1
fi

# применяем прямо сейчас (если zapret2 уже запущен) и проверяем
if pgrep nfqws2 >/dev/null 2>&1; then
	"$INIT" reload_ifsets >/dev/null 2>&1
fi
sleep 1
echo "— nft set wanif —"
nft list set inet zapret2 wanif 2>&1 | head -8
echo "· готово"

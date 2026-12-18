#!/bin/sh
# WRT Remote: установка «Подбора стратегий Zapret2» (zapret2-finder) в веб-панель Zapret Manager.
# Запуск на роутере: sh install.sh   (рядом должны лежать z2f-mod.sh, z2f-rpc.js, z2f-card.js)
# Идемпотентно: повторный запуск ничего не дублирует. Оригиналы сохраняются в *.wrt-z2f.bak.

SRC="$(cd "$(dirname "$0")" && pwd)"
BE=/opt/zapret-manager-luci/backend.sh
MOD=/opt/zapret-manager-luci/mod/zapret.sh
RPCD=/usr/libexec/rpcd/zapret-manager
ACL=/usr/share/rpcd/acl.d/luci-app-zapret-manager.json
JS=/www/luci-static/resources/view/zapret-manager/zapret2.js
T=/tmp/z2f-install.$$
ERR=0
BK=/root/wrt-z2f-backup

for f in "$BE" "$MOD" "$RPCD" "$ACL" "$JS"; do
	[ -f "$f" ] || { echo "!! нет файла $f — Zapret Manager не установлен?"; exit 1; }
done
for f in z2f-mod.sh z2f-rpc.js z2f-card.js z2t-mod.sh z2t-rpc.js z2t-card.js z2t-worker.sh z2-bootfix.sh; do
	[ -f "$SRC/$f" ] || { echo "!! нет файла $SRC/$f"; exit 1; }
done

BK=/root/wrt-z2f-backup
backup() {
	local n
	mkdir -p "$BK"
	n="$(echo "$1" | sed 's#^/##; s#/#_#g')"
	[ -f "$BK/$n" ] || cp -f "$1" "$BK/$n"
}

# 1. mod/zapret.sh: функции z2f_* и z2t_* (блоки в конце файла; обновляем целиком)
backup "$MOD"
if grep -q "^# WRT-Remote z2f\|^# WRT-Remote z2t" "$MOD"; then
	awk '/^# WRT-Remote z2f|^# WRT-Remote z2t/ { exit } { print }' "$MOD" > "$T" && mv "$T" "$MOD" || ERR=1
fi
cat "$SRC/z2f-mod.sh" >> "$MOD" || ERR=1
cat "$SRC/z2t-mod.sh" >> "$MOD" || ERR=1
echo "· mod/zapret.sh: функции z2f/z2t обновлены"

# 1b. Автофикс запуска Zapret2 после установки/обновления через Zapret Manager:
#     после _do_install_zapret2_core вызываем z2-bootfix.sh (ждёт WAN в boot,
#     reload_ifsets, hotplug), иначе после ребута wanif пуст и обход не работает.
cp -f "$SRC/z2-bootfix.sh" /opt/zapret-manager-luci/z2-bootfix.sh || ERR=1
chmod 755 /opt/zapret-manager-luci/z2-bootfix.sh 2>/dev/null
if ! grep -q "z2-bootfix.sh" "$MOD"; then
	awk '
		/^[ \t]*_do_install_zapret2_core; rc=\$\?[ \t]*$/ && !d {
			print
			print "\t[ -f /opt/zapret-manager-luci/z2-bootfix.sh ] && sh /opt/zapret-manager-luci/z2-bootfix.sh >/dev/null 2>&1"
			d = 1
			next
		}
		{ print }
	' "$MOD" > "$T" && mv "$T" "$MOD" || ERR=1
	echo "· mod/zapret.sh: автофикс запуска Zapret2 после установки подключён"
else
	echo "· mod/zapret.sh: автофикс запуска Zapret2 уже подключён"
fi
[ -f /etc/init.d/zapret2 ] && sh /opt/zapret-manager-luci/z2-bootfix.sh >/dev/null 2>&1 || true

# 2. backend.sh: обёртки _zmL и case в _zm_run_cmd
if ! grep -q "z2f_status() { _zmL zapret" "$BE"; then
	backup "$BE"
	awk '
		{ print }
		index($0, "z2_blob_set() { _zmL zapret && z2_blob_set \"$@\"; }") == 1 && !d {
			print "z2f_status() { _zmL zapret && z2f_status \"$@\"; }"
			print "z2f_start() { _zmL zapret && z2f_start \"$@\"; }"
			print "z2f_stop() { _zmL zapret && z2f_stop \"$@\"; }"
			print "z2f_apply() { _zmL zapret && z2f_apply \"$@\"; }"
			print "z2f_remove() { _zmL zapret && z2f_remove \"$@\"; }"
			d = 1
		}
	' "$BE" > "$T" && mv "$T" "$BE" || ERR=1
	echo "· backend.sh: обёртки добавлены"
else
	echo "· backend.sh: обёртки уже есть"
fi

if ! grep -q "z2f_status)" "$BE"; then
	backup "$BE"
	awk '
		{ print }
		/^[ \t]*z2_blob_set\)[ \t]+z2_blob_set/ && !d {
			print "\tz2f_status)                                      z2f_status ;;"
			print "\tz2f_start)                                       z2f_start \"$1\" \"$2\" \"$3\" \"$4\" \"$5\" \"$6\" ;;"
			print "\tz2f_stop)                                        z2f_stop ;;"
			print "\tz2f_apply)                                       z2f_apply \"$1\" \"$2\" ;;"
			print "\tz2f_remove)                                      z2f_remove ;;"
			d = 1
		}
	' "$BE" > "$T" && mv "$T" "$BE" || ERR=1
	echo "· backend.sh: команды добавлены"
else
	echo "· backend.sh: команды уже есть"
fi

# 3. rpcd: список методов и диспетчер
if ! grep -q '"z2f_status"' "$RPCD"; then
	backup "$RPCD"
	awk '
		{ print }
		/json_add_object "z2_blob_set"/ && !d {
			print "\tjson_add_object \"z2f_status\";                   json_close_object"
			print "\tjson_add_object \"z2f_start\";                    json_add_string \"builtin\" \"string\"; json_add_string \"domains\" \"string\"; json_add_string \"level\" \"string\"; json_add_string \"jobs\" \"string\"; json_add_string \"timeout\" \"string\"; json_add_string \"maxfound\" \"string\"; json_close_object"
			print "\tjson_add_object \"z2f_stop\";                     json_close_object"
			print "\tjson_add_object \"z2f_apply\";                    json_add_string \"strategy\" \"string\"; json_add_string \"exclusive\" \"string\"; json_close_object"
			print "\tjson_add_object \"z2f_remove\";                   json_close_object"
			d = 1
		}
	' "$RPCD" > "$T" && mv "$T" "$RPCD" || ERR=1
	echo "· rpcd: методы в списке"
else
	echo "· rpcd: методы уже в списке"
fi
if ! grep -q "z2f_status)" "$RPCD"; then
	backup "$RPCD"
	awk '
		{ print }
		/^[ \t]*z2_blob_set\)[ \t]+json_get_var content content;/ && !d {
			print "\t\tz2f_status)              \"$BACKEND\" z2f_status ;;"
			print "\t\tz2f_start)               json_get_var builtin builtin; json_get_var domains domains; json_get_var level level; json_get_var jobs jobs; json_get_var timeout timeout; json_get_var maxfound maxfound; \"$BACKEND\" z2f_start \"$builtin\" \"$domains\" \"$level\" \"$jobs\" \"$timeout\" \"$maxfound\" ;;"
			print "\t\tz2f_stop)                \"$BACKEND\" z2f_stop ;;"
			print "\t\tz2f_apply)               json_get_var strategy strategy; json_get_var exclusive exclusive; \"$BACKEND\" z2f_apply \"$strategy\" \"$exclusive\" ;;"
			print "\t\tz2f_remove)              \"$BACKEND\" z2f_remove ;;"
			d = 1
		}
	' "$RPCD" > "$T" && mv "$T" "$RPCD" || ERR=1
	echo "· rpcd: диспетчер добавлен"
else
	echo "· rpcd: диспетчер уже есть"
fi

# 4. ACL
if ! grep -q '"z2f_status"' "$ACL"; then
	backup "$ACL"
	awk '
		{ print }
		/"z2_strat_block_get",/ && !r {
			print "\t\t\t\t\t\"z2f_status\","
			r = 1
		}
		/"z2_blob_check",/ && !w {
			print "\t\t\t\t\t\"z2f_start\","
			print "\t\t\t\t\t\"z2f_stop\","
			print "\t\t\t\t\t\"z2f_apply\","
			print "\t\t\t\t\t\"z2f_remove\","
			w = 1
		}
	' "$ACL" > "$T" && mv "$T" "$ACL" || ERR=1
	echo "· ACL: методы добавлены"
else
	echo "· ACL: уже есть"
fi

# 4b. z2t: тест стратегий Zapret2 (фоновый перебор UCI-стратегий)
cp -f "$SRC/z2t-worker.sh" /opt/zapret-manager-luci/z2t-worker.sh || ERR=1
chmod 755 /opt/zapret-manager-luci/z2t-worker.sh 2>/dev/null
echo "· z2t-worker.sh установлен"
if ! grep -q "z2t_status() { _zmL zapret" "$BE"; then
	backup "$BE"
	awk '
		{ print }
		index($0, "z2f_remove() { _zmL zapret && z2f_remove \"$@\"; }") == 1 && !d {
			print "z2t_status() { _zmL zapret && z2t_status \"$@\"; }"
			print "z2t_start() { _zmL zapret && z2t_start \"$@\"; }"
			print "z2t_stop() { _zmL zapret && z2t_stop \"$@\"; }"
			print "z2t_apply() { _zmL zapret && z2t_apply \"$@\"; }"
			print "z2t_clear() { _zmL zapret && z2t_clear \"$@\"; }"
			d = 1
		}
	' "$BE" > "$T" && mv "$T" "$BE" || ERR=1
	echo "· backend.sh: z2t-обёртки добавлены"
fi
if ! grep -q "z2t_status)" "$BE"; then
	backup "$BE"
	awk '
		{ print }
		/^[ \t]*z2f_remove\)[ \t]+z2f_remove/ && !d {
			print "\tz2t_status)                                      z2t_status ;;"
			print "\tz2t_start)                                       z2t_start \"$1\" \"$2\" \"$3\" ;;"
			print "\tz2t_stop)                                        z2t_stop ;;"
			print "\tz2t_apply)                                       z2t_apply \"$1\" \"$2\" ;;"
			print "\tz2t_clear)                                       z2t_clear ;;"
			d = 1
		}
	' "$BE" > "$T" && mv "$T" "$BE" || ERR=1
	echo "· backend.sh: z2t-команды добавлены"
fi
if ! grep -q '"z2t_status"' "$RPCD"; then
	backup "$RPCD"
	awk '
		{ print }
		/json_add_object "z2f_remove"/ && !d {
			print "\tjson_add_object \"z2t_status\";                   json_close_object"
			print "\tjson_add_object \"z2t_start\";                    json_add_string \"mode\" \"string\"; json_add_string \"scope\" \"string\"; json_add_string \"domains\" \"string\"; json_close_object"
			print "\tjson_add_object \"z2t_stop\";                     json_close_object"
			print "\tjson_add_object \"z2t_apply\";                    json_add_string \"name\" \"string\"; json_add_string \"exclusive\" \"string\"; json_close_object"
			print "\tjson_add_object \"z2t_clear\";                    json_close_object"
			d = 1
		}
	' "$RPCD" > "$T" && mv "$T" "$RPCD" || ERR=1
	echo "· rpcd: z2t-методы в списке"
fi
if ! grep -q "z2t_status)" "$RPCD"; then
	backup "$RPCD"
	awk '
		{ print }
		/^[ \t]*z2f_remove\)[ \t]+/ && !d {
			print "\t\tz2t_status)              \"$BACKEND\" z2t_status ;;"
			print "\t\tz2t_start)               json_get_var mode mode; json_get_var scope scope; json_get_var domains domains; \"$BACKEND\" z2t_start \"$mode\" \"$scope\" \"$domains\" ;;"
			print "\t\tz2t_stop)                \"$BACKEND\" z2t_stop ;;"
			print "\t\tz2t_apply)               json_get_var name name; json_get_var exclusive exclusive; \"$BACKEND\" z2t_apply \"$name\" \"$exclusive\" ;;"
			print "\t\tz2t_clear)               \"$BACKEND\" z2t_clear ;;"
			d = 1
		}
	' "$RPCD" > "$T" && mv "$T" "$RPCD" || ERR=1
	echo "· rpcd: z2t-диспетчер добавлен"
fi
if ! grep -q '"z2t_status"' "$ACL"; then
	backup "$ACL"
	awk '
		{ print }
		/"z2f_status",/ && !r {
			print "\t\t\t\t\t\"z2t_status\","
			r = 1
		}
		/"z2f_remove",/ && !w {
			print "\t\t\t\t\t\"z2t_start\","
			print "\t\t\t\t\t\"z2t_stop\","
			print "\t\t\t\t\t\"z2t_apply\","
			print "\t\t\t\t\t\"z2t_clear\","
			w = 1
		}
	' "$ACL" > "$T" && mv "$T" "$ACL" || ERR=1
	echo "· ACL: z2t-методы добавлены"
fi

# 5. JS: zapret2.js
# 5.0. require rpc: ровно одна строка сразу после require zapret-manager.common
#      и обязательно выше rpc.declare. Если вставить её после объявлений,
#      LuCI падает: ReferenceError: rpc is not defined.
awk '
	$0 == "'\''require rpc'\'';" { next }
	{ print }
	/require zapret-manager\.common as zm/ && !d {
		print "'\''require rpc'\'';"
		d = 1
	}
' "$JS" > "$T"
if ! cmp -s "$T" "$JS"; then
	backup "$JS"
	mv "$T" "$JS" || ERR=1
	echo "· zapret2.js: require rpc выставлен перед rpc.declare"
else
	rm -f "$T"
fi
# 5a. rpc-объявления после require
if ! grep -q "var z2fStatus = rpc.declare" "$JS"; then
	backup "$JS"
	awk -v F="$SRC/z2f-rpc.js" '
		/^'\''require rpc'\'';$/ && !d {
			print
			while ((getline l < F) > 0) print l
			close(F)
			d = 1
			next
		}
		{ print }
	' "$JS" > "$T" && mv "$T" "$JS" || ERR=1
	echo "· zapret2.js: rpc-объявления добавлены"
else
	echo "· zapret2.js: rpc-объявления уже есть"
fi
# 5a2. rpc-объявления z2t после блока z2f
if ! grep -q "var z2tStatus = rpc.declare" "$JS"; then
	backup "$JS"
	awk -v F="$SRC/z2t-rpc.js" '
		/var z2fRemove = rpc\.declare/ && !d {
			print
			while ((getline l < F) > 0) print l
			close(F)
			d = 1
			next
		}
		{ print }
	' "$JS" > "$T" && mv "$T" "$JS" || ERR=1
	echo "· zapret2.js: z2t rpc-объявления добавлены"
fi
# 5b. карточки (finder + тест стратегий) перед renderCards: вставить или заменить прежние версии
backup "$JS"
awk -v F1="$SRC/z2f-card.js" -v F2="$SRC/z2t-card.js" '
	/\/\* WRT-Remote z2f: карточка/ { skip = 1; next }
	/\/\* WRT-Remote z2t: карточка/ { skip = 1; next }
	/^\t\tfunction renderCards\(d\) \{/ {
		if (skip || !d) {
			while ((getline l < F1) > 0) print l
			close(F1)
			while ((getline l < F2) > 0) print l
			close(F2)
			skip = 0
			d = 1
		}
		print
		next
	}
	skip { next }
	{ print }
' "$JS" > "$T" && mv "$T" "$JS" || ERR=1
echo "· zapret2.js: карточки обновлены"
# 5c. вставка карточки в панель Zapret2 и обновление при открытии
if ! grep -q "view\.z2FinderCard" "$JS"; then
	awk '
		{ print }
		/if \(!view\.z2ConfCard\) view\.z2ConfCard = z2ConfCard\(view\);/ && !a {
			print "\t\t\t\tif (!view.z2FinderCard) view.z2FinderCard = z2FinderCard(view);"
			a = 1
		}
		/z2PanelBox\.appendChild\(view\.z2StratNode\);/ && !b {
			print "\t\t\t\tz2PanelBox.appendChild(view.z2FinderCard);"
			b = 1
		}
		/if \(z2Had && z2Reopen\) \{/ && !c {
			print "\t\t\t\t\tif (view.z2FinderLoad) view.z2FinderLoad();"
			c = 1
		}
	' "$JS" > "$T" && mv "$T" "$JS" || ERR=1
	echo "· zapret2.js: карточка подключена к панели"
else
	echo "· zapret2.js: карточка уже подключена"
fi
# 5d. подключение карточки теста стратегий
if ! grep -q "view\.z2TestCard" "$JS"; then
	awk '
		{ print }
		/if \(!view\.z2FinderCard\) view\.z2FinderCard = z2FinderCard\(view\);/ && !a {
			print "\t\t\t\tif (!view.z2TestCard) view.z2TestCard = z2StrategyTestCard(view);"
			a = 1
		}
		/z2PanelBox\.appendChild\(view\.z2FinderCard\);/ && !b {
			print "\t\t\t\tz2PanelBox.appendChild(view.z2TestCard);"
			b = 1
		}
		/if \(view\.z2FinderLoad\) view\.z2FinderLoad\(\);/ && !c {
			print "\t\t\t\t\tif (view.z2TestLoad) view.z2TestLoad();"
			c = 1
		}
	' "$JS" > "$T" && mv "$T" "$JS" || ERR=1
	echo "· zapret2.js: карточка теста подключена к панели"
else
	echo "· zapret2.js: карточка теста уже подключена"
fi

rm -f "$T"
chmod 755 "$BE" "$RPCD" 2>/dev/null
chmod 644 "$ACL" "$JS" 2>/dev/null

# 6. проверка целостности
fail=0
grep -q "z2f_status" "$MOD" || { echo "!! нет функций в mod/zapret.sh"; fail=1; }
grep -q "z2f_status() { _zmL zapret" "$BE" || { echo "!! нет обёрток в backend.sh"; fail=1; }
grep -q "z2f_start)" "$RPCD" || { echo "!! нет диспетчера в rpcd"; fail=1; }
grep -q '"z2f_apply"' "$ACL" || { echo "!! нет ACL"; fail=1; }
grep -q "z2FinderCard" "$JS" || { echo "!! нет карточки в zapret2.js"; fail=1; }
grep -q "view\.z2TestCard" "$JS" || { echo "!! нет карточки теста в zapret2.js"; fail=1; }
req_l="$(grep -n "^'require rpc';$" "$JS" 2>/dev/null | head -n 1 | cut -d: -f1)"
decl_l="$(grep -n "rpc\.declare" "$JS" 2>/dev/null | head -n 1 | cut -d: -f1)"
if [ -z "$req_l" ] || [ -z "$decl_l" ] || [ "$req_l" -ge "$decl_l" ]; then
	echo "!! в zapret2.js require rpc не выше rpc.declare (строка ${req_l:-?} против ${decl_l:-?}) — LuCI упадёт с rpc is not defined"; fail=1
fi
grep -q "z2t_status" "$MOD" || { echo "!! нет z2t-функций в mod/zapret.sh"; fail=1; }
grep -q "z2t_status() { _zmL zapret" "$BE" || { echo "!! нет z2t-обёрток в backend.sh"; fail=1; }
grep -q "z2t_start)" "$RPCD" || { echo "!! нет z2t-диспетчера в rpcd"; fail=1; }
grep -q '"z2t_apply"' "$ACL" || { echo "!! нет z2t ACL"; fail=1; }
[ -x /opt/zapret-manager-luci/z2t-worker.sh ] || { echo "!! нет z2t-worker.sh"; fail=1; }
grep -q "z2-bootfix.sh" "$MOD" || { echo "!! нет автофикса запуска Zapret2 в mod/zapret.sh"; fail=1; }
[ -x /opt/zapret-manager-luci/z2-bootfix.sh ] || { echo "!! нет z2-bootfix.sh"; fail=1; }
[ "$ERR" = 0 ] || fail=1
if [ "$fail" != 0 ]; then
	echo "!! установка завершилась с ошибкой (оригиналы: *.wrt-z2f.bak)"
	exit 1
fi

# 7. перезапуск rpcd и сброс кэша LuCI
rm -rf /tmp/luci-indexcache* /tmp/luci-modulecache* 2>/dev/null
/etc/init.d/rpcd restart >/dev/null 2>&1
sleep 1
echo "· rpcd перезапущен"
echo "— проверка метода —"
ubus -v list zapret-manager 2>/dev/null | grep -E 'z2[ft]_' || echo "!! методы не видны в ubus"
echo "— статус —"
ubus call zapret-manager z2f_status 2>&1 | head -c 600
echo
echo "Готово. Откройте LuCI → Zapret Manager → Zapret2 и обновите страницу (Ctrl+F5)."

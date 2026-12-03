#!/usr/bin/env bash
# =====================================================================
# scripts/tests/stand.test.sh — тесты scripts/stand.sh (issue #138).
#
# Что проверяем:
#   1. `stand.sh down` без файла состояния НЕ трогает дефолтный проект
#      `storeops` (ранее current_stand_id() подставлял его, и down сносил
#      чужой демо-стек);
#   2. `stand.sh up --fresh` без файла состояния не снимает `storeops`,
#      вызывает smoke через bash (файлы в git 100644 — прямой запуск даёт
#      Permission denied), пишет состояние ДО smoke (упавший стенд остаётся
#      снимаемым) и создаёт deploy/.env из .env.example на чистом клоне;
#   3. `stand.sh down` после упавшего `up` снимает именно свой стенд
#      (`-p stand-… down -v`) и удаляет файл состояния;
#   4. песочницы самого прогона удаляются из temp (issue #343: массив
#      SANDBOXES заполнялся в подпроцессе `$(new_sandbox)` и до cleanup не доходил).
#
# Запуск: bash scripts/tests/stand.test.sh
# Docker/curl/node не нужны — подменяются заглушками в PATH; smoke.sh
# настоящий (он и должен упасть: стучимся в несуществующий порт).
# =====================================================================
set -u

TESTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SCRIPTS_DIR="$(cd "$TESTS_DIR/.." && pwd)"
REPO_DIR="$(cd "$SCRIPTS_DIR/.." && pwd)"
STAND_SH="$SCRIPTS_DIR/stand.sh"
SMOKE_SH="$SCRIPTS_DIR/smoke.sh"

PASS=0
FAIL=0

ok()  { PASS=$((PASS + 1)); printf '  ok    %s\n' "$1"; }
bad() { FAIL=$((FAIL + 1)); printf '  FAIL  %s\n' "$1"; }

# Песочницы узнаются по PID скрипта в имени: new_sandbox вызывается через `$(…)`,
# то есть в подпроцессе — зарегистрировать папку в массиве родителя нельзя.
cleanup() {
  local d
  for d in "${TMPDIR:-/tmp}"/stand-test.$$.*; do [ -d "$d" ] && rm -rf "$d"; done
}
trap cleanup EXIT
# EXIT-трап bash не выполняется при гибели по TERM/HUP — выходим явно, чтобы cleanup сработал.
trap 'exit 143' TERM
trap 'exit 129' HUP

# new_sandbox — каталог с копией scripts/ (как в git: без execute-бита)
# и заглушками docker/curl/node в bin/. Печатает путь.
new_sandbox() {
  local d
  d="$(mktemp -d "${TMPDIR:-/tmp}/stand-test.$$.XXXXXX")"
  mkdir -p "$d/scripts" "$d/deploy" "$d/bin"
  cp "$STAND_SH" "$d/scripts/stand.sh"
  cp "$SMOKE_SH" "$d/scripts/smoke.sh"
  # deploy/.env.example — как в чистом клоне (в git); самого .env там нет
  cp "$REPO_DIR/deploy/.env.example" "$d/deploy/.env.example"

  # docker: пишет аргументы в $DOCKER_LOG, всегда успешно;
  # `compose … ps -q` ничего не печатает — «стенд не поднят».
  cat > "$d/bin/docker" <<'STUB'
#!/usr/bin/env bash
printf '%s\n' "$*" >> "$DOCKER_LOG"
exit 0
STUB

  # curl: «сервис отвечает» (readiness core проходит сразу).
  cat > "$d/bin/curl" <<'STUB'
#!/usr/bin/env bash
exit 0
STUB

  # node: probe порта «свободен» (stand.sh подбирает порты через node).
  cat > "$d/bin/node" <<'STUB'
#!/usr/bin/env bash
exit 0
STUB

  chmod +x "$d/bin/docker" "$d/bin/curl" "$d/bin/node"
  echo "$d"
}

# run_stand <sandbox> [аргументы…] → OUT (вывод), RC (код возврата)
run_stand() {
  local d="$1"; shift
  OUT="$(cd "$d" && PATH="$d/bin:$PATH" DOCKER_LOG="$d/docker.log" bash scripts/stand.sh "$@" 2>&1)"
  RC=$?
}

# =====================================================================
echo "1. down без файла состояния не трогает проект storeops"
# =====================================================================
d="$(new_sandbox)"
run_stand "$d" down
if [ "$RC" -ne 0 ]; then
  ok "down без файла состояния завершился с явной ошибкой"
else
  bad "down без файла состояния завершился успешно (ожидался явный отказ)"
fi
if [ -f "$d/docker.log" ]; then
  bad "down без файла состояния вызвал docker: $(tr '\n' ';' < "$d/docker.log")"
else
  ok "down без файла состояния не вызывал docker (storeops не тронут)"
fi
if printf '%s' "$OUT" | grep -q 'нет файла состояния'; then
  ok "в выводе — причина: нет файла состояния"
else
  bad "в выводе нет внятной причины отказа: $OUT"
fi

# =====================================================================
echo "2. up --fresh без файла состояния: storeops не снимается, smoke через bash, состояние до smoke"
# =====================================================================
d="$(new_sandbox)"
run_stand "$d" up --fresh
# up обязан упасть: smoke стучится в несуществующий порт (curl-заглушка)
if [ "$RC" -ne 0 ]; then
  ok "up завершился ошибкой (smoke против несуществующего порта)"
else
  bad "up завершился успешно, хотя стенд не поднимался"
fi
if printf '%s' "$OUT" | grep -q 'Permission denied'; then
  bad "smoke вызван напрямую и упал на execute-бите (Permission denied)"
else
  ok "smoke вызван через bash (Permission denied нет)"
fi
if [ -f "$d/docker.log" ] && grep -q -- '-p storeops' "$d/docker.log"; then
  bad "--fresh снял дефолтный проект storeops: $(grep -- '-p storeops' "$d/docker.log")"
else
  ok "--fresh не снимал проект storeops"
fi
if [ -f "$d/docker.log" ] && grep -q -- '-p stand-' "$d/docker.log"; then
  ok "стенд поднимался под своим проектом stand-…"
else
  bad "стенд не поднимался (нет вызова с -p stand-…)"
fi
if [ -f "$d/deploy/.env.stand" ] \
   && grep -q '^STAND_ID=stand-' "$d/deploy/.env.stand" \
   && grep -q '^CORE_PORT=' "$d/deploy/.env.stand"; then
  ok "состояние записано до smoke (STAND_ID/порты есть, несмотря на падение up)"
else
  bad "после упавшего up нет файла состояния deploy/.env.stand"
fi
if [ -f "$d/deploy/.env" ] && grep -qE '^JWT_SECRET=.+' "$d/deploy/.env"; then
  ok "deploy/.env создан из .env.example (JWT_SECRET сгенерирован)"
else
  bad "на чистом клоне deploy/.env не создан"
fi

# =====================================================================
echo "3. down после упавшего up снимает именно свой стенд"
# =====================================================================
d="$(new_sandbox)"
run_stand "$d" up --fresh   # падает на smoke, но состояние уже записано
run_stand "$d" down
if [ "$RC" -eq 0 ]; then
  ok "down после упавшего up завершился успешно"
else
  bad "down после упавшего up завершился с ошибкой: $OUT"
fi
if grep -qE -- '-p stand-[0-9]+ down -v' "$d/docker.log" 2>/dev/null; then
  ok "снят свой проект stand-… (down -v)"
else
  bad "down снял не свой проект: $(tr '\n' ';' < "$d/docker.log" 2>/dev/null)"
fi
if [ -f "$d/deploy/.env.stand" ]; then
  bad "файл состояния остался после down"
else
  ok "файл состояния удалён"
fi

# =====================================================================
echo "4. песочницы прогона удаляются из temp"
# =====================================================================
cleanup
trap - EXIT
if ls -d "${TMPDIR:-/tmp}"/stand-test.$$.* >/dev/null 2>&1; then
  bad "после cleanup в temp остались песочницы: $(ls -d "${TMPDIR:-/tmp}"/stand-test.$$.* | tr '\n' ' ')"
else
  ok "песочницы stand-test.$$.* удалены"
fi

# =====================================================================
echo ""
echo "итог: PASS=$PASS FAIL=$FAIL"
[ "$FAIL" -eq 0 ]

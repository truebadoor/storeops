#!/usr/bin/env bash
# =====================================================================
# stand.sh — изолированный стенд задачи на свободных портах (workflow §6.1).
#
# Зачем: каждая задача живёт со СВОИМ свежим стендом (чистый том Flyway +
# свободные наружные порты), поэтому задачи не конфликтуют друг с другом —
# в том числе при параллельной работе нескольких сессий/веток.
#
# Механика: у каждого стенда свой project name (-p stand-XXXXXX), свои
# контейнеры/тома и свои свободные наружные порты (подбираются probe-ом).
# Параметры текущего стенда хранятся в deploy/.env.stand (в .gitignore).
# Внутренняя сеть compose не меняется (core↔postgres↔nginx по именам),
# nginx проксирует на core по имени — наружные порты ему не важны.
#
# Использование (скрипты в git без execute-бита — запускать через bash):
#   bash scripts/stand.sh up [--fresh] [--name <id>]   # поднять (+ снять прежний)
#   bash scripts/stand.sh down                          # снять текущий (down -v)
#   bash scripts/stand.sh info                          # показать текущий
#
# Порт переменные подаются как OS-env (приоритет выше deploy/.env):
#   CORE_EXPOSE=127.0.0.1:<свободный>, WEB_EXPOSE=127.0.0.1:<свободный>,
#   PG_EXPOSE=127.0.0.1:<свободный> (наружу нужен только для отладки PG).
# =====================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="deploy/docker-compose.yml"
STATE_FILE="deploy/.env.stand"
PORT_RANGE_MIN=20000
PORT_RANGE_MAX=39999
CORE_WAIT_SEC=180

die() { echo "stand: ERROR: $*" >&2; exit 1; }
log() { echo "stand: $*"; }

# --- свободные порты: probe через node (listens on port, сразу закрывает) ---
pick_free_port() {
  local port
  for _ in 1 2 3 4 5 6 7 8 9 10; do
    port=$(( PORT_RANGE_MIN + RANDOM % (PORT_RANGE_MAX - PORT_RANGE_MIN) ))
    if node -e "
const net = require('net');
const s = net.createServer();
s.once('error', () => process.exit(1));
s.listen($port, '127.0.0.1', () => { s.close(); process.exit(0); });
" 2>/dev/null; then
      echo "$port"
      return 0
    fi
  done
  die "не удалось подобрать свободный порт в диапазоне ${PORT_RANGE_MIN}..${PORT_RANGE_MAX}"
}

state_get() { # state_get <ключ> — прочитать из deploy/.env.stand (пусто = нет)
  [ -f "$ROOT_DIR/$STATE_FILE" ] && grep -E "^$1=" "$ROOT_DIR/$STATE_FILE" | tail -1 | cut -d= -f2- || true
}

# deploy/.env — локальное окружение стека (git-ignored), compose требует
# ${JWT_SECRET:?}. На чистом клоне файла нет: собираем из .env.example со
# сгенерированным секретом, иначе up падает ещё до подъёма контейнеров.
ensure_env_file() {
  local env_file="$ROOT_DIR/deploy/.env" example="$ROOT_DIR/deploy/.env.example" secret
  [ -f "$env_file" ] && return 0
  [ -f "$example" ] || die "нет ни deploy/.env, ни deploy/.env.example — нечем поднять стек"
  secret="$(head -c 48 /dev/urandom | base64 | tr -d '\n')"
  [ -n "$secret" ] || die "не удалось сгенерировать JWT_SECRET (/dev/urandom, base64)"
  sed "s|^JWT_SECRET=.*|JWT_SECRET=$secret|" "$example" > "$env_file"
  log "deploy/.env отсутствовал — создан из .env.example (JWT_SECRET сгенерирован)"
}

# write_state <id> <core_port> <web_port> <pg_port> — состояние стенда.
# Пишется ДО ожидания готовности и smoke: если стенд не поднимется или smoke
# упрётся, .env.stand всё равно останется, и `stand.sh down` снимет свой стенд.
write_state() { # write_state <id> <core> <web> <pg>
  cat > "$ROOT_DIR/$STATE_FILE" <<EOF
# Текущий изолированный стенд (scripts/stand.sh). Файл локальный, в git не попадает (.env.*).
STAND_ID=$1
CORE_EXPOSE=127.0.0.1:$2
WEB_EXPOSE=127.0.0.1:$3
PG_EXPOSE=127.0.0.1:$4
CORE_PORT=$2
WEB_PORT=$3
PG_PORT=$4
API_BASE_URL=http://127.0.0.1:$2
WEB_URL=http://127.0.0.1:$3
EOF
}

# --- снять указанный проект с томами (ошибки игнорируем: стенда может не быть) ---
drop_stand() {
  local id="$1"
  docker compose -f "$ROOT_DIR/$COMPOSE_FILE" -p "$id" down -v --remove-orphans >/dev/null 2>&1 || true
}

cmd_up() {
  local fresh=0 name=""
  while [ $# -gt 0 ]; do
    case "$1" in
      --fresh) fresh=1 ;;
      --name)  name="$2"; shift ;;
      *) die "up: неизвестный аргумент $1" ;;
    esac
    shift
  done

  # 0) окружение: на чистом клоне deploy/.env нет — собираем (см. ensure_env_file)
  ensure_env_file

  # 1) прежний стенд: по --fresh снимаем его с томами (правило §6.1).
  #    Файла состояния нет → прежний стенд неизвестен: НЕ трогаем дефолтный
  #    проект 'storeops' (он скриптом не управляется, иначе можно снести чужой
  #    демо-стек — #138).
  local prev stand_id
  prev="$(state_get STAND_ID)"
  stand_id="${name:-stand-$(date +%s | tail -c 6)}"
  if [ "$fresh" -eq 1 ]; then
    if [ -n "$prev" ]; then
      log "--fresh: снимаю прежний стенд '$prev' (down -v)…"
      drop_stand "$prev"
    else
      log "--fresh: файла состояния нет ($STATE_FILE) — прежний стенд не снимаю; дефолтный проект 'storeops' скриптом не управляется"
    fi
  elif [ "$stand_id" = "$prev" ] && [ -n "$(docker compose -f "$ROOT_DIR/$COMPOSE_FILE" -p "$prev" ps -q 2>/dev/null)" ]; then
    die "стенд '$prev' уже поднят; для пересоздания используйте --fresh, для ПАРАЛЛЕЛЬНОГО стенда — другое --name <id>"
  fi
  # stand_id != prev без --fresh = осознанный параллельный стенд (оба живут, .env.stand указывает на последний)

  # 2) порты
  local core_port web_port pg_port
  core_port="$(pick_free_port)"
  web_port="$(pick_free_port)"
  pg_port="$(pick_free_port)"

  # 3) подъём: порты как OS-env (приоритет выше deploy/.env), JWT_SECRET берётся из deploy/.env
  log "поднимаю стенд '$stand_id' (core :$core_port, web :$web_port, pg :$pg_port)…"
  CORE_EXPOSE="127.0.0.1:$core_port" \
  WEB_EXPOSE="127.0.0.1:$web_port" \
  PG_EXPOSE="127.0.0.1:$pg_port" \
    docker compose -f "$ROOT_DIR/$COMPOSE_FILE" -p "$stand_id" up -d --build

  # 4) состояние — до ожидания готовности и smoke (см. write_state)
  write_state "$stand_id" "$core_port" "$web_port" "$pg_port"

  # 5) ожидание core (compose сам ждёт postgres→core healthy, но healthcheck ≠ готовность HTTP)
  log "жду готовность core (до ${CORE_WAIT_SEC}s)…"
  local waited=0
  until curl -sf "http://127.0.0.1:$core_port/actuator/health" >/dev/null 2>&1; do
    waited=$((waited + 3))
    [ "$waited" -ge "$CORE_WAIT_SEC" ] && die "core не поднялся за ${CORE_WAIT_SEC}s (логи: docker compose -p $stand_id logs core)"
    sleep 3
  done

  # 6) smoke --quick на этом стенде (через bash: в git скрипты без execute-бита)
  if BASE_URL="http://127.0.0.1:$core_port" bash "$ROOT_DIR/scripts/smoke.sh" --quick; then
    log "SMOKE OK"
  else
    die "smoke --quick упал на новом стенде (стенд '$stand_id' остался поднят: снять — bash scripts/stand.sh down)"
  fi

  log "стенд '$stand_id' готов:"
  log "  UI:  http://127.0.0.1:$web_port   (вход dispatcher / Demo1234!)"
  log "  API: http://127.0.0.1:$core_port  (smoke: BASE_URL=http://127.0.0.1:$core_port bash scripts/smoke.sh)"
  log "  состояние: $STATE_FILE; снять: bash scripts/stand.sh down"
}

cmd_down() {
  local id
  id="$(state_get STAND_ID)"
  # Файла состояния нет → стенд неизвестен. Дефолтный проект 'storeops'
  # скриптом не управляется: снимать его здесь нельзя (можно снести чужой
  # демо-стек — #138).
  [ -n "$id" ] || die "нет файла состояния $STATE_FILE — снимать нечего; дефолтный проект 'storeops' скриптом не управляется (если стенд поднят вручную: docker compose -f $ROOT_DIR/$COMPOSE_FILE -p <id> down -v)"
  log "снимаю стенд '$id' (down -v)…"
  drop_stand "$id"
  rm -f "$ROOT_DIR/$STATE_FILE"
  log "снят; файл состояния удалён"
}

cmd_info() {
  if [ -f "$ROOT_DIR/$STATE_FILE" ]; then
    cat "$ROOT_DIR/$STATE_FILE"
  else
    log "текущего стенда нет ($STATE_FILE отсутствует); дефолтный проект 'storeops' скриптом не управляется"
  fi
}

case "${1:-}" in
  up)   shift; cmd_up "$@" ;;
  down) cmd_down ;;
  info) cmd_info ;;
  *) die "использование: stand.sh up [--fresh] [--name <id>] | down | info" ;;
esac

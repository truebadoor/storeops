#!/usr/bin/env bash
# =====================================================================
# dom-regression.sh — живой DOM-регресс W3 одной командой (issue #159).
#
# Зачем: UI-верификация в этом окружении идёт без браузера (jsdom + реальный
# axios-адаптер на стенд). Ручной прогон был невоспроизводимым: состояние
# стенда, гонки логина и скрытые поповеры давали десятки ложных падений.
# Раннер делает прогон детерминированным:
#   1) поднимает ЧИСТЫЙ стенд (свой compose-проект, свободные порты, чистый том);
#   2) гоняет набор фаз 1–5 (справочники, договоры, SLA, ППР, роли);
#   3) пересоздаёт стенд и гоняет демо-сценарий (фаза 6);
#   4) снимает стенд за собой (trap), даже при падении.
#
# Использование (скрипты в git без execute-бита — запускать через bash):
#   bash scripts/dom-regression.sh            # полный прогон (фазы 1–6)
#   bash scripts/dom-regression.sh --phases-1-5
#   KEEP_STAND=1 bash scripts/dom-regression.sh   # оставить стенд после прогона
#
# Требуется: node/npm (web), docker, `npm ci` в web/ (делается автоматически).
# =====================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WEB_DIR="$ROOT_DIR/web"
STATE_FILE="$ROOT_DIR/deploy/.env.stand"
MIN_NODE_MAJOR=22

MODE="${1:-full}"
if [ "$MODE" != "--phases-1-5" ] && [ "$MODE" != "full" ]; then
  echo "dom-regression: неизвестный режим «$MODE» (full | --phases-1-5)" >&2
  exit 2
fi

STAND_UP=0
cleanup() {
  if [ "$STAND_UP" = "1" ] && [ "${KEEP_STAND:-0}" != "1" ]; then
    echo "dom-regression: снимаю стенд…"
    bash "$ROOT_DIR/scripts/stand.sh" down >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

need_node() {
  if ! command -v node >/dev/null 2>&1; then
    echo "dom-regression: node не найден (нужен Node $(cat "$WEB_DIR/.nvmrc" 2>/dev/null || echo 22))" >&2
    exit 1
  fi
  local major
  major="$(node -p 'process.versions.node.split(".")[0]')"
  if [ "$major" -lt "$MIN_NODE_MAJOR" ]; then
    echo "dom-regression: Node $major < $MIN_NODE_MAJOR" >&2
    exit 1
  fi
}

fresh_stand() {
  echo "dom-regression: поднимаю чистый стенд…"
  bash "$ROOT_DIR/scripts/stand.sh" up --fresh
  STAND_UP=1
  local port
  port="$(sed -n 's/^CORE_PORT=//p' "$STATE_FILE" | tail -1)"
  if [ -z "$port" ]; then
    echo "dom-regression: в $STATE_FILE нет CORE_PORT" >&2
    exit 1
  fi
  CORE_URL="http://127.0.0.1:$port"
  echo "dom-regression: core — $CORE_URL"
}

run_suite() {
  local file="$1"
  echo
  echo "dom-regression: ▶ $file"
  (
    cd "$WEB_DIR"
    VITE_STOREOPS_LIVE=1 VITE_STOREOPS_CORE_URL="$CORE_URL" \
      npx vitest run "$file" --reporter=verbose --test-timeout=30000
  )
}

need_node
if [ ! -d "$WEB_DIR/node_modules" ]; then
  echo "dom-regression: ставлю зависимости web/ (npm ci)…"
  (cd "$WEB_DIR" && npm ci)
fi

fresh_stand
run_suite src/test/liveDom/w3-regression.dom.test.tsx
# W4-сьют (кабинет техника, #172) идёт на том же стенде: W3-мутации справочников
# сид-наряды WO-2/WO-3 не трогают; WO-2 расходуется W4-сьютом.
run_suite src/test/liveDom/w4-regression.dom.test.tsx

if [ "$MODE" = "full" ]; then
  echo
  echo "dom-regression: пересоздаю стенд под W5-сьют (чистый том — сид WO-3 SUBMITTED)…"
  bash "$ROOT_DIR/scripts/stand.sh" down >/dev/null
  STAND_UP=0
  fresh_stand
  run_suite src/test/liveDom/w5-regression.dom.test.tsx

  echo
  echo "dom-regression: пересоздаю стенд под демо-сценарий (чистый том)…"
  bash "$ROOT_DIR/scripts/stand.sh" down >/dev/null
  STAND_UP=0
  fresh_stand
  run_suite src/test/liveDom/w3-demo.dom.test.tsx
fi

echo
echo "dom-regression: OK — прогон зелёный."
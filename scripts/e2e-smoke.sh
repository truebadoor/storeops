#!/usr/bin/env bash
# =====================================================================
# e2e-smoke.sh — браузерный e2e-smoke кабинета (issue #161).
#
# Поднимает чистый стенд, прогоняет `npm run e2e` (Chromium, playwright-core),
# снимает стенд за собой. Браузер: полный Chromium через `channel: 'chromium'`
# (headless_shell сегфолтится на ядре WSL2 5.10 — docs/e2e-chromium.md).
#
# Использование (скрипты в git без execute-бита):
#   bash scripts/e2e-smoke.sh
#   KEEP_STAND=1 bash scripts/e2e-smoke.sh
# =====================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STATE_FILE="$ROOT_DIR/deploy/.env.stand"
STAND_UP=0

cleanup() {
  if [ "$STAND_UP" = "1" ] && [ "${KEEP_STAND:-0}" != "1" ]; then
    echo "e2e-smoke: снимаю стенд…"
    bash "$ROOT_DIR/scripts/stand.sh" down >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

# Preflight (issue #196): сборка chromium под пин playwright-core должна быть в кеше
# ДО подъёма стенда — иначе стенд поднимается впустую (грабля дрейфа кеша #184).
node "$ROOT_DIR/web/e2e/preflight.mjs"

bash "$ROOT_DIR/scripts/stand.sh" up --fresh
STAND_UP=1

WEB_PORT="$(sed -n 's/^WEB_PORT=//p' "$STATE_FILE" | tail -1)"
if [ -z "$WEB_PORT" ]; then
  echo "e2e-smoke: в $STATE_FILE нет WEB_PORT" >&2
  exit 1
fi

cd "$ROOT_DIR/web"
if [ ! -d node_modules ]; then
  echo "e2e-smoke: ставлю зависимости web/ (npm ci)…"
  npm ci
fi

STOREOPS_WEB_URL="http://127.0.0.1:$WEB_PORT" npm run e2e

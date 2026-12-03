#!/usr/bin/env bash
# =====================================================================
# scripts/status-refresh.sh — актуализирует машинный блок docs/status.md.
#
# Зачем: шапка status.md («Состояние на …, main — …») гниёт при каждом
# мерже. Скрипт перезаписывает ТОЛЬКО помеченный блок
#   <!-- status:auto --> … <!-- status:auto-end -->
# по факту origin/main (fetch + rev-parse) и молчит, если менять нечего.
# Попутно сверяет открытые issues (gh) с числами в разделе «Открытые
# задачи» (диапазоны «#a–#b» разворачиваются) и предупреждает о
# неупомянутых — дрейф становится видимым в момент мержа, а не при
# следующем чтении. Предупреждение мягкое: exit-код всегда 0.
#
# Не трогает: счётчики «Тесты» (якорятся за коммит полного прогона и не
# врут при движении main), группы «Открытых задач», нарратив.
#
# Использование (в git скрипты 100644 — запускать через bash):
#   bash scripts/status-refresh.sh
# Когда: после squash-мержа в main / после пуша правок status.md
# (AGENTS.md, «Правила работы»). Требует: git, gh (без сети gh-проверка
# пропускается с предупреждением, шапка всё равно обновляется).
# =====================================================================
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
STATUS="$ROOT_DIR/docs/status.md"

[ -f "$STATUS" ] || { echo "status-refresh: нет файла $STATUS" >&2; exit 1; }
grep -qF '<!-- status:auto -->' "$STATUS" \
  || { echo "status-refresh: в status.md нет маркеров <!-- status:auto -->" >&2; exit 1; }

git -C "$ROOT_DIR" fetch --quiet origin main
SHA="$(git -C "$ROOT_DIR" rev-parse --short origin/main)"
DATE="$(git -C "$ROOT_DIR" log -1 --format=%cs origin/main)"
NEW="Состояние на ${DATE}, \`main\` — \`${SHA}\`."

ORIG="$(mktemp "${TMPDIR:-/tmp}/status-refresh-orig.XXXXXX")"
TMP="$(mktemp "${TMPDIR:-/tmp}/status-refresh-new.XXXXXX")"
trap 'rm -f "$ORIG" "$TMP"' EXIT
cp "$STATUS" "$ORIG"

awk -v new="$NEW" '
  { if ($0 ~ /<!-- status:auto -->/) { print; print new; skip = 1; next }
    if ($0 ~ /<!-- status:auto-end -->/) { skip = 0; print; next }
    if (skip != 1) print }
' "$STATUS" > "$TMP"

if cmp -s "$ORIG" "$TMP"; then
  echo "status-refresh: шапка актуальна ($NEW)"
else
  cp "$TMP" "$STATUS"
  echo "status-refresh: обновлено → $NEW"
fi

# --- проверка: каждый открытый issue упомянут в «Открытых задачах» ---
if ! command -v gh >/dev/null 2>&1; then
  echo "status-refresh: gh недоступен — проверка открытых issues пропущена" >&2
  exit 0
fi
OPEN_JSON="$(gh issue list --state open --limit 200 --json number 2>/dev/null)" \
  || { echo "status-refresh: gh не ответил — проверка открытых issues пропущена" >&2; exit 0; }
OPEN_NUMS="$(printf '%s' "$OPEN_JSON" | tr -c '0-9\n' ' ' | xargs || true)"
[ -n "$OPEN_NUMS" ] || exit 0  # открытых issues нет — проверять нечего

MISSING="$(awk -v open="$OPEN_NUMS" '
  /^## Открытые задачи/ { f = 1; next }
  /^## /               { f = 0 }
  f                     { s = s $0 "\n" }
  END {
    while (match(s, /#[0-9]+([–-]#[0-9]+)?/)) {
      tok = substr(s, RSTART, RLENGTH); s = substr(s, RSTART + RLENGTH)
      gsub(/#/, "", tok)
      if (tok ~ /[–-]/) { split(tok, p, /[–-]/); for (k = p[1] + 0; k <= p[2] + 0; k++) m[k] = 1 }
      else m[tok + 0] = 1
    }
    c = split(open, o, /[ ,]+/); miss = ""
    for (i = 1; i <= c; i++) if (o[i] != "" && !((o[i] + 0) in m)) miss = miss " #" o[i]
    print miss
  }' "$STATUS")"

if [ -n "$MISSING" ]; then
  echo "status-refresh: ПРЕДУПРЕЖДЕНИЕ — открытые issues не упомянуты в «Открытых задачах»:$MISSING" >&2
fi

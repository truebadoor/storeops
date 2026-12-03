#!/usr/bin/env bash
# =====================================================================
# scripts/tests/status-refresh.test.sh — тесты scripts/status-refresh.sh.
#
# Что проверяем:
#   1. шапка между маркерами обновляется по origin/main (дата + SHA);
#   2. повторный запуск молча («актуальна»), файл байт-в-байт тот же;
#   3. диапазоны «#a–#b» в «Открытых задачах» разворачиваются: issue из
#      диапазона не даёт предупреждения, неупомянутый — даёт (#N), exit 0;
#   4. gh падает — предупреждение о пропуске проверки, шапка всё равно обновляется.
#
# Запуск: bash scripts/tests/status-refresh.test.sh
# Docker не нужен; gh подменяется заглушкой; git настоящий (мини-репо
# с remote на самого себя — fetch работает без сети). Песочницы собираются
# в основном процессе (урок #343: массив, заполненный в $(…), до cleanup
# не доходит).
# =====================================================================
set -u

TESTS_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SCRIPTS_DIR="$(cd "$TESTS_DIR/.." && pwd)"
REFRESH_SH="$SCRIPTS_DIR/status-refresh.sh"

PASS=0
FAIL=0
SANDBOXES=()

ok()  { PASS=$((PASS + 1)); printf '  ok    %s\n' "$1"; }
bad() { FAIL=$((FAIL + 1)); printf '  FAIL  %s\n' "$1"; }

cleanup() {
  local d
  for d in ${SANDBOXES[@]+"${SANDBOXES[@]}"}; do rm -rf "$d"; done
}
trap cleanup EXIT

# new_sandbox </issues-файл содержимое> → путь в $D (глобальная переменная)
new_sandbox() {
  D="$(mktemp -d "${TMPDIR:-/tmp}/status-refresh-test.XXXXXX")"
  SANDBOXES+=("$D")
  mkdir -p "$D/docs" "$D/scripts" "$D/bin"
  cp "$REFRESH_SH" "$D/scripts/status-refresh.sh"
  cat > "$D/docs/status.md" <<'EOF'
# Статус проекта

<!-- status:auto -->
Состояние на 2000-01-01, `main` — `oldsha1`.
<!-- status:auto-end -->
Файл — единственный источник текущего состояния.

## Открытые задачи

- одиночный #100 и диапазон #200–#202

## Следующий шаг
EOF
  # заглушка gh: список номеров — из gh-issues.txt в корне песочницы
  cat > "$D/bin/gh" <<'STUB'
#!/usr/bin/env bash
d="$(cd "$(dirname "$0")/.." && pwd)"
printf '%s' '['
first=1
while IFS= read -r n; do
  [ -n "$n" ] || continue
  [ "$first" = 1 ] || printf '%s' ','
  printf '{"number":%s}' "$n"
  first=0
done < "$d/gh-issues.txt"
printf '%s' ']'
STUB
  chmod +x "$D/bin/gh"
  (cd "$D" && git init -q -b main && git add -A \
    && git -c user.email=t@t -c user.name=t commit -qm init \
    && git remote add origin "$D")
}

# run_refresh <sandbox> → вывод (stdout+stderr) в OUT, код в RC
run_refresh() {
  local d="$1"
  OUT="$(cd "$d" && PATH="$d/bin:$PATH" bash scripts/status-refresh.sh 2>&1)"
  RC=$?
}

echo "1. шапка обновляется по origin/main"
new_sandbox; printf '100\n' > "$D/gh-issues.txt"
EXPECTED_SHA="$(git -C "$D" rev-parse --short HEAD)"
run_refresh "$D"
if [ "$RC" -eq 0 ] && grep -qF "main\` — \`$EXPECTED_SHA\`" "$D/docs/status.md" \
   && ! grep -qF 'oldsha1' "$D/docs/status.md"; then
  ok "шапка переписана по origin/main ($EXPECTED_SHA), старая удалена"
else
  bad "шапка не обновилась: rc=$RC, OUT=$OUT"
fi

echo "2. повторный запуск молча"
cp "$D/docs/status.md" "$D/status.before"
run_refresh "$D"
if [ "$RC" -eq 0 ] && grep -qF 'актуальна' <<<"$OUT" \
   && cmp -s "$D/status.before" "$D/docs/status.md"; then
  ok "второй прогон: «актуальна», файл не изменился"
else
  bad "повторный прогон не молчит: rc=$RC, OUT=$OUT"
fi

echo "3. диапазон разворачивается, неупомянутый issue — предупреждение"
printf '100\n201\n999\n' > "$D/gh-issues.txt"
run_refresh "$D"
if [ "$RC" -eq 0 ] && ! grep -qF '#201' <<<"$OUT" && grep -qF '#999' <<<"$OUT"; then
  ok "201 (внутри #200–#202) тихо, 999 — с предупреждением, exit 0"
else
  bad "проверка упоминаний неверна: rc=$RC, OUT=$OUT"
fi

echo "4. gh падает — пропуск проверки, шапка обновляется"
new_sandbox
printf '#!/usr/bin/env bash\nexit 1\n' > "$D/bin/gh"
OUT="$(cd "$D" && PATH="$D/bin:$PATH" bash scripts/status-refresh.sh 2>&1)"; RC=$?
if [ "$RC" -eq 0 ] && grep -qF 'gh не ответил' <<<"$OUT" \
   && ! grep -qF 'oldsha1' "$D/docs/status.md"; then
  ok "gh не ответил: предупреждение о пропуске, шапка обновлена"
else
  bad "ветка с падающим gh сломана: rc=$RC, OUT=$OUT"
fi

echo ""
echo "итог: PASS=$PASS FAIL=$FAIL"
[ "$FAIL" -eq 0 ]

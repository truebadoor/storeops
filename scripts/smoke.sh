#!/usr/bin/env bash
# =====================================================================
# scripts/smoke.sh — smoke-сценарий полного ЖЦ наряда на демо-сиде V200.
#
# Требования: bash, curl и python3/python (основной движок JSON-парсинга);
# если рабочего python нет — используется node (fallback). jq НЕ используется.
# Интерпретатор можно задать вручную: SMOKE_PY=/path/to/python bash scripts/smoke.sh
#
# Параметры:
#   BASE_URL   — база API (default http://localhost:8080)
#   --quick    — только health + login (быстрая проверка деплоя)
#   --verbose  — печатать тела ответов шагов
# Использование (в git скрипты без execute-бита — запускать через bash):
#   bash scripts/smoke.sh [--quick] [--verbose]
# Сценарий (полный):
#   health → login dispatcher → создать incident → assign (сид) →
#   login technician → acknowledge → en-route → check-in (гео магазина) →
#   checklist → 2 фото → запчасть → submit → login store_director →
#   acceptance ACCEPTED → акт DRAFT → login dispatcher → close →
#   check CLOSED → уведомления техника содержат wo.assigned
# Любая ошибка: печатается шаг, HTTP-код и тело ответа, exit 1.
# =====================================================================
set -u

BASE_URL="${BASE_URL:-http://localhost:8080}"
RUN_ID="$(date +%s)-$$"   # уникальность идемпотентных операций между прогонами на одной БД
QUICK=0
VERBOSE=0
for arg in "$@"; do
  case "$arg" in
    --quick)   QUICK=1 ;;
    --verbose) VERBOSE=1 ;;
    *) echo "Неизвестный аргумент: $arg (допустимо: --quick, --verbose)"; exit 2 ;;
  esac
done

GREEN='\033[0;32m'; RED='\033[0;31m'; CYAN='\033[0;36m'; NC='\033[0m'

# --- движок JSON-парсинга: python (основной) или node (fallback) ------
detect_engine() {
  local cand
  if [ -n "${SMOKE_PY:-}" ]; then
    if "$SMOKE_PY" -c 'import json' 2>/dev/null; then echo "python $SMOKE_PY"; return; fi
  fi
  for cand in python3 python; do
    if command -v "$cand" >/dev/null 2>&1 && "$cand" -c 'import json' 2>/dev/null; then
      echo "python $cand"; return
    fi
  done
  if command -v node >/dev/null 2>&1 && node -e 'JSON.parse("{}")' >/dev/null 2>&1; then
    echo "node node"; return
  fi
  echo "none none"
}
ENGINE_LINE="$(detect_engine)"
ENGINE="${ENGINE_LINE%% *}"
JBIN="${ENGINE_LINE#* }"
if [ "$ENGINE" = "none" ]; then
  echo "Нужен рабочий python3/python (или node как fallback) для парсинга JSON — не найдено."
  exit 1
fi

# --- рабочие файлы (tmp) ---------------------------------------------
TMPDIR_SMOKE="$(mktemp -d "${TMPDIR:-/tmp}/storeops-smoke.XXXXXX")"
RESP_FILE="$TMPDIR_SMOKE/last-response.json"
trap 'rm -rf "$TMPDIR_SMOKE"' EXIT

# --- фиксированные UUID из V200__demo_seed.sql ------------------------
STORE_ID='30000000-0000-0000-0000-000000000001'            # ALFA-001, Химки
EQUIPMENT_ID='40000000-0000-0000-0000-000000000001'        # ALFA-001-RF-01, морозильный ларь
CONTRACTOR_ID='60000000-0000-0000-0000-000000000001'       # ООО «СервисПро»
TECHNICIAN_ID='80000000-0000-0000-0000-000000000015'       # tech-servis-1
DIRECTOR_USERNAME='director-alfa-001'
DISPATCHER_USERNAME='dispatcher'
# Координаты ALFA-001 из сида + сдвиг ~ несколько метров (внутри геозоны 300м)
CHECKIN_LAT=55.897045
CHECKIN_LON=37.429038
DEMO_PASSWORD='Demo1234!'

STEP_NO=0
step() { STEP_NO=$((STEP_NO + 1)); printf "${CYAN}[%-2s] %s${NC}\n" "$STEP_NO" "$1"; }

# --- HTTP-обёртка -----------------------------------------------------
# req METHOD PATH TOKEN [JSON_BODY]  → HTTP_CODE, RESP (глобальные)
HTTP_CODE='000'
RESP=''
BODY_FILE="$TMPDIR_SMOKE/request-body.json"
req() {
  local method="$1" path="$2" token="${3:-}" body="${4:-}"
  local args=(-s -X "$method" "$BASE_URL$path"
              -H 'Accept: application/json'
              -o "$RESP_FILE"
              -w '%{http_code}')
  [ -n "$token" ] && args+=(-H "Authorization: Bearer $token")
  if [ -n "$body" ]; then
    # тело пишем в файл и отдаём --data-binary @file: на Windows передача
    # кириллицы через argv curl.exe перекодируется в ANSI и ломает UTF-8
    printf '%s' "$body" > "$BODY_FILE"
    args+=(-H 'Content-Type: application/json' --data-binary "@$BODY_FILE")
  fi
  if HTTP_CODE="$(curl "${args[@]}")"; then
    RESP="$(cat "$RESP_FILE" 2>/dev/null || echo '')"
  else
    HTTP_CODE='000'
    RESP='(curl упал — сервис недоступен?)'
  fi
  [ "$VERBOSE" -eq 1 ] && printf '    → HTTP %s: %s\n' "$HTTP_CODE" "$(echo "$RESP" | head -c 400)"
}

fail() {
  # пустой ожидаемый код = проверка содержимого, а не статуса — HTTP в сообщении ни при чём
  if [ -n "$2" ]; then
    printf "${RED}ПРОВАЛ на шаге [%s]: ожидался HTTP %s, получен %s${NC}\n" "$1" "$2" "$HTTP_CODE"
  else
    printf "${RED}ПРОВАЛ на шаге [%s]${NC}\n" "$1"
  fi
  echo "--- тело ответа ---"
  echo "$RESP"
  echo "--------------------"
  exit 1
}

expect() { # expect <код> <имя шага>
  [ "$HTTP_CODE" = "$1" ] || fail "$2" "$1"
  printf "${GREEN}OK${NC}  %s (HTTP %s)\n" "$2" "$HTTP_CODE"
}

# --- JSON-извлечение --------------------------------------------------
# jget <путь.через.точки> — значение поля в VALUE ("" если нет/ошибка)
jget() {
  local path="$1"
  case "$ENGINE" in
    python)
      VALUE="$(printf '%s' "$RESP" | "$JBIN" -c '
import sys, json
try:
    d = json.load(sys.stdin)
except Exception:
    print(""); sys.exit(0)
for seg in sys.argv[1].split("."):
    if isinstance(d, dict) and seg in d:
        d = d[seg]
    else:
        d = None
        break
print("" if d is None else d)' "$path")" ;;
    node)
      VALUE="$(printf '%s' "$RESP" | "$JBIN" -e '
let s = ""; process.stdin.on("data", c => s += c);
process.stdin.on("end", () => {
  let d;
  try { d = JSON.parse(s); } catch (e) { console.log(""); return; }
  for (const seg of process.argv[1].split(".")) {
    if (d !== null && typeof d === "object" && seg in d) { d = d[seg]; } else { d = null; break; }
  }
  console.log(d === null || d === undefined ? "" : d);
});' "$path")" ;;
    *) VALUE="" ;;
  esac
}

# must_exist <имя шага> — VALUE не пустое (поле присутствует в ответе)
must_exist() {
  [ -n "$VALUE" ] || {
    printf "${RED}ПРОВАЛ на шаге [%s]: поле отсутствует или ответ не JSON${NC}\n" "$1"
    echo "$RESP"; exit 1;
  }
}

# jhas_event <eventType> → YES/NO (есть ли в content[] такое eventType)
jhas_event() {
  local ev="$1"
  case "$ENGINE" in
    python)
      printf '%s' "$RESP" | "$JBIN" -c '
import sys, json
try:
    d = json.load(sys.stdin)
except Exception:
    print("NO"); sys.exit(0)
content = d.get("content", [])
print("YES" if any(n.get("eventType") == sys.argv[1] for n in content) else "NO")' "$ev" ;;
    node)
      printf '%s' "$RESP" | "$JBIN" -e '
let s = ""; process.stdin.on("data", c => s += c);
process.stdin.on("end", () => {
  let d;
  try { d = JSON.parse(s); } catch (e) { console.log("NO"); return; }
  const content = d.content || [];
  console.log(content.some(n => n.eventType === process.argv[1]) ? "YES" : "NO");
});' "$ev" ;;
    *) echo "NO" ;;
  esac
}

# --- PNG 480x320 (сплошная заливка) для загрузки фото ------------------
# Путь для нативных утилит на Windows (curl file=@): cygpath, иначе как есть.
winpath() {
  if command -v cygpath >/dev/null 2>&1; then cygpath -w "$1"; else printf '%s' "$1"; fi
}
make_png() { # make_png <путь> <R> <G> <B>
  case "$ENGINE" in
    python)
      "$JBIN" - "$1" "$2" "$3" "$4" <<'PYEOF'
import struct, sys, zlib
path, r, g, b = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4])
W, H = 480, 320
def chunk(typ, data):
    return struct.pack(">I", len(data)) + typ + data + struct.pack(">I", zlib.crc32(typ + data) & 0xFFFFFFFF)
row = b"\x00" + bytes([r, g, b]) * W
png = (b"\x89PNG\r\n\x1a\n"
       + chunk(b"IHDR", struct.pack(">IIBBBBB", W, H, 8, 2, 0, 0, 0))
       + chunk(b"IDAT", zlib.compress(row * H))
       + chunk(b"IEND", b""))
open(path, "wb").write(png)
PYEOF
      ;;
    node)
      # node - читает скрипт из stdin; реальные аргументы начинаются с argv[2]
      "$JBIN" - "$1" "$2" "$3" "$4" <<'NODEEOF'
const fs = require("fs"), zlib = require("zlib");
const [path, r, g, b] = process.argv.slice(2);
const W = 480, H = 320;
function chunk(typ, data) {
  const len = Buffer.alloc(4); len.writeUInt32BE(data.length);
  let v = 0xFFFFFFFF;
  const buf = Buffer.concat([Buffer.from(typ), data]);
  for (let i = 0; i < buf.length; i++) {
    v = (v ^ buf[i]) >>> 0;
    for (let k = 0; k < 8; k++) v = (v >>> 1) ^ (0xEDB88320 & -(v & 1));
  }
  const crc = Buffer.alloc(4); crc.writeUInt32BE((v ^ 0xFFFFFFFF) >>> 0);
  return Buffer.concat([len, Buffer.from(typ), data, crc]);
}
const ihdr = Buffer.alloc(13);
ihdr.writeUInt32BE(W, 0); ihdr.writeUInt32BE(H, 4);
ihdr[8] = 8; ihdr[9] = 2;
const row = Buffer.alloc(1 + W * 3);
for (let i = 0; i < W; i++) {
  row[1 + i * 3] = Number(r); row[2 + i * 3] = Number(g); row[3 + i * 3] = Number(b);
}
const raw = Buffer.alloc(H * row.length);
for (let y = 0; y < H; y++) row.copy(raw, y * row.length);
const png = Buffer.concat([
  Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
  chunk("IHDR", ihdr),
  chunk("IDAT", zlib.deflateSync(raw)),
  chunk("IEND", Buffer.alloc(0)),
]);
fs.writeFileSync(path, png);
NODEEOF
      ;;
  esac
}

echo "storeops smoke: BASE_URL=$BASE_URL (движок JSON: $ENGINE) $([ "$QUICK" -eq 1 ] && echo '(quick)')"

# =====================================================================
# 1. Health
# =====================================================================
step 'Health /actuator/health'
req GET /actuator/health
expect 200 'health'
jget 'status'
must_exist 'health: статус'
[ "$VALUE" = "UP" ] || { printf "${RED}ПРОВАЛ: health status=%s (ожидался UP)${NC}\n" "$VALUE"; exit 1; }

# =====================================================================
# 2. Login dispatcher
# =====================================================================
step "Login dispatcher ($DISPATCHER_USERNAME)"
req POST /auth/login '' "{\"username\":\"$DISPATCHER_USERNAME\",\"password\":\"$DEMO_PASSWORD\"}"
expect 200 'login dispatcher'
jget 'token'; must_exist 'login dispatcher: token'
DISPATCHER_TOKEN="$VALUE"

if [ "$QUICK" -eq 1 ]; then
  echo ""
  printf "${GREEN}SMOKE OK (quick): health + login dispatcher пройдены.${NC}\n"
  exit 0
fi

# =====================================================================
# 3. Создать инцидент (dispatcher) — наряд создаётся автоматически
# =====================================================================
step 'Создать инцидент (POST /api/incidents)'
req POST /api/incidents "$DISPATCHER_TOKEN" "{\"storeId\":\"$STORE_ID\",\"equipmentId\":\"$EQUIPMENT_ID\",\"category\":\"REFRIGERATION\",\"priority\":\"MEDIUM\",\"description\":\"smoke: витрина не держит температуру, проверка полного ЖЦ наряда\"}"
expect 201 'создание инцидента'
jget 'id'; must_exist 'инцидент: id'
INCIDENT_ID="$VALUE"
jget 'workOrderId'; must_exist 'инцидент: workOrderId'
WORK_ORDER_ID="$VALUE"
echo "    incident=$INCIDENT_ID workOrder=$WORK_ORDER_ID"

# =====================================================================
# 4. Assign (dispatcher): подрядчик + техник из сида
# Негатив W6 (до assign): подрядчик не назначает с чужим contractorId — 403,
# состояние наряда не меняет (остаётся NEW перед диспетчерским assign)
# =====================================================================
step "Login contractor manager (cm-teplo)"
req POST /auth/login '' "{\"username\":\"cm-teplo\",\"password\":\"$DEMO_PASSWORD\"}"
expect 200 'login cm-teplo'
jget 'token'; must_exist 'login cm-teplo: token'
CM_FOREIGN_TOKEN="$VALUE"

step 'Assign подрядчиком с чужим contractorId → 403 (POST /api/work-orders/{id}/assign)'
req POST "/api/work-orders/$WORK_ORDER_ID/assign" "$CM_FOREIGN_TOKEN" "{\"contractorId\":\"$CONTRACTOR_ID\",\"technicianId\":\"$TECHNICIAN_ID\"}"
expect 403 'assign чужим подрядчиком'
jget 'detail'; must_exist 'assign 403: detail'
[ "$VALUE" = "Подрядчик назначает только своих техников" ] || fail 'assign 403: detail не совпал' '403'

step 'Assign (POST /api/work-orders/{id}/assign)'
req POST "/api/work-orders/$WORK_ORDER_ID/assign" "$DISPATCHER_TOKEN" "{\"contractorId\":\"$CONTRACTOR_ID\",\"technicianId\":\"$TECHNICIAN_ID\",\"comment\":\"smoke: назначение\"}"
expect 200 'assign'
jget 'status'; must_exist 'assign: статус'
[ "$VALUE" = "ASSIGNED" ] || fail 'assign: статус должен быть ASSIGNED' '200'

# =====================================================================
# 5. Login technician
# =====================================================================
step 'Login technician (tech-servis-1)'
req POST /auth/login '' "{\"username\":\"tech-servis-1\",\"password\":\"$DEMO_PASSWORD\"}"
expect 200 'login technician'
jget 'token'; must_exist 'login technician: token'
TECH_TOKEN="$VALUE"

# =====================================================================
# 6. Acknowledge
# =====================================================================
step 'Acknowledge (POST /api/work-orders/{id}/acknowledge)'
req POST "/api/work-orders/$WORK_ORDER_ID/acknowledge" "$TECH_TOKEN"
expect 200 'acknowledge'
jget 'status'; must_exist 'acknowledge: статус'
[ "$VALUE" = "ACKNOWLEDGED" ] || fail 'acknowledge: статус должен быть ACKNOWLEDGED' '200'

# =====================================================================
# 7. En-route
# =====================================================================
step 'En-route (POST /api/work-orders/{id}/en-route)'
req POST "/api/work-orders/$WORK_ORDER_ID/en-route" "$TECH_TOKEN"
expect 200 'en-route'
jget 'status'; must_exist 'en-route: статус'
[ "$VALUE" = "EN_ROUTE" ] || fail 'en-route: статус должен быть EN_ROUTE' '200'

# =====================================================================
# 8. Check-in (координаты магазина из сида, сдвиг несколько метров)
# =====================================================================
step 'Check-in (POST /api/work-orders/{id}/check-in)'
req POST "/api/work-orders/$WORK_ORDER_ID/check-in" "$TECH_TOKEN" "{\"latitude\":$CHECKIN_LAT,\"longitude\":$CHECKIN_LON,\"source\":\"GPS\",\"accuracyM\":5,\"clientOperationId\":\"smoke-checkin-$RUN_ID\"}"
expect 201 'check-in'
jget 'id'; must_exist 'check-in: visitId'
VISIT_ID="$VALUE"
jget 'geofenceOk'
if [ "$VALUE" = "False" ] || [ "$VALUE" = "false" ]; then
  echo "    предупреждение: geofenceOk=False (визит вне геозоны — допустимо, но попадает в отчёт)"
fi
echo "    visit=$VISIT_ID"

# =====================================================================
# 9. Checklist
# =====================================================================
step 'Checklist (PUT /api/visits/{visitId}/checklist)'
# #183: наряд-инцидент без шаблона — свободные пункты идут текстом (label), без id
req PUT "/api/visits/$VISIT_ID/checklist" "$TECH_TOKEN" '{"items":[{"label":"Внешний осмотр","answer":"OK"},{"label":"Контроль температуры","answer":"OK","comment":"smoke: параметры в норме"}]}'
expect 200 'checklist'

# =====================================================================
# 10-11. Фото ДО и ПОСЛЕ (генерируем PNG 480x320)
# =====================================================================
PHOTO_BEFORE="$TMPDIR_SMOKE/photo_before.png"
PHOTO_AFTER="$TMPDIR_SMOKE/photo_after.png"
make_png "$PHOTO_BEFORE" 200 40 40
make_png "$PHOTO_AFTER"  40 200 40

step 'Фото ДО (POST /api/visits/{visitId}/photos, PHOTO_BEFORE)'
HTTP_CODE="$(curl -s -X POST "$BASE_URL/api/visits/$VISIT_ID/photos" \
  -H "Authorization: Bearer $TECH_TOKEN" \
  -F "file=@$(winpath "$PHOTO_BEFORE");type=image/png" \
  -F "kind=PHOTO_BEFORE" \
  -F "clientOperationId=smoke-photo-before-$RUN_ID" \
  -o "$RESP_FILE" -w '%{http_code}')"
RESP="$(cat "$RESP_FILE")"
expect 201 'фото ДО'

step 'Фото ПОСЛЕ (POST /api/visits/{visitId}/photos, PHOTO_AFTER)'
HTTP_CODE="$(curl -s -X POST "$BASE_URL/api/visits/$VISIT_ID/photos" \
  -H "Authorization: Bearer $TECH_TOKEN" \
  -F "file=@$(winpath "$PHOTO_AFTER");type=image/png" \
  -F "kind=PHOTO_AFTER" \
  -F "clientOperationId=smoke-photo-after-$RUN_ID" \
  -o "$RESP_FILE" -w '%{http_code}')"
RESP="$(cat "$RESP_FILE")"
expect 201 'фото ПОСЛЕ'

# =====================================================================
# 12. Запчасть
# =====================================================================
step 'Запчасть (POST /api/visits/{visitId}/parts)'
req POST "/api/visits/$VISIT_ID/parts" "$TECH_TOKEN" '{"name":"Фильтр-осушитель 12 мм","partCode":"FD-12","quantity":1,"unit":"шт","unitPrice":3400,"comment":"smoke: замена при дозаправке"}'
expect 201 'запчасть'

# =====================================================================
# 13. Submit
# =====================================================================
step 'Submit (POST /api/work-orders/{id}/submit)'
req POST "/api/work-orders/$WORK_ORDER_ID/submit" "$TECH_TOKEN" '{"comment":"smoke: работы выполнены"}'
expect 200 'submit'
jget 'status'; must_exist 'submit: статус'
[ "$VALUE" = "SUBMITTED" ] || fail 'submit: статус должен быть SUBMITTED' '200'

# =====================================================================
# 14. Login store_director + приёмка ACCEPTED
# =====================================================================
step "Login store_director ($DIRECTOR_USERNAME)"
req POST /auth/login '' "{\"username\":\"$DIRECTOR_USERNAME\",\"password\":\"$DEMO_PASSWORD\"}"
expect 200 'login store_director'
jget 'token'; must_exist 'login store_director: token'
DIRECTOR_TOKEN="$VALUE"

# Негатив контракта: REJECTED требует непустой comment (причина отклонения) —
# 400, состояние наряда не меняет (остаётся SUBMITTED перед ACCEPTED)
step 'Приёмка REJECTED без причины → 400 (POST /api/work-orders/{id}/acceptance)'
req POST "/api/work-orders/$WORK_ORDER_ID/acceptance" "$DIRECTOR_TOKEN" '{"decision":"REJECTED"}'
expect 400 'acceptance REJECTED без причины'

step 'Приёмка ACCEPTED (POST /api/work-orders/{id}/acceptance)'
req POST "/api/work-orders/$WORK_ORDER_ID/acceptance" "$DIRECTOR_TOKEN" '{"decision":"ACCEPTED","comment":"smoke: работы приняты"}'
expect 200 'acceptance ACCEPTED'
jget 'status'; must_exist 'acceptance: статус'
[ "$VALUE" = "ACCEPTED" ] || fail 'acceptance: статус должен быть ACCEPTED' '200'

# =====================================================================
# 15. Акт DRAFT появился
# =====================================================================
step 'Проверить акт DRAFT (GET /api/work-orders/{id})'
req GET "/api/work-orders/$WORK_ORDER_ID" "$DIRECTOR_TOKEN"
expect 200 'наряд с агрегатами'
jget 'act.status'; must_exist 'акт DRAFT'
[ "$VALUE" = "DRAFT" ] || fail 'акт DRAFT после приёмки' '200'

# =====================================================================
# 16. Close (dispatcher)
# =====================================================================
step 'Login dispatcher (второй)'
req POST /auth/login '' "{\"username\":\"$DISPATCHER_USERNAME\",\"password\":\"$DEMO_PASSWORD\"}"
expect 200 'login dispatcher (второй)'
jget 'token'; must_exist 'login dispatcher (второй): token'
DISPATCHER_TOKEN2="$VALUE"

step 'Close (POST /api/work-orders/{id}/close)'
req POST "/api/work-orders/$WORK_ORDER_ID/close" "$DISPATCHER_TOKEN2" '{"comment":"smoke: наряд закрыт"}'
expect 200 'close'
jget 'status'; must_exist 'close: статус'
[ "$VALUE" = "CLOSED" ] || fail 'close: статус должен быть CLOSED' '200'

# =====================================================================
# 17. Контроль статуса CLOSED
# =====================================================================
step 'Контроль статуса CLOSED (GET /api/work-orders/{id})'
req GET "/api/work-orders/$WORK_ORDER_ID" "$DISPATCHER_TOKEN2"
expect 200 'контроль статуса'
jget 'status'; must_exist 'контроль: статус CLOSED'
[ "$VALUE" = "CLOSED" ] || fail 'итоговый статус должен быть CLOSED' '200'

# =====================================================================
# 18. Уведомления техника содержат wo.assigned
# =====================================================================
step 'Уведомления техника содержат wo.assigned (GET /api/notifications)'
# уведомление создаёт outbox-poller (тик 2 с, шедулер общий с SLA) — не мгновенно; ждём до ~15 с
EVENT_FOUND=''
for _ in $(seq 1 15); do
  req GET '/api/notifications?size=50' "$TECH_TOKEN"
  [ "$HTTP_CODE" = "200" ] || fail 'список уведомлений' '200'
  if [ "$(jhas_event 'wo.assigned')" = "YES" ]; then EVENT_FOUND=1; break; fi
  sleep 1
done
[ -n "$EVENT_FOUND" ] || fail 'в уведомлениях техника нет wo.assigned (ждали ~15 с: доставляет outbox-poller)' ''
printf "${GREEN}OK${NC}  %s\n" 'уведомление wo.assigned доставлено технику'

# =====================================================================
# Резюме
# =====================================================================
echo ""
printf "${GREEN}================ SMOKE OK: все шаги пройдены ================${NC}\n"
echo "Инцидент:    $INCIDENT_ID"
echo "Наряд:       $WORK_ORDER_ID (NEW → ASSIGNED → … → CLOSED)"
echo "Визит:       $VISIT_ID (чек-ин, чек-лист, 2 фото, запчасть, submit)"
echo "Приёмка:     ACCEPTED, акт DRAFT; наряд закрыт (CLOSED)"
echo "Уведомления: wo.assigned доставлено технику"
echo ""
echo "Учётные данные демо-сида: пароль Demo1234! у всех пользователей"
echo "(dispatcher / tech-servis-1 / director-alfa-001 / admin / ...)"
exit 0

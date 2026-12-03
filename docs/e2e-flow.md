# E2E-проверки: как устроены и как проходят

**Дата:** 2026-11-18 (актуализация — 2026-12-03)
**Статус:** актуально для `origin/main` (6abf283, 2026-12-03): полный прогон всех слоёв зелёный — core 579, web 505 passed / 21 skipped liveDom, DOM-регресс 21/21, браузерный e2e 9 страниц, API-smoke 23/23.
**Скоуп:** все слои e2e-проверок storeops — core E2E (JUnit + Testcontainers), API-smoke, живой DOM-регресс (jsdom) и браузерный e2e-smoke (Chromium + playwright-core): шаги, команды, инструменты, среды, кейсы, схемы.
**Связанные документы:** [e2e-chromium.md](e2e-chromium.md) — исследование и факты окружения; [development-workflow.md](development-workflow.md) §6.1 — изолированный стенд; [system-design.md](system-design.md) — архитектура.

---

## 0. TL;DR

```bash
bash scripts/e2e-smoke.sh
```

Поднимает чистый стенд (`stand.sh up --fresh`), запускает `npm run e2e` (Chromium, playwright-core), снимает стенд (`trap EXIT`). Проверяет: логин, меню, 9 справочников, отсутствие ошибок консоли, 10 скриншотов. Мутации и негативные ветки — не здесь (см. §1).

---

## 1. Место e2e среди проверок

| Слой | Раннер | Что проверяет | Среда | Мутации | CI |
|---|---|---|---|---|---|
| Core E2E | `core/`: `./mvnw -B test` | полный ЖЦ наряда, Ops/Fulfillment, Auth/Users/Audit | JVM 21 + Testcontainers `postgres:16-alpine` | да, в своей БД | job `test` (при `core/**`) |
| API-smoke | `scripts/smoke.sh` | 23 шага ЖЦ наряда по HTTP (негативы: REJECTED без причины → 400; assign подрядчиком с чужим contractorId → 403) | curl + python3/node, core напрямую | да (создаёт инцидент/наряд) | нет |
| DOM-регресс | `scripts/dom-regression.sh` | 9 экранов W3 + кабинеты техника (W4) и директора магазина (W5): фильтры, формы, 409, роли, демо — 21 тест | Node + vitest + jsdom + реальный axios к стенду | да | нет |
| Браузерный e2e | `scripts/e2e-smoke.sh` | логин, меню, 9 справочников, консоль, скриншоты | Chromium + playwright-core | нет (read-only) | нет (job `web-e2e` не добавлен) |

Браузерный e2e-набор намеренно минимальный: он ловит регрессии, невидимые в jsdom (реальный Chromium, CSS/layout AntD, меню, консоль), но не дублирует мутационный регресс. Полный ЖЦ и негативные ветки — в API-smoke и DOM-регрессе.

## 2. Инструменты и среды

### 2.1 Инструменты

| Компонент | Версия / значение | Где задан |
|---|---|---|
| Раннер | `bash scripts/e2e-smoke.sh`, `set -euo pipefail`, `trap cleanup EXIT` | `scripts/e2e-smoke.sh` |
| Node | ≥ 22.12; `web/.nvmrc` = 22; факт в текущем окружении — 22.20.0 | `web/package.json`, `web/.nvmrc` |
| npm | 10.9.3 | — |
| Docker | 24.0.2 (Docker Desktop) | — |
| Compose | `docker compose` v2, файл `deploy/docker-compose.yml` | — |
| Core | JDK 21, Spring Boot, Maven Wrapper | `core/` |
| Postgres | `postgres:16-alpine` | compose |
| Web | `nginx:1.27-alpine` + статика SPA (сборка Vite) | `web/Dockerfile` |
| Браузер | `playwright-core@1.56.1` (exact), запуск `channel: 'chromium'`, `headless: true` | `web/package.json` |
| Chromium | пин `1.56.1` ожидает свою сборку; в Linux-кеше проверена `chromium-1194`; в Windows-кеше есть также `chromium-1243` / 153.0.8010.12 (#184, прогон W4-5 через `executablePath`) | `~/.cache/ms-playwright`, `%LOCALAPPDATA%\ms-playwright` |
| Артефакты | `web/artifacts/e2e/*.png` (каталог в `.gitignore`) | `web/e2e/smoke.mjs` |
| API-smoke | curl + python3/python (fallback — node), без jq | `scripts/smoke.sh` |

`playwright-core` (не `playwright`) выбран потому, что браузеры уже стоят в кеше и postinstall-загрузка не нужна. Пин `1.56.1` задаёт ожидаемую сборку Chromium; `channel: 'chromium'` берёт полный бинарь (новый headless), а не `headless_shell`, который на ядре WSL2 5.10 падает SIGSEGV.

### 2.2 Среды прогонов

| Среда | Факты | Особенности |
|---|---|---|
| Linux/WSL2 (текущая) | Ubuntu 20.04.6, ядро `5.10.16.3-microsoft-standard-WSL2`, Node 22.20.0, Docker 24.0.2, кеш `chromium-1194` | `headless_shell` SIGSEGV → `channel: 'chromium'`; строки `Failed to connect to the bus` (dbus) безвредны |
| Windows-хост (прогоны W4-5, #194) | Git Bash `MINGW64_NT-10.0-18363`, Windows Node 24.21.0, Docker Desktop, кеш `%LOCALAPPDATA%\ms-playwright`, Chromium 153.0.8010.12 (chromium-1243) | прогон W4-5 запускался с `executablePath` на установленный chromium; стенд — Docker Desktop |
| CI | `ubuntu-latest`, Node 22 LTS по `web/.nvmrc`, JDK 21, Docker предустановлен | браузерного job `web-e2e` нет; job `web` = lint/typecheck/test/build |
| Изолированный стенд | compose-проект `stand-XXXXXX`, свои контейнеры и тома, порты 20000–39999 | дефолтный проект `storeops` скрипт не трогает; параллельные стенды возможны |
| Сеть | только `127.0.0.1`; внешние сервисы не используются | Kafka нет: `EVENTS_MODE=outbox-poller` (ADR-8) |

---

## 3. Предпосылки и команды

### 3.1 Предпосылки

- запущен Docker-демон (`docker ps` отвечает);
- Node ≥ 22.12 и npm;
- установлены зависимости `web/` (`npm ci`) — preflight импортирует `playwright-core` **до** проверки `node_modules` в раннере (см. §7.3, грабля на чистом клоне);
- `deploy/.env` — если нет, `stand.sh` создаст из `.env.example` и сгенерирует `JWT_SECRET`;
- сборка Chromium под пин `playwright-core@1.56.1` — проверяет preflight.

### 3.2 Основные команды

| Задача | Команда |
|---|---|
| Полный браузерный e2e | `bash scripts/e2e-smoke.sh` |
| Оставить стенд после прогона | `KEEP_STAND=1 bash scripts/e2e-smoke.sh` |
| Лог API-вызовов браузера | `DEBUG=pw:api bash scripts/e2e-smoke.sh` |
| Только preflight | `node web/e2e/preflight.mjs` |
| Вручную к уже поднятому стенду | `cd web && STOREOPS_WEB_URL=http://127.0.0.1:<WEB> npm run e2e` |
| Свой каталог артефактов | `STOREOPS_ARTIFACTS=/tmp/e2e bash scripts/e2e-smoke.sh` |
| Стенд: поднять / статус / снять | `bash scripts/stand.sh up --fresh` / `bash scripts/stand.sh info` / `bash scripts/stand.sh down` |
| Core E2E (весь набор) | `cd core && ./mvnw -B test` |
| Core E2E (один класс) | `cd core && ./mvnw -B test -Dtest=LifecycleE2eTest` |
| API-smoke (полный / быстрый) | `BASE_URL=http://127.0.0.1:<CORE> bash scripts/smoke.sh` / `--quick` |
| DOM-регресс | `bash scripts/dom-regression.sh` |

Скрипты в git лежат без execute-бита (100644) — запускать через `bash`.

### 3.3 Переменные окружения

| Переменная | Default | Кто читает | Назначение |
|---|---|---|---|
| `STOREOPS_WEB_URL` | `http://127.0.0.1:8081` | `smoke.mjs` | URL SPA |
| `STOREOPS_USER` | `admin` | `smoke.mjs` | логин |
| `STOREOPS_PASSWORD` | `Demo1234!` | `smoke.mjs` | пароль демо-сида |
| `STOREOPS_ARTIFACTS` | `artifacts/e2e` | `smoke.mjs` | каталог скриншотов (относительно `web/`) |
| `KEEP_STAND` | `0` | `e2e-smoke.sh`, `dom-regression.sh` | не снимать стенд после прогона |
| `BASE_URL` | `http://localhost:8080` | `smoke.sh` | API для smoke |
| `CORE_EXPOSE` / `WEB_EXPOSE` / `PG_EXPOSE` | свободные порты | `stand.sh` | внешние порты стенда |
| `DEBUG=pw:api` | — | Playwright | лог API-вызовов браузера |
| `PLAYWRIGHT_BROWSERS_PATH` | кеш по умолчанию | Playwright/preflight | путь к кешу браузеров |
| `SMOKE_PY` | python3/python | `smoke.sh` | интерпретатор для JSON |
| `VITE_STOREOPS_LIVE` / `VITE_STOREOPS_CORE_URL` | — / — | DOM-регресс | включить живой набор и указать core |

---

## 4. Браузерный e2e-smoke: пошаговый flow

### Шаг 0. Предпосылки

Docker, Node ≥ 22.12, `web/node_modules`, `deploy/.env`, Chromium под пин. На чистом клоне сначала `cd web && npm ci` (preflight иначе упадёт с `ERR_MODULE_NOT_FOUND`, §7.3).

### Шаг 1. Запуск

```bash
cd <repo>
bash scripts/e2e-smoke.sh
```

Раннер: `set -euo pipefail`, `trap cleanup EXIT`; переменные `KEEP_STAND`, `DEBUG=pw:api` — см. §3.2.

### Шаг 2. Preflight

`scripts/e2e-smoke.sh` вызывает `node web/e2e/preflight.mjs` **до** подъёма стенда:

1. читает версию `playwright-core` через `createRequire`;
2. вычисляет `chromium.executablePath({ channel: 'chromium', headless: true })`;
3. есть файл → `e2e preflight: chromium под пин playwright-core@1.56.1 — ok (<путь>)`, exit 0;
4. нет файла → `e2e preflight FAIL...` + команда `cd web && npx playwright@1.56.1 install chromium`, exit 1.

Смысл: не поднимать стенд на 2–3 минуты, чтобы потом упасть на отсутствующем браузере (грабля дрейфа кеша #184, preflight #196).

### Шаг 3. `stand.sh up --fresh` — изолированный стенд

1. `ensure_env_file`: если `deploy/.env` нет — копия `.env.example` + `JWT_SECRET` (48 случайных байт в base64).
2. Если есть `deploy/.env.stand` — снять прежний стенд: `docker compose -p <STAND_ID> down -v --remove-orphans`. Дефолтный проект `storeops` скрипт не трогает никогда (#138).
3. `stand_id = stand-$(date +%s | tail -c 6)`.
4. Подобрать 3 свободных порта из 20000–39999 (проба `node net`, до 10 попыток на порт).
5. Поднять стек:

   ```bash
   CORE_EXPOSE=127.0.0.1:<core> WEB_EXPOSE=127.0.0.1:<web> PG_EXPOSE=127.0.0.1:<pg> \
     docker compose -f deploy/docker-compose.yml -p <stand_id> up -d --build
   ```

6. Записать `deploy/.env.stand` **до** ожидания готовности (`STAND_ID`, `CORE_PORT`, `WEB_PORT`, `PG_PORT`, URL) — чтобы упавший стенд можно было снять.
7. Ждать `GET http://127.0.0.1:<core>/actuator/health` до 180 с (шаг 3 с).
8. `BASE_URL=http://127.0.0.1:<core> bash scripts/smoke.sh --quick` — health + login dispatcher.
9. Напечатать UI/API URL и путь к состоянию.

### Шаг 4. `npm run e2e`

Раннер читает `WEB_PORT` из `deploy/.env.stand`, при отсутствии `node_modules` делает `npm ci`, затем:

```bash
cd web
STOREOPS_WEB_URL=http://127.0.0.1:<web> npm run e2e   # → node e2e/smoke.mjs
```

### Шаг 5. Взаимодействие с браузером

1. `chromium.launch({ channel: 'chromium', headless: true, args: ['--no-sandbox', '--disable-dev-shm-usage'] })`.
2. `newContext({ viewport: 1440×1000, locale: 'ru-RU' })`, `page.setDefaultTimeout(15_000)`.
3. Подписки на `pageerror` и `console.error` (исключая `favicon`) — накапливаются в `consoleErrors`.
4. `goto <WEB_URL>` (domcontentloaded) → форма логина.
5. Логин: `input[autocomplete="username"]` = `admin`, `input[autocomplete="current-password"]` = `Demo1234!`, клик `button:has-text("Войти")`.
6. Ожидания: URL больше не `/login` (20 с), виден `.ant-layout-sider`, в body есть «Системный администратор».
7. Скриншот `00-dispatcher.png` (fullPage).
8. Цикл по 9 страницам: клик `menuitem` по точному имени → `waitForURL('**/dispatcher/<slug>')` → `waitForFunction` (в `.ant-table-tbody` есть все ожидаемые подстроки, 20 с) → `$$eval` строк → проверка «непусто» → скриншот `NN-<slug>.png`.
9. Если `consoleErrors` не пуст — ошибка (первые 3 сообщения в тексте).
10. `browser.close()` в `finally`.

При ошибке: скриншот `failure.png`, `E2E FAIL: <message>`, `URL:`, первые 600 символов DOM, `process.exitCode = 1`.

### Шаг 6. Снятие стенда

`trap cleanup EXIT` в `e2e-smoke.sh`: если стенд поднимался и `KEEP_STAND != 1` — `bash scripts/stand.sh down`.

`stand.sh down`:

1. читает `STAND_ID` из `deploy/.env.stand`; если файла/ключа нет — ошибка (дефолтный `storeops` не снимается);
2. `docker compose -p <STAND_ID> down -v --remove-orphans`;
3. удаляет `deploy/.env.stand`.

### Шаг 7. Результат

- Успех: `E2E OK: 9 страниц; скриншоты — <path>`, exit 0.
- Провал: `E2E FAIL`, `failure.png`, exit 1.
- `e2e-smoke.sh` завершается ненулевым кодом, если упал `npm run e2e`; trap всё равно снимает стенд.

---

## 5. Кейсы

### 5.1 Логин и каркас

| Проверка | Ожидание |
|---|---|
| `goto /` без токена | SPA перебрасывает на `/login` |
| Заполнение формы | `admin` / `Demo1234!` |
| После клика «Войти» | URL не начинается с `/login` (до 20 с) |
| Layout | виден `.ant-layout-sider`, в body — «Системный администратор» |
| Артефакт | `00-dispatcher.png` |

### 5.2 Справочники

Данные — демо-сид `V200__demo_seed.sql`. Проверяется наличие ожидаемых подстрок в `tbody` и непустая таблица; число строк — справочно (зависит от сида и пагинации, «измерительная» строка AntD отфильтрована).

| # | Меню | slug | Ожидаемые подстроки | Строк в контр. прогоне 2026-11-18 (WSL2) |
|---|---|---|---|---|
| 1 | Сети | `networks` | `NET-ALPHA`, `NET-BETA`, `NET-GAMMA` | 3 |
| 2 | Зоны обслуживания | `service-zones` | `Север` | 3 |
| 3 | Магазины | `stores` | `ALFA-001` | 12 |
| 4 | Оборудование | `equipment` | `ALFA-001-RF-01` | 20 (из 32 записей) |
| 5 | Датчики | `sensors` | `ALFA-001-RF-01-T1` | 16 |
| 6 | Подрядчики | `contractors` | `ООО «СервисПро»` | 3 |
| 7 | Договоры | `contracts` | `AL-2026/001` | 5 |
| 8 | SLA-политики | `sla-policies` | `SLA-CRITICAL` | 4 |
| 9 | Планы ППР | `pm-plans` | `Ежемесячное ППР холодильного оборудования` | 2 |

Контрольный прогон `bash scripts/e2e-smoke.sh` (WSL2, 2026-11-18):

```text
Сети: 3 строк — ok
Зоны обслуживания: 3 строк — ok
Магазины: 12 строк — ok
Оборудование: 20 строк — ok
Датчики: 16 строк — ok
Подрядчики: 3 строк — ok
Договоры: 5 строк — ok
SLA-политики: 4 строк — ok
Планы ППР: 2 строк — ok
E2E OK: 9 страниц; скриншоты — .../web/artifacts/e2e
```

Стенд снят (`trap EXIT`), exit 0.

### 5.3 Технические и негативные кейсы

| Кейс | Поведение |
|---|---|
| Ошибка консоли | `pageerror` или `console.error` (кроме `favicon`) → весь прогон падает, первые 3 сообщения в ошибке |
| Пустая таблица | `nonEmpty.length === 0` → `E2E FAIL: <меню>: таблица пуста` |
| Неверный URL после клика | `waitForURL` — 15 с (default), `waitForFunction` — 20 с → `failure.png` |
| Неверный логин | форма остаётся на `/login` → `waitForURL` 20 с → `failure.png` |
| Отсутствие Chromium | preflight → `exit 1` до подъёма стенда |
| Нет `web/node_modules` | preflight → `ERR_MODULE_NOT_FOUND` (см. §7.3) |
| Стенд уже поднят | повторный `up` без `--fresh` → `stand.sh` отказывается |
| `down` без `.env.stand` | ошибка; дефолтный `storeops` не снимается |
| `KEEP_STAND=1` | стенд остаётся; снять — `bash scripts/stand.sh down` |
| `SIGSEGV` при старте браузера | `headless_shell` на ядре WSL2 5.10 → `channel: 'chromium'` (уже в коде) |
| `Executable doesn't exist` | кеш не соответствует пину → `cd web && npx playwright@1.56.1 install chromium` |
| `Failed to connect to the bus` | dbus-окружение → безвредно |

### 5.4 Core E2E (JUnit + Testcontainers)

Классы `*E2eTest` / `*E2ETest` в `core/src/test/java`; запуск — `./mvnw -B test`, в CI — job `test` (по изменениям `core/**`). Это не браузер: MockMvc + реальные адаптеры + `postgres:16-alpine`.

| Класс | Кейсы |
|---|---|
| `LifecycleE2eTest` | happy path: инцидент → assign → техник (чек-ин с гео, фото, чек-лист, запчасть, submit) → директор (ACCEPTED) → акт → close; reject → reopen → reassign; SLA breach → эскалация 2 уровней |
| `OpsWorkOrderE2ETest` | assign/reassign/cancel/close, 409-гонки, скоупы, фильтры, 404 |
| `OpsIncidentE2ETest` | создание, отмена инцидента и связанного наряда, 403/409 |
| `OpsPmPlanE2ETest` | CRUD, archive, генерация нарядов, идемпотентность |
| `AuthE2eTest` | вход, problem+json 401, `/me`, TTL/подмена токена |
| `UserManagementE2eTest` | CRUD пользователей, 409/400, роли, деактивация |
| `AuditE2eTest` | аудит-лог: actor, фильтры, пагинация, роли |
| `CheckInE2ETest`, `SubmitE2ETest`, `AcceptanceActE2ETest`, `VisitWorkE2ETest` | выполнение визита |
| `NotificationsApiE2ETest` | уведомления |

### 5.5 API-smoke (`scripts/smoke.sh`) — 23 шага

| # | Шаг | # | Шаг |
|---|---|---|---|
| 1 | Health `/actuator/health` | 13 | Фото ПОСЛЕ |
| 2 | Login dispatcher | 14 | Запчасть |
| 3 | Создать инцидент | 15 | Submit |
| 4 | Login contractor manager (cm-teplo) | 16 | Login store_director |
| 5 | Assign подрядчиком с чужим contractorId → 403 (негатив W6) | 17 | Приёмка REJECTED без причины → 400 (негатив контракта) |
| 6 | Assign | 18 | Приёмка ACCEPTED |
| 7 | Login technician | 19 | Акт DRAFT |
| 8 | Acknowledge | 20 | Login dispatcher (второй) |
| 9 | En-route | 21 | Close |
| 10 | Check-in (гео магазина) | 22 | Статус CLOSED |
| 11 | Checklist | 23 | Уведомления техника (`wo.assigned`) |
| 12 | Фото ДО | — | — |

`--quick` = шаги 1–2 (health + login dispatcher). Движок JSON — python3/python, fallback node; `jq` не используется. Фиксированные UUID и `Demo1234!` — из `V200__demo_seed.sql`. Фото генерируются скриптом (PNG без внешних зависимостей).

### 5.6 DOM-регресс (`scripts/dom-regression.sh`)

- `w3-regression.dom.test.tsx` — фазы 1–5: справочники, договоры, SLA, ППР, роли.
- `w4-regression.dom.test.tsx` — W4: «Мои наряды», ЖЦ, выполнение работ (фото через `postPhotoMultipart`).
- `w5-regression.dom.test.tsx` — W5: скоупы директора, инциденты, reject/accept.
- `w3-demo.dom.test.tsx` — фаза 6: сквозной демо-сценарий.
- Полный прогон поднимает три чистых стенда: W3 + W4 на одном (мутации W3 не трогают сид-наряды W4), затем свежий под W5 (нужен чистый том — сид WO-3 `SUBMITTED`) и свежий под демо; `--phases-1-5` — только W3 + W4; `KEEP_STAND=1` — оставить стенд.
- Среда: Node + vitest + jsdom + настоящий axios-адаптер к стенду (`VITE_STOREOPS_LIVE=1`, `VITE_STOREOPS_CORE_URL`).
- **Обязательная фаза регресс-приёмки итерации (W7+; урок W6-6):** любые изменения `web/src/test/liveDom/` (харнесс, наборы) и любые итерационные приёмки прогоняют полный `dom-regression.sh` (21 тест, включая фото-путь `postPhotoMultipart`) — hotfix #229 переписал `pngBytes`, и путь остался недоказанным до отдельного прогона.

---

## 6. CI

| Job | Триггер | Что делает |
|---|---|---|
| `pr-guard` | `pull_request` | формат заголовка `type(scope): summary (#N)` + ветка не отстала от main |
| `changes` | всегда | `dorny/paths-filter`: web/core/deploy/contract/scripts |
| `test` | `core/**` | JDK 21 + `./mvnw -B test` — включая core E2E (Testcontainers) |
| `docker-image` | `core/**` или `deploy/**` | `docker build -f deploy/Dockerfile` без публикации |
| `validate` | `docs/api/**` или `scripts/**`/`deploy/**` | `validate-openapi.py` + `scripts/tests/stand.test.sh` |
| `web` | `web/**` | `npm ci` → lint → typecheck → test → build |

- Браузерного job `web-e2e` **нет**: e2e-smoke требует полного стека в раннере (`docker compose` + `npx playwright install --with-deps chromium`); сейчас это локальный прогон. Job `web` браузер не поднимает.
- `concurrency` отменяет устаревшие прогоны при новом пуше (#198).
- Кнопка «Run workflow» (`workflow_dispatch`, #319) — полный прогон без гейтинга по путям: все выходы `changes` = `true`, `pr-guard` пропускается.
- Docs-only PR: тяжёлые job'ы пропускаются (`if` по `changes`), остаются `changes` и `pr-guard`.
- Локальный аналог CI: `cd web && npm ci && npm run lint && npm run typecheck && npm run test && npm run build`; core — `cd core && ./mvnw -B test`.

---

## 7. Артефакты и диагностика

### 7.1 Артефакты

| Файл | Когда |
|---|---|
| `web/artifacts/e2e/00-dispatcher.png` | после логина |
| `web/artifacts/e2e/01-networks.png` … `09-pm-plans.png` | после каждой страницы |
| `web/artifacts/e2e/failure.png` | при падении (после последнего успешного шага) |

Каталог `web/artifacts/` в `.gitignore`; путь можно переопределить `STOREOPS_ARTIFACTS`.

### 7.2 Диагностика

| Симптом | Причина | Решение |
|---|---|---|
| `SIGSEGV` при старте браузера | `headless_shell` на ядре WSL2 5.10 | `channel: 'chromium'` (уже в коде) |
| `Executable doesn't exist` | кеш `ms-playwright` не соответствует пину | `cd web && npx playwright@1.56.1 install chromium` |
| Preflight FAIL до стенда | дрейф кеша (#184) | установить сборку под пин, повторить |
| `ERR_MODULE_NOT_FOUND: playwright-core` | на чистом клоне нет `web/node_modules` | `cd web && npm ci` до запуска |
| `стенд ... уже поднят` | повторный `up` без `--fresh` | `bash scripts/stand.sh down` или `--fresh` |
| `нет файла состояния` при `down` | стенд не поднимался скриптом | проверить `docker compose -p <id> ...`; дефолтный `storeops` не трогать |
| Стенд остался после прогона | `KEEP_STAND=1` | `bash scripts/stand.sh down` |
| `Failed to connect to the bus` | окружение без dbus | безвредно |
| E2E зелёный, но UI «поехал» | e2e не проверяет визуал | смотреть скриншоты `web/artifacts/e2e/` |
| Логи контейнера | — | `docker compose -p <STAND_ID> logs core` / `logs web` |

### 7.3 Известная грабля: preflight раньше `npm ci`

`scripts/e2e-smoke.sh` вызывает preflight до проверки `node_modules`, а `preflight.mjs` импортирует `playwright-core`. На чистом клоне это даёт `ERR_MODULE_NOT_FOUND` вместо подсказки про Chromium. Рабочий обход: `cd web && npm ci`. Это порядок шагов, не баг сценария; при желании — отдельная задача на перенос `npm ci` перед preflight.

---

## 8. Что e2e не покрывает

- Мутации (создание/редактирование/архивация) и негативные ветки — `dom-regression.sh`.
- Полный ЖЦ наряда по API — `smoke.sh` (23 шага) и core E2E.
- Визуальную корректность (наложения, адаптив) — только скриншоты для ревью; авто-проверок нет.
- Кросс-браузерность: только Chromium.
- Точное число строк в таблицах: проверяется «непусто + ожидаемые подстроки», не количество.
- CI: job `web-e2e` не добавлен; прогон локальный.

---

## 9. Схемы

### 9.1 Слои проверок

```mermaid
flowchart TB
    E2E["Браузерный e2e<br/>Chromium + playwright-core<br/>логин, меню, 9 справочников"]
    DOM["DOM-регресс<br/>jsdom + реальный axios<br/>мутации, фильтры, 409, роли"]
    API["API-smoke<br/>curl + python/node<br/>23 шага ЖЦ"]
    CORE["Core E2E<br/>JUnit + MockMvc + Testcontainers<br/>ЖЦ, Ops, Auth, Audit"]
    E2E -->|"браузер"| DOM
    DOM -->|"HTTP к стенду"| API
    API -->|"контракт"| CORE
```

Стрелки — «опирается на», не порядок запуска.

### 9.2 Основной flow

```mermaid
flowchart TD
    S(["bash scripts/e2e-smoke.sh"]) --> PRE{"node web/e2e/preflight.mjs<br/>chromium под пин есть?"}
    PRE -->|"нет"| PFX["exit 1<br/>cd web && npx playwright@1.56.1 install chromium"]
    PRE -->|"да"| UP["scripts/stand.sh up --fresh"]

    subgraph ST["Изолированный стенд (compose -p stand-XXXXXX)"]
        E["deploy/.env есть?<br/>нет → .env.example + JWT_SECRET"] --> F["снять прежний стенд<br/>только если есть deploy/.env.stand"]
        F --> PT["3 свободных порта<br/>20000–39999, проба node net"]
        PT --> CMP["docker compose up -d --build<br/>postgres → core → web (nginx)"]
        CMP --> STF["записать deploy/.env.stand<br/>(до ожидания готовности)"]
        STF --> H["ждать GET /actuator/health<br/>до 180 с, шаг 3 с"]
        H --> SM["BASE_URL=... bash scripts/smoke.sh --quick<br/>health + login dispatcher"]
    end

    UP --> E
    SM --> PORT["WEB_PORT из deploy/.env.stand"]
    PORT --> NM{"web/node_modules?"}
    NM -->|"нет"| NPM["npm ci"]
    NPM --> RUN["STOREOPS_WEB_URL=http://127.0.0.1:WEB_PORT<br/>npm run e2e → node e2e/smoke.mjs"]
    NM -->|"есть"| RUN

    subgraph BR["Chromium + playwright-core"]
        L["launch: channel chromium, headless<br/>--no-sandbox --disable-dev-shm-usage"] --> CTX["newContext 1440×1000, ru-RU<br/>defaultTimeout 15 с"]
        CTX --> LOGIN["goto / → /login<br/>admin / Demo1234! → Войти"]
        LOGIN --> WAIT["URL ≠ /login (≤20 с)<br/>.ant-layout-sider + «Системный администратор»"]
        WAIT --> SHOT0["screenshot 00-dispatcher.png"]
        SHOT0 --> LOOP["9 меню: menuitem → /dispatcher/<slug><br/>wait tbody: ожидаемые строки"]
        LOOP --> ROWS["$$eval строк; пусто → FAIL<br/>screenshot NN-<slug>.png"]
    end

    RUN --> L
    ROWS --> CHK{"9 страниц OK?<br/>console/pageerror пусто?"}
    CHK -->|"да"| OK["stdout: E2E OK: 9 страниц<br/>exit 0"]
    CHK -->|"нет"| FAIL["failure.png + E2E FAIL<br/>URL + DOM-фрагмент, exitCode 1"]
    OK --> TRAP["trap EXIT: scripts/stand.sh down<br/>(если KEEP_STAND ≠ 1)"]
    FAIL --> TRAP
    TRAP --> DOWN["compose down -v --remove-orphans<br/>rm deploy/.env.stand"]
```

### 9.3 Последовательность

```mermaid
sequenceDiagram
    participant RUN as e2e-smoke.sh
    participant PRE as preflight.mjs
    participant ST as stand+compose
    participant CO as core
    participant PW as playwright-core
    participant BG as Chromium
    participant NG as nginx-SPA

    RUN->>PRE: node web/e2e/preflight.mjs
    PRE->>PRE: вычислить путь chromium (channel chromium, headless)
    alt сборки нет в кеше
        PRE-->>RUN: exit 1 + команда install
    else сборка есть
        PRE-->>RUN: ok
    end
    RUN->>ST: up --fresh
    ST->>ST: ensure .env, 3 порта
    ST->>ST: compose up --build
    ST->>CO: start (ждёт postgres)
    ST->>NG: start (ждёт core)
    ST->>CO: GET /actuator/health
    ST->>CO: smoke --quick
    ST-->>RUN: .env.stand (WEB_PORT)
    RUN->>PW: npm run e2e
    PW->>BG: launch channel chromium
    PW->>BG: newContext 1440x1000
    PW->>BG: goto http://127.0.0.1:WEB/
    BG->>NG: GET / (SPA)
    PW->>BG: fill login, click
    BG->>NG: POST /auth/login
    NG->>CO: proxy /auth/login
    CO-->>NG: 200 token + user
    NG-->>BG: 200 + SPA /dispatcher
    loop 9 страниц справочников
        PW->>BG: click menuitem
        BG->>NG: GET /api/<res>
        NG->>CO: proxy /api/*
        CO-->>NG: JSON
        NG-->>BG: 200 + таблица
        PW->>BG: wait + screenshot
    end
    PW->>BG: browser.close()
    ST->>ST: down -v, rm .env.stand
```

### 9.4 Жизненный цикл стенда

```mermaid
stateDiagram-v2
    [*] --> NoState
    NoState --> Building: up fresh
    Building --> Waiting: .env.stand записан
    Waiting --> Ready: health UP + smoke quick OK
    Ready --> Ready: e2e / KEEP_STAND=1
    Ready --> Down: trap EXIT / stand.sh down
    Down --> [*]: down -v + rm .env.stand
    Building --> Failed: health 180 с / smoke FAIL
    Failed --> Down: стенд остаётся для разбора
```

---

## 10. Ссылки

- `scripts/e2e-smoke.sh` — раннер браузерного e2e.
- `web/e2e/smoke.mjs` — набор (логин + 9 страниц).
- `web/e2e/preflight.mjs` — проверка сборки Chromium.
- `scripts/stand.sh` — изолированный стенд (workflow §6.1).
- `scripts/smoke.sh` — API-smoke (23 шага, `--quick`).
- `scripts/dom-regression.sh` — живой DOM-регресс (jsdom).
- [e2e-chromium.md](e2e-chromium.md) — исследование, факты окружения, история #161/#184/#194/#196.
- Issues: #161 (e2e-smoke), #184 (дрейф кеша), #194 (Windows-хост), #196 (preflight), #159 (DOM-регресс).

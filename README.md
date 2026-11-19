# storeops

Платформа эксплуатации инфраструктуры магазинов: управление инцидентами, планово-предупредительными работами (ППР), телеметрией оборудования и обслуживанием подрядчиками по трём торговым сетям.

**Статус:** бэк MVP-пилота **реализован и верифицирован** (494 теста, CI зелёный); `web/` — **итерации W1–W4 выполнены** (W1: каркас, HTTP-слой с RFC 7807, аутентификация, layout кабинетов с меню по ролям, nginx-раздача в compose — issues #2–#7; W2: «Диспетчерская» — конвейер нарядов: список с фильтрами и URL-sync, карточка с агрегатами и фото, действия диспетчера, регистрация инцидента с авто-нарядом — issues #40–#46; W3: «Справочники» — 9 экранов (сети, зоны, магазины, оборудование, датчики, подрядчики, договоры, SLA-политики, ППР-планы с генерацией нарядов) — issues #115–#124; W4: «Кабинет техника» — «Мои наряды» `/technician`, панель действий ЖЦ (принять → выехал → чек-ин с гео → сдать) и выполнение работ (фото ДО/ПОСЛЕ, чек-лист, запчасти) в карточке — issues #167–#172; регресс-приёмки без дефектов, открытые issues — бэклог оговорок W4 (реестр `docs/plans/web-w4-followups.md`, issues #179–#184)); следующий шаг — **W5 «Директор магазина»**; `mobile/` — после пилота. System Design v0.6.

## Структура (monorepo)

| Папка | Назначение | Статус |
|---|---|---|
| `core/` | **Бэкенд** — гексагональный модульный монолит (Java 21, Spring Boot 4.1, Maven, PostgreSQL 16). 6 контекстов, все точки замены целевой схемы за портами | ✅ реализован |
| `web/` | **SPA-кабинеты** — Vite + React 19 + TS strict + AntD 5 (ru-RU): axios + RFC 7807, логин с JWT только в памяти, layout с меню по ролям, nginx-раздача в compose | ✅ W1 + W2 + W3 + W4 выполнены (issues #2–#7, #40–#46, #115–#124, #167–#172); планы и журналы — `docs/plans/web-w1-plan.md`, `docs/plans/web-w2-plan.md`, `docs/plans/web-w3-plan.md`, `docs/plans/web-w4-plan.md` (+ ранбуки регресса `web-w3-regression.md`, `web-w4-regression.md`); quickstart и демо-сценарии W1–W4 — `web/README.md` |
| `mobile/` | Мобильное приложение подрядчика (Flutter, offline-first — после пилота, ADR-4/D1) | план |
| `deploy/` | Dockerfile + docker-compose пилота (web/nginx на 8081 + core на 8080 + postgres:16), `nginx/default.conf` — статика SPA + reverse-proxy | ✅ |
| `scripts/` | `smoke.sh` — сквозной сценарий 20 шагов по HTTP; `stand.sh` — изолированный стенд задачи на свободных портах (workflow §6.1); `dom-regression.sh` — живой DOM-регресс W3 в jsdom; `e2e-smoke.sh` — e2e-smoke в Chromium (стенд → прогон → снятие); `tests/stand.test.sh` — тесты стенда | ✅ |
| `docs/` | Проектная документация + отчёты сессий | ✅ |

## Быстрый старт

```bash
cd deploy && cp .env.example .env   # задать PG_PASSWORD, JWT_SECRET
docker compose up -d --build
# web (SPA): http://localhost:8081  |  core (API): http://localhost:8080
# swagger: http://localhost:8080/swagger-ui.html  |  health: /actuator/health
bash ../scripts/smoke.sh            # сквозной happy-path (демо-пароль Demo1234!)
```

Для **изолированного стенда задачи** (чистый том, свободные порты, задачи можно
работать параллельно) — `bash scripts/stand.sh up --fresh` (URL в выводе и
`deploy/.env.stand`; `deploy/.env` создаётся из `.env.example` при первом запуске),
снять — `bash scripts/stand.sh down` (workflow §6.1).

`smoke.sh` бьёт прямо в `core:8080` и от nginx не зависит; вход в SPA —
`http://localhost:8081` под сид-пользователем (см. `web/README.md`).
Разработка: [core/README.md](core/README.md) — конвенции (Hexagonal/DDD, TDD-протокол, Boot 4 отличия).

## Документация

- [System Design v0.5](docs/system-design.md) — архитектура, ADR-1..8 (ADR-8 — реализация пилота и отклонения за портами), NFR, roadmap, риски
- [Диаграммы (mermaid)](docs/diagrams.md) — as-built ядра (ADR-8), C4 L1/L2 целевой схемы, ЖЦ наряда (flow + sequence), user journey техника
- [API контракт](docs/api/openapi.yaml) — OpenAPI 3.1 всех пилотных эндпоинтов (+ swagger-ui на живом стеке)
- [Контекст задачи](docs/TASK-CONTEXT.md) — история решений, открытые вопросы Q1–Q6, backlog
- [Отчёт сессии 2026-11-09](docs/session-2026-11-09/README.md) — как реализован пилот: методика мультиагентной разработки, каталог дефектов, детальный дальнейший план
- [Flow разработки](docs/development-workflow.md) — **обязателен для всех изменений**: issue → PR → ревью + зелёный CI → Squash and merge; §3.4 worktree-изоляция, §7.2 pre-push self-check (перед каждым push), §7.3 исключение для CI-сбоев биллинга
- [Отчёт сессии 2026-11-09 (вечер)](docs/session-2026-11-09-w1-flow/README.md) — план W1 и введение flow: решения, валидация pr-guard, грабли
- [Отчёт сессии 2026-11-10 (W1-1)](docs/session-2026-11-10-w1-1/README.md) — каркас web/: хронология, верификация, решения по версиям стека, грабли CI
- [Отчёт сессии 2026-11-11 (W1-2)](docs/session-2026-11-11-w1-2/README.md) — HTTP-клиент + RFC 7807 + тосты: фактический контракт ошибок (фикстуры с живого бэка), решения, грабли
- [Отчёт сессии 2026-11-13 (W1-3)](docs/session-2026-11-13-w1-3/README.md) — аутентификация: логин, JWT в памяти, 401-интерцептор, RouteGuard; решения и грабли (stale dev-сервер, редирект в authenticating)
- [Отчёт сессии 2026-11-14 (W1-4)](docs/session-2026-11-14-w1-4/README.md) — layout кабинетов, меню по ролям (7 сид-ролей), заглушки; решения и грабли (goto при токене в памяти, одно-ролевой сид)
- [Отчёт сессии 2026-11-14 (W1-5)](docs/session-2026-11-14-w1-5/README.md) — nginx в compose (web :8081 + reverse-proxy); решения (mount конфига, proxy без URI) и грабли
- [План W3 «Справочники»](docs/plans/web-w3-plan.md) + [ранбук регресс-приёмки](docs/plans/web-w3-regression.md) — 9 экранов справочников и ППР; журнал §8 (+ §8.1 — фиксы в ходе итерации)
- [План W4 «Кабинет техника»](docs/plans/web-w4-plan.md) + [ранбук регресс-приёмки](docs/plans/web-w4-regression.md) — «Мои наряды», acknowledge/en-route, чек-ин с гео, фото до/после, чек-лист, запчасти, submit; журнал §8
- [Реестр оговорок W4](docs/plans/web-w4-followups.md) — 6 пунктов-задач #179–#184 (CHECKLIST_PHOTO, чек-ин без гео, адаптив AppLayout, TLS + чек-ин с телефона, label свободного чек-листа, chromium-доки); два пункта требуют решения владельца (контракт b2b)
- [Браузерная верификация и e2e-smoke](docs/e2e-chromium.md) — факты окружения, решение (jsdom-регресс основной, Chromium — дым), запуск `bash scripts/e2e-smoke.sh`
- [E2E-проверки: полный flow](docs/e2e-flow.md) — слои проверок (core E2E / API-smoke / DOM-регресс / Chromium), шаги, команды, среды, кейсы, mermaid-схемы
- [Отчёт сессии 2026-11-17 (W3-9, финал W3)](docs/session-2026-11-17-w3-9/README.md) — регресс W3-1…W3-8, ролевые проверки, сквозной демо-сценарий; дефектов не найдено
- [Отчёт сессии 2026-11-17 (W4-5, финал W4)](docs/session-2026-11-17-w4-5/README.md) — регресс W4-1…W4-4, совместная работа панелей, ролевые проверки, демо-сценарий W4; дефектов не найдено
- [Отчёт сессии 2026-11-18 (ручная проверка в браузере ZCode)](docs/session-2026-11-18-browser-manual/README.md) — интерактивный прогон без тест-скриптов: диаграмма и таблица шагов (бизнес-действие / ожидаемый результат в сущностях / что проверяем), последовательный лог, полный ЖЦ наряда, роли; дефектов не найдено

## Ключевые решения (кратко)

- **ADR-1:** модульный монолит (операционное ядро) + выделенный телеметрический контур (фаза 2)
- **ADR-2:** Temporal для SLA-таймеров целевой схемы; **в пилоте — встроенный планировщик** за портом `SlaTimerPort` (ADR-8)
- **ADR-3/5:** PostgreSQL (+ RLS целевой схеме; в пилоте — сервисная изоляция), VictoriaMetrics для телеметрии (фаза 2)
- **ADR-6:** Kafka как шина; **в пилоте — transactional outbox + poller** (`EVENTS_MODE`)
- **ADR-7/D1:** пилот = single-VM docker-compose, подрядчик через адаптивный веб, без нативного мобайла
- **ADR-8:** реализация пилота — отклонения (scheduler/JWT/локальный том) изолированы портами

## CI

GitHub Actions (`.github/workflows/ci.yml`): тесты (Testcontainers PostgreSQL) + сборка Docker-образа — на push/PR в `main`; с W1-1 — job `web` (lint → typecheck → test → build для `web/`, запускается при изменениях `web/**` или workflow) и job `pr-guard` (формат заголовка PR + свежесть ветки). GitLab CI (`.gitlab-ci.yml`) готов и ждёт решения Q1 (принцип переносимости, system-design раздел 5).

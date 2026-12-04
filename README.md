# GLM Hands-off Development

Эксперимент по организации полного цикла разработки программного обеспечения без непосредственного участия разработчика с использованием моделей GLM.

В качестве исходной задачи взят текст из вакансии Senior Java Developer (AI, агентская разработка): "разработка новой платформы Эксплуатации — системы управления инцидентами, плановыми работами, телеметрией и обслуживанием магазинов подрядчиками по трём торговым сетям группы компаний" 

Цель: проверить в рамках базовой подписки на 1 месяц, насколько модели GLM способны самостоятельно справляться с инженерными задачами на всех этапах разработки: от анализа требований и проектирования архитектуры до написания кода, тестирования, проверки качества и исправления ошибок.

---

# storeops

Платформа эксплуатации инфраструктуры магазинов: управление инцидентами, планово-предупредительными работами (ППР), телеметрией оборудования и обслуживанием подрядчиками по трём торговым сетям.

**[Первичные требования](docs/initial-requirements.md)**

**[System Design](docs/system-design.md)**

**[Roadmap](docs/roadmap.md)**

## Структура (monorepo)

| Папка | Назначение | Статус |
|---|---|---|
| `core/` | **Бэкенд** — гексагональный модульный монолит (Java 21, Spring Boot 4.1, Maven, PostgreSQL 16). 6 контекстов, все точки замены целевой схемы за портами | ✅ реализован |
| `web/` | **SPA-кабинеты** — Vite + React 19 + TS strict + AntD 5 (ru-RU): axios + RFC 7807, логин с JWT только в памяти, layout с меню по ролям, nginx-раздача в compose | ✅ выполнены (W1–W8) |
| `mobile/` | Мобильное приложение подрядчика (Flutter, offline-first — после пилота, ADR-4/D1) | план |
| `deploy/` | Dockerfile + docker-compose пилота (web/nginx на 8081 + core на 8080 + postgres:16), `nginx/default.conf` — статика SPA + reverse-proxy | ✅ |
| `scripts/` | `smoke.sh` — сквозной сценарий 23 шагов по HTTP; `stand.sh` — изолированный стенд задачи на свободных портах (workflow §6.1); `dom-regression.sh` — живой DOM-регресс (W3/W4/W5 + демо-сценарий) в jsdom; `e2e-smoke.sh` — e2e-smoke в Chromium (стенд → прогон → снятие); `validate-openapi.py` — CI-валидация `docs/api/openapi.yaml` (issue #129); `status-refresh.sh` — актуализирует шапку `docs/status.md` по `origin/main` и проверяет упоминание открытых issues; `tests/stand.test.sh` и `tests/status-refresh.test.sh` — тесты скриптов | ✅ |
| `docs/` | Проектная документация: `system-design.md` (v0.7, ADR-1..8), `roles.md` — источник истины по ролям и правам, `development-workflow.md` — обязательный flow разработки, `diagrams.md`, `api/openapi.yaml`, планы итераций `plans/`, отчёты сессий `sessions/`, техаудит пилота `pilot_technical_audit.md` | ✅ |

## Быстрый старт

```bash
cd deploy && cp .env.example .env   # задать PG_PASSWORD, JWT_SECRET
docker compose up -d --build
# web (SPA): http://localhost:8081  |  core (API): http://localhost:8080
# swagger: http://localhost:8080/swagger-ui.html  |  health: /actuator/health
bash ../scripts/smoke.sh            # сквозной happy-path (демо-пароль Demo1234!)
```

Для работы над отдельной задачей предусмотрен **изолированный стенд** — он
поднимается в собственном compose-проекте на свободных портах и с чистым томом
данных, поэтому несколько задач можно вести параллельно (workflow §6.1):

```bash
bash scripts/stand.sh up --fresh   # поднять стенд (URL — в выводе команды и в deploy/.env.stand)
bash scripts/stand.sh down         # снять стенд
```

При первом запуске `deploy/.env` создаётся из `.env.example` автоматически.

Кроме того:

- `smoke.sh` обращается к API напрямую — `core:8080` — и от nginx не зависит.
- Вход в SPA: `http://localhost:8081` под сид-пользователем (подробности — `web/README.md`).
- Конвенции разработки (Hexagonal/DDD, TDD-протокол, отличия Boot 4) — в [core/README.md](core/README.md).

## Документация

- [Flow разработки](docs/development-workflow.md) — **обязателен для всех изменений**: issue → PR → ревью + зелёный CI → Squash and merge; §3.4 worktree-изоляция, §7.2 pre-push self-check (перед каждым push), §7.3 исключение для CI-сбоев биллинга
- [Матрица ролей и прав](docs/roles.md) — источник истины по ролям: «действие × роль» с условиями и инвариантами для 7 ролей, кабинеты web
- [System Design](docs/system-design.md) — архитектура, ADR-1..8 (ADR-8 — реализация пилота и отклонения за портами), NFR, roadmap, риски
- [Диаграммы (mermaid)](docs/diagrams.md) — as-built ядра (ADR-8), C4 L1/L2 целевой схемы, ЖЦ наряда (flow + sequence), user journey техника
- [API контракт](docs/api/openapi.yaml) — OpenAPI 3.1 всех пилотных эндпоинтов (+ swagger-ui на живом стеке)
- [E2E-проверки: полный flow](docs/e2e-flow.md) — слои проверок (core E2E / API-smoke / DOM-регресс / Chromium), шаги, команды, среды, кейсы, mermaid-схемы
- [Браузерная верификация и e2e-smoke](docs/e2e-chromium.md) — факты окружения, решение (jsdom-регресс основной, Chromium — smoke), запуск `bash scripts/e2e-smoke.sh`
- [Статус проекта](docs/status.md) — таблица фаз с отчётами приёмки, тесты, открытые задачи, следующий этап
- [Технический аудит пилота](docs/pilot_technical_audit.md) — 19 задач P0–P3 и вопросы Q-01–Q-12, рекомендуемый порядок выполнения
- [Контекст задачи](docs/TASK-CONTEXT.md) — история решений, открытые вопросы Q1–Q6, backlog
- [Отчёты сессий](docs/sessions/) — хронология всех сессий: итерации W1–W8, регресс-приёмки, ручные браузерные проверки, сводный реестр открытых вопросов/хвостов
- [Планы итераций](docs/plans/) — планы и журналы итераций W1–W8, ранбуки регресс-приёмок, реестр оговорок W4

## Ключевые решения (кратко)

- **ADR-1:** модульный монолит (операционное ядро) + выделенный телеметрический контур (фаза 2)
- **ADR-2:** Temporal для SLA-таймеров целевой схемы; **в пилоте — встроенный планировщик** за портом `SlaTimerPort` (ADR-8)
- **ADR-3/5:** PostgreSQL (+ RLS целевой схеме; в пилоте — сервисная изоляция), VictoriaMetrics для телеметрии (фаза 2)
- **ADR-6:** Kafka как шина; **в пилоте — transactional outbox + poller** (`EVENTS_MODE`)
- **ADR-7/D1:** пилот = single-VM docker-compose, подрядчик через адаптивный веб, без нативного мобайла
- **ADR-8:** реализация пилота — отклонения (scheduler/JWT/локальный том) изолированы портами

## CI

GitHub Actions ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)) — на push в `main` и на PR. Кнопка «Run workflow» в Actions даёт полный прогон без гейтинга по путям (#319). Устаревший прогон ветки/PR отменяется новым пушем — экономия billed-минут (#198).

| Джоба | Что делает | Когда запускается |
|---|---|---|
| `changes` | определяет изменённые пути — гейтинг остальных джоб | всегда |
| `test` | core-тесты (unit + integration + E2E) на Testcontainers PostgreSQL | `core/**` или workflow |
| `docker-image` | сборка образа `storeops/core` без публикации | `core/**`, `deploy/**` или workflow |
| `validate` | валидация openapi-контракта + тесты стенда `stand.sh` | `docs/api/**`, `scripts/**`, `deploy/**` или workflow |
| `web` | lint → typecheck → test → build для `web/` | `web/**` или workflow |
| `pr-guard` | формат заголовка PR (`type(scope): суть (#issue)`) + свежесть ветки относительно `main` | только PR |

GitLab CI (`.gitlab-ci.yml`) готов и ждёт решения Q1 (принцип переносимости, system-design раздел 5).

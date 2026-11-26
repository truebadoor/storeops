# 01. Отчёт о реализации MVP-пилота бэка

## 1. Исходные решения сессии (согласованы с заказчиком до старта)

| Развилка | Решение | Обоснование |
|---|---|---|
| SLA-движок | Встроенный планировщик (таблица `sla_timer` + poller), не Temporal | Скоуп «app + bd»; фолбэк из раздела «Риски» system-design; порт `SlaTimerPort` изолирует замену |
| Аутентификация | Self-issued JWT HS256 в core, не Keycloak | Скоуп; порт `TokenPort` изолирует миграцию на OIDC |
| Фото/вложения | Локальный docker-том, не MinIO | Скоуп; порт `StoragePort` изолирует замену на S3 |
| Стек | **Java 21 + Maven** (заменили Kotlin+Gradle из плана по требованию заказчика) | — |
| Spring Boot | 4.1.x (планировали 3.5.x — на 2026-11 Initializr уже отдаёт только линию 4.x) | Boot 4-грабли задокументированы в `core/README.md` и каталоге дефектов |
| Верификация | Полная (Docker доступен): Testcontainers + compose + smoke | — |

## 2. Архитектура как построена

Bounded context = пакет `ru.storeops.core.<ctx>` с внутренним гексагоном `domain / application / infrastructure.{persistence,web}`. Домен — POJO без Spring/JPA. Кросс-контекстные связи — только по id через порты.

### Порты published language (провайдер → потребители)

| Порт | Провайдер | Потребители |
|---|---|---|
| `WorkOrderPort`, `WorkOrderSnapshot` | ops | fulfillment, flow |
| `PmGenerationPort` | ops | flow (шедулер ППР) |
| `ActLookupPort`, `ActSnapshot` | fulfillment | ops (детальный вид наряда) |
| `SlaPolicyLookupPort`, `SlaPolicySnapshot` | contracting | ops |
| `ContractZoneLookupPort` | contracting (адаптер A) | ops (валидация assign) |
| `UserLookupPort`, `UserSnapshot` | identity | ops, flow (матрица уведомлений) |
| `StoreLookupPort`, `StoreSnapshot` | directory | fulfillment (гео-чек-ин) |
| `NetworkStoresLookupPort` | directory (адаптер A) | ops (генерация ППР) |
| `SlaTimerPort` | flow | ops (дедлайны по переходам ЖЦ) |

Инфраструктурные порты (shared): `EventPublisher` (outbox), `StoragePort` (локальный том), `TokenPort` (JWT), `CurrentUserPort`, `ClockPort` (детерминизм тестов), `NotificationChannelPort` (in-app + logging-заглушки email/sms).

### ЖЦ наряда (переходы валидируются в агрегате)

`NEW → ASSIGNED → ACKNOWLEDGED → EN_ROUTE → IN_PROGRESS → SUBMITTED → ACCEPTED → CLOSED`; ветки: `SUBMITTED → REOPENED` (reject приёмки, перезапуск RESOLUTION-дедлайна, работы заново) → `ASSIGNED` (assign, не reassign); `CANCELLED` — до IN_PROGRESS включительно. История статусов — коллекция внутри агрегата; события собираются агрегатом и публикуются в outbox в той же транзакции.

События: `incident.created`, `wo.created|assigned|reassigned|acknowledged|en_route|checkin|submitted|accepted|rejected|closed|cancelled`, `wo.sla_breached|sla_escalated`, `pm.generated`, `act.created|confirmed`, `user.created|updated` → outbox → in-process хендлеры (уведомления, аудит).

### Схема БД (Flyway)

- **V1** — полный DDL ~20 таблиц (справочники, договорной блок, identity, ops, fulfillment, flow, audit с append-only триггером), sequences `wo_number_seq`/`act_number_seq`, CHECK-и по enum, уникальности
- **V110** — индексы identity (A не понадобились, B внес)
- **V120** — `work_order.checklist_template jsonb` (шаблон ППР копируется в наряд)
- **V130** — скоуп-колонки актов (`network_id/contractor_id/store_id`) для фильтров без кросс-контекстных JPA-связей
- **V200** — демо-сид: 3 сети, 3 зоны, 12 магазинов, 32 ед. оборудования, 16 датчиков, 3 подрядчика, 5 договоров (полное покрытие зон), 4 SLA-политики, 18 пользователей всех 7 ролей, 5 нарядов на ключевых стадиях ЖЦ с актами/визитами/историей/таймерами

Диапазоны миграций агентов: A=V100–109 (не понадобились), B=V110–119, C=V120–129, D=V130–139, E=V140–149 (не понадобились), F=V200+. V1 не правился никем.

### Матрица «агент → зона → тесты»

| Агент | Зона | Тесты | Ключевые corner-cases |
|---|---|---|---|
| A | directory + contracting | 104 | дубликаты кодов/ИНН → 409; каскадная архивация; идемпотентная архивация; RBAC скоупов (чужое → 404, не 403); активация договора требует зону; bug: @Modifying delete без clearAutomatically терял зоны |
| B | identity + аудит | 74 | login (bcrypt, тайминг-выравнивание), stateless TTL, append-only аудита (триггер, 2 теста), фильтры /api/audit, UserLookupAdapter |
| C | ops (инциденты, ППР, ЖЦ) | 104 | полная матрица переходов (38 юнит-тестов), двойной assign, cancel в терминальных, идемпотентная генерация ППР, события в outbox, скоуп подрядчика, overdueOnly |
| D | fulfillment (визиты, приёмка, акты) | 82 | гео-гаверсинус (+вне радиуса не блокирует), идемпотентный чек-ин, submit-гейт (фото ДО+ПОСЛЕ+чек-лист), ACL вложений, сквозные с реальным WorkOrderPort |
| E | flow (SLA, уведомления) | 58 | граница due_at включительно, эскалация L2 ровно один раз, дедуп уведомлений, proxy-path шедулеров, ManualClock-детерминизм |
| F | seed + smoke + deploy | 7 + smoke 20/20 | применение V1+V200 на чистой БД, консистентность сида, нумерация продолжается через API без коллизий |
| интегр. | e2e/LifecycleE2eTest | 3 | кросс-контекстный happy-path, reject→assign, SLA-эскалация L2 на реальных адаптерах |

## 3. Инфраструктура

- **deploy/Dockerfile** — multi-stage: maven:3.9-temurin-21 (кэш deps) → temurin-21-jre-alpine, non-root user, healthcheck
- **deploy/docker-compose.yml** — postgres:16-alpine + core; healthchecks с `depends_on: condition`; тома pgdata/photos; `JWT_SECRET` required (fail-fast); PG наружу закрыт (127.0.0.1)
- **scripts/smoke.sh** — 20 шагов полного ЖЦ по HTTP; `--quick`/`--verbose`; JSON-движок python3→node fallback; идемпотентные операции с уникальным `RUN_ID` per-run
- **CI** — GitHub Actions и GitLab CI (Q1 не решён, оба по принципу переносимости): тесты (Testcontainers) + сборка образа

## 4. Числа

406 файлов / 32 540 строк в первом коммите; 466 тестов; образ `storeops/core:0.1.0-SNAPSHOT` = 276 МБ; стек поднимается до `UP` за ~12 с (после pull образов); smoke ~15 с; CI ~3 мин.

# Сводный реестр открытых вопросов, задач и хвостов — сверка 2026-11-27

**Дата:** 2026-11-27
**База сверки:** main `cefc1d5` (после squash-мерджа PR #279); core 530/530, web 501/522 (+21 skip liveDom); открытые issues: #249, #182.
**Метод:** полный разбор всех session-отчётов (`docs/sessions/` — 21 каталог / 51 файл), планов итераций и ранбуков (`docs/plans/` — 16 файлов), системных документов ([system-design](../../system-design.md), [TASK-CONTEXT](../../TASK-CONTEXT.md), [development-workflow](../../development-workflow.md), [e2e-flow](../../e2e-flow.md)), всех README, а также **всех 138 issues GitHub с телами и комментариями** (фильтр по маркерам «отложено / вне границ / оговорка / кандидат / не проверено / остаток»). Каждый найденный пункт сверен с фактическим кодом и трекером; устаревшее отброшено (пример: «ручной ввод координат — вне границ W4» против реализованного #180, PR #277).
**Гигиена — вне реестра:** битые ссылки после 43e88bf, устаревшие счётчики/комментарии, мёртвый `SectionStubPage`, мусорные ветки — выделены в [issue #278](https://github.com/truebadoor/storeops/issues/278) и закрыты [PR #279](https://github.com/truebadoor/storeops/pull/279) (squash `cefc1d5`).
**Назначение:** единая точка входа для планирования следующего цикла (Блок 2 «Прод-выкатка пилота» либо бэклог). Пункты сгруппированы по типу; у каждого — источники и статус на дату сверки. Номера строк — на дату сверки, могут дрейфовать; пути файлов стабильны. Исторические очепятки session-отчётов сознательно не фиксировались (прецедент «исторические отчёты не трогаем», #184/PR #164).

---

## 1. Открытые issues на GitHub (2)

### 1.1 [#249](https://github.com/truebadoor/storeops/issues/249) — сид-пользователи с `network_id=NULL` не получают сетевые уведомления ⚠️ решение владельца

- **Факт (регресс W7-3, чистый том):** `wo.assigned`/`wo.accepted` доставляются (техник + менеджер подрядчика), но `wo.closed` — в outbox есть, в `notification` 0 записей (директор пусто); `wo.rejected` доставлен только менеджеру подрядчика, диспетчер сети пусто.
- **Корневая причина:** сид V200 даёт директорам и диспетчеру `network_id = NULL` («без ограничений»), а матрица `NotificationRule` адресует получателей через `findActiveByRoleAndNetwork(role, networkId)` — **точный матч** `network_id` (`UserSpecifications.of`). Правила «DISPATCHER сети» и «DIRECTOR магазина сети» не находят ни одного получателя. На свежом томе события `wo.rejected` / `wo.closed` / `wo.sla_breached` не доставляются никому, кроме менеджера подрядчика.
- **Варианты решения (в issue, требуют выбора):** (1) проставить `network_id` в сиде V200 — b2b-влияние на read-скоупы, нужна перепроверка W2–W6; (2) точечный фикс `NotificationRule`/`UserLookupAdapter`: NULL-network получатель включается в любую сеть («глобальные») + тесты; (3) принять как есть (уведомления только исполнителям/менеджерам).
- **Влияние:** ценность колокольчика W7 для диспетчера/директора на пилоте — без решения по этим событиям она почти нулевая.
- **Источники:** [issue #249](https://github.com/truebadoor/storeops/issues/249) (полный разбор, код `NotificationRule:93/:106`); отчёт [session-2026-11-22-w7-3](../session-2026-11-22-w7-3/README.md) (продукт-находка Ф2); [web/README «Ограничение пилота»](../../../web/README.md); TASK-CONTEXT п.36; план [web-w7-plan.md](../../plans/web-w7-plan.md) §8 (журнал W7-3).

### 1.2 [#182](https://github.com/truebadoor/storeops/issues/182) — TLS на пилотной ВМ + приёмочная проверка чек-ина с телефона (гео = secure context) — критичный пункт чек-листа выката

- **Природа:** Geolocation API браузер отдаёт только в secure context (`https://…` или `http://localhost`); телефон техника через LAN-IP `http://192.168.x.x` — гео не будет вообще (тост «Геолокация не поддерживается…»). Свойство платформы, не дефект кода; целевая схема пилота (system-design §8.6) закладывает nginx 443/TLS (certbot или self-signed), но это конфигурация выката.
- **AC из issue:** ВМ отдаёт SPA по HTTPS (80 → редирект/закрыт); чек-ин с реального телефона успешен с корректным `geofenceOk`; пункт внесён в приёмочный чек-лист выката (Блок 2); предупреждение в web/README для демо с телефона.
- **Статус:** открыто; единственная незакрытая оговорка W4 ([реестр оговорок](../../plans/web-w4-followups.md) §4, задача-реестр #185).
- **Источники:** [issue #182](https://github.com/truebadoor/storeops/issues/182); [web/README (secure context)](../../../web/README.md); [system-design §8.6](../../system-design.md); TASK-CONTEXT п.31 (постановка в задачи).

---

## 2. Открытые вопросы заказчику (не подтверждены)

### 2.1 Q1–Q6 — базовый блок открытых вопросов

> ⚠️ Все допущения из таблицы Q не подтверждены заказчиком ([system-design §0](../../system-design.md)). РФ-контекст — экстраполяция аналитика по косвенным признакам, не факт; не возводить в аксиому при новых решениях (правило AGENTS.md).

| # | Вопрос | Влияние | Что уже заблокировано/развито в проекте |
|---|---|---|---|
| Q1 | Юрисдикция; on-prem? реестр ВПО? КИИ? | CI/CD, карты, Postgres Pro vs PostgreSQL, 152-ФЗ | Два активных CI-конфига (GitHub Actions + ждущий `.gitlab-ci.yml`); строка национальных замен в стеке |
| Q2 | Интеграция с 1С — есть ли? (допущение аналитика) | Коннектор, модель актов | `ActExportPort` определён «в пустоту»; статус актов DRAFT/CONFIRMED готовы |
| Q3 | Реальное число магазинов/датчиков | Масштаб телеметрии | 5 000 магазинов / 8–10 тыс. msg/s — расчётная точка проектирования |
| Q4 | Своя IoT-платформа или готовая | Состав телеметрического контура | Фаза 2 (EMQX/Kafka/VictoriaMetrics) не начиналась |
| Q5 | Складской контур запчастей? | Доменная модель | Сейчас — только фиксация расхода (`part_consumption`) |
| Q6 | Приложение для сотрудников магазинов? | Состав клиентов | Магазин — веб-кабинет директора (W5) |

- **Источники:** [system-design §0 «Открытые вопросы (Q)»](../../system-design.md); [TASK-CONTEXT §5](../../TASK-CONTEXT.md); [05-next-plan Блок 0.1](../session-2026-11-09/05-next-plan.md) («Q1 — в первую очередь»).

### 2.2 REOPENED-флоу (повторное исполнение после reject) — реализовано, но не подтверждено заказчиком

- Поведение реализовано и проверено: reject → REOPENED → чек-ин назначенного техника напрямую (`WorkOrder.checkIn` допускает `EN_ROUTE|REOPENED`) → новый визит со своим чек-листом/фото → submit → повторная приёмка; cancel из REOPENED запрещён; SLA-resolution перезапускается. Полная ветка покрыта ручной проверкой 2026-11-22 (13/14 переходов ЖЦ) и приёмками W5/W6.
- Открытое: подтвердить флоу у заказчика и зафиксировать цельный сценарий в openapi (бэклог-пункт «`ReworkFlow`: повторный цикл после reject — согласовать с заказчиком и зафиксировать в openapi», 05-next-plan P2). В контракте REOPENED фигурирует в summaries эндпоинтов, цельного описания сценария нет.
- **Источники:** [04-verification-ops.md («После REOPENED работа выполняется заново: … подтвердить флоу у заказчика»)](../session-2026-11-09/04-verification-ops.md); [05-next-plan Блок 6 P2](../session-2026-11-09/05-next-plan.md); [browser-manual 2026-11-22 (§REOPENED)](../session-2026-11-22-browser-manual/README.md); [TASK-CONTEXT §5](../../TASK-CONTEXT.md).

### 2.3 Допущения в контракте, не подтверждённые заказчиком

- `timezone` default `Europe/Moscow` и паттерн ИНН `^[0-9]{10,12}$` в openapi — РФ-специфика без пометки «вопрос»; при недостижимости Q1 — пересмотреть ([план W3](../../plans/web-w3-plan.md) §спецификации, [TASK-CONTEXT §4](../../TASK-CONTEXT.md)).

---

## 3. Блок 2 «Прод-выкатка пилота» — не начат (следующий этап по роадмапу)

Плановый объём — [05-next-plan Блок 2](../session-2026-11-09/05-next-plan.md) (~2–3 дня + закупка ВМ). Состояние на дату сверки:

| # | Пункт | Состояние | Источник |
|---|---|---|---|
| 3.1 | ВМ 8 vCPU / 32 ГБ / 300+ ГБ SSD, Ubuntu 22.04+, Docker + compose plugin | не закуплена/не настроена | 05-next-plan Блок 2.1; [system-design §8.6](../../system-design.md) |
| 3.2 | `.env` с боевыми секретами; **ротация `JWT_SECRET`** при выкатке | не сделана; dev-секрет вшит в core (локальный запуск) | 05-next-plan Блок 0.4; [core/README](../../../core/README.md) |
| 3.3 | TLS — см. [#182](https://github.com/truebadoor/storeops/issues/182): 443, редирект 80→443, приёмка чек-ина с телефона | не сделано (критичный пункт выката) | §1.2 реестра |
| 3.4 | **Бэкапы PG** (`pg_dump` по cron → вторая машина; WAL→S3 — только при 2 ВМ) | **не настроены вообще** — в `deploy/`/`scripts/` нет ничего про бэкап (grep 2026-11-27) | 05-next-plan Блок 2.3; [04-verification-ops.md «Бэкапы PG в пилоте не настроены»](../session-2026-11-09/04-verification-ops.md) |
| 3.5 | Бэкап тома `photos` (локальное хранилище без репликации) | том есть в compose, бэкапа нет | 04-verification-ops.md; [deploy/docker-compose.yml](../../../deploy/docker-compose.yml) |
| 3.6 | `WEB_EXPOSE=0.0.0.0:80:80` на пилотной ВМ (переопределение в `.env`, без правки compose) | не применялось (dev — 8081) | [session-2026-11-14-w1-5/02-decisions.md](../session-2026-11-14-w1-5/02-decisions.md) |
| 3.7 | Приёмочный прогон: `smoke.sh --quick` в CI деплоя + happy-path с заказчиком; обучение dispatcher/technician/director (сценарии = демо W2/W4/W5 в web/README) | не начиналось | 05-next-plan Блок 2.4–2.5 |

---

## 4. CI и инфраструктура

### 4.1 CI на main красный с 2026-11-17 — биллинг GitHub Actions (главный операционный риск)

- **Факты (проверено 2026-11-27):** последний зелёный прогон main — `a8c66b3` (#44147895091, 2026-11-17 18:26); все последующие push-прогоны — `failure` с аннотацией «The job was not started because recent account payments have failed or your spending limit needs to be increased» — джобы не стартуют вовсе (проверено на свежайшем прогоне #45833087464).
- **Последствия:** ~50 коммитов (W5–W8, b2b #205/#221, #183, #180, docs) верифицированы только локальной заменой по [workflow §7.3](../../development-workflow.md) — полные CI-прогоны на них не выполнялись.
- **Действие:** восстановить биллинг (сброс квоты привязан к биллинг-дню аккаунта = 7-е число → **2026-12-07**, либо поднять spending limit) → `gh run rerun 45833087464` или новый push на main.
- **Источники:** gh run list (сверка 2026-11-27); [development-workflow §7.3](../../development-workflow.md); TASK-CONTEXT п.31 (первая фиксация биллинг-блокера).

### 4.2 Branch protection недоступен; «резиновый» pr-guard

- GitHub Free + приватный репозиторий → branch protection / rulesets API отдают 403 («Upgrade to GitHub Pro…»); включена только настройка squash-only (`allow_squash_merge=true`).
- `pr-guard` (формат заголовка + свежесть ветки) красный технически **не блокирует** кнопку мерджа; payload для перехода на Pro подготовлен.
- CODEOWNERS-файла нет (Блок 0.2 из 05-next-plan — не сделано).
- При переходе на GitHub Pro применить чек-лист [development-workflow §9](../../development-workflow.md): обязательные чеки на кнопке мерджа, запрет force-push, require PR, linear history.
- **Источники:** [development-workflow §9](../../development-workflow.md); [план W1](../../plans/web-w1-plan.md) («недоступно на GitHub Free», payload); [05-next-plan Блок 6 P1](../session-2026-11-09/05-next-plan.md); проверка API 2026-11-27.

### 4.3 web-образ не собирается в CI (кандидат, не заведён)

- Джоба `docker-image` собирает только core (`deploy/Dockerfile`); `web/Dockerfile` проверяется лишь локально. Из W1-5: «добавление сборки web в CI не входит в скоуп issue #6; если нужно — отдельный issue `ci: build web image`» — кандидат **не заведён** до сих пор.
- **Источник:** [session-2026-11-14-w1-5/02-decisions.md](../session-2026-11-14-w1-5/02-decisions.md); [`.github/workflows/ci.yml`](../../../.github/workflows/ci.yml) (джоба docker-image).

### 4.4 Healthcheck сервиса web в compose отсутствует

- Сервис `web` зависит от core (`service_healthy`), собственного healthcheck нет — nginx-контейнер без пробы (пункт «healthcheck сервиса web» прямо назван не сделанным в отчёте W1-5).
- **Источник:** [session-2026-11-14-w1-5/01-session-report.md](../session-2026-11-14-w1-5/01-session-report.md); [deploy/docker-compose.yml](../../../deploy/docker-compose.yml).

### 4.5 e2e-джоба `web-e2e` в CI не добавлена

- Решение по #161: полный Chromium-стек в раннере не требовался, e2e-smoke — локальный; систематический console-аудит остаётся за `scripts/e2e-smoke.sh`.
- **Источники:** [e2e-flow.md (таблица слоёв, «нет (job web-e2e не добавлен)»)](../../e2e-flow.md); [e2e-chromium.md](../../e2e-chromium.md).

### 4.6 GitLab CI — второй активный конфиг до решения Q1

- `.gitlab-ci.yml` готов и ждёт решения Q1 (принцип переносимости, system-design раздел 5); до тех пор — два конфига с риском дрейфа.
- **Источники:** [README (CI)](../../../README.md); [web/README (CI)](../../../web/README.md).

### 4.7 Грабля зависшего check-run

- Check-run может застыть в `status=in_progress` при `conclusion=success`; `gh run rerun --failed` отказывает — лечить полным `gh run rerun <id>` после `completed`.
- **Источник:** [session-2026-11-14-w1-6/03-gotchas-findings.md](../session-2026-11-14-w1-6/03-gotchas-findings.md).

---

## 5. Технический backlog (05-next-plan Блок 6) — сверено с кодом main `cefc1d5`

### 5.1 P1 — до внешнего пилота

| Пункт | Статус по коду 2026-11-27 | Источник |
|---|---|---|
| Branch protection + CODEOWNERS | недоступно на Free; CODEOWNERS нет | §4.2; 05-next-plan Блок 6 P1 |
| Структурированные логи (JSON) + traceId в problem+json; Sentry/GlitchTip | в коде ничего (grep: logging-конфига/traceId нет) | 05-next-plan Блок 6 P1 |
| Метрики Micrometer → Grafana (счётчики ЖЦ, SLA-бречей) | только actuator exposure в `application.yml`; счётчиков нет | 05-next-plan Блок 6 P1 |
| Нагрузочная проверка диспетчерских списков (N+1 имён) | «ок для пилота», известное место | 05-next-plan; [04-verification-ops.md](../session-2026-11-09/04-verification-ops.md) («N+1 по именам … — ок для пилота») |

### 5.2 P2 — ближайшая эволюция бэка

| Пункт | Статус по коду 2026-11-27 | Источник |
|---|---|---|
| `NetworkLookupPort` / `ServiceZoneLookupPort` в published language directory | **не реализованы** (есть Contractor/SlaPolicy/Store/User/SlaTimer/Act и пр.; contracting валидирует FK) | 05-next-plan Блок 6 P2; [TASK-CONTEXT «Backlog после пилота»](../../TASK-CONTEXT.md) |
| Авто-перевод договоров в EXPIRED по сроку | **нет**; срок проверяется только при activate/assign | TASK-CONTEXT backlog; [план W3](../../plans/web-w3-plan.md) («авто-EXPIRED — backlog P2») |
| JWT revocation при деактивации | **нет**; подтверждено W8: заблокированный с живым токеном работает до конца TTL (12 ч, `JWT_TTL_MINUTES:720`) | [план W8 §7](../../plans/web-w8-plan.md); отчёт [session-2026-11-22-w8](../session-2026-11-22-w8/README.md) |
| Хранение `accuracyM` чек-ина | **не сохраняется** (колонки нет): после #180 поле валидируется (`MANUAL`+`accuracyM` → 400), но не пишется | 04-verification-ops.md («accuracyM … принимается, но не сохраняется»); [VisitService.java](../../../core/src/main/java/ru/storeops/core/fulfillment/application/VisitService.java) (#180-комментарии) |
| `ReworkFlow` — зафиксировать в openapi | REOPENED есть в summaries эндпоинтов, цельного сценария нет; связан с §2.2 | 05-next-plan Блок 6 P2 |
| Авто-планировщик ППР | cron есть, **выключен** (`PM_ENABLED:false`, `PM_CRON:0 0 5 * * *`); `generateDue()` реализован — включается в фазе 2 | [application.yml](../../../core/src/main/resources/application.yml); 05-next-plan Блок 4.4 |
| ~~Ревью MapStruct против ручных мапперов~~ | **закрыто** (#37, 2026-11-14: MapStruct удалён из pom) | TASK-CONTEXT п.20 |

### 5.3 P3 — по мере роста

- **RLS (ADR-5 полный)** — policies не включены, изоляция сервисным слоем + тесты ([04-verification-ops.md](../session-2026-11-09/04-verification-ops.md), 05-next-plan Блок 6 P3).
- **WebSocket-уведомления** (замена polling 30с) — вне границ W1/W7, P3 backlog ([план W7 «вне границ»](../../plans/web-w7-plan.md)).
- **Складской контур запчастей** — только после Q5 (05-next-plan P3).
- **Идемпотентные ключи на всех мутациях API** — сейчас только чек-ин/фото (`clientOperationId`) (05-next-plan P3).

### 5.4 Кандидаты из сессий, НЕ заведённые в issues («ждут команды»)

Из сводного отчёта W5 ([session-2026-11-21-w5-session/README.md §4](../session-2026-11-21-w5-session/README.md)) — предлагалось заводить «при планировании следующего цикла»:

1. **Двойная «Закрыть» в модале закрытия наряда** (кнопка панели + cancelText модала — UX-мелочь; подтверждена повторно в browser-manual 2026-11-21, §3 п.3).
2. **Остаточные CI-оптимизации к 2026-12-07** (после #199 «сокращение расхода минут») — к моменту восстановления биллинга.
3. **Заведение пилотного бэклога** (EXPIRED-договоры, JWT-ревокация, accuracyM, авто-планировщик ППР — §5.2) отдельными issues.

---

## 6. Продуктовые хвосты итераций (вне границ, нигде не сделано)

| # | Пункт | Детали | Источник |
|---|---|---|---|
| 6.1 | **Отмена/редактирование инцидента в UI** | `POST /api/incidents/{id}/cancel` в openapi есть; в `web/src` вызовов нет (grep 2026-11-27). Директор отменять не может (контракт — DISPATCHER). | issue #45 «вне границ»; [план W5](../../plans/web-w5-plan.md) («редактирование/отмена инцидентов … — вне W5»); [openapi.yaml](../../api/openapi.yaml) `/api/incidents/{id}/cancel` |
| 6.2 | Телеметрийные инциденты (`source=TELEMETRY`) | зарезервировано в домене/БД; rule engine — фаза 2 | issue #45; 05-next-plan Блок 4.3 |
| 6.3 | **Unarchive справочников** | архивация односторонняя у всех сущностей; restore-эндпоинтов в openapi нет (grep 2026-11-27) | [план W3 §1](../../plans/web-w3-plan.md); [ранбук W3](../../plans/web-w3-regression.md) |
| 6.4 | **Серверная сортировка списков** | `sort` в контракте не экспонирован (grep по openapi — 0); бэк отдаёт `createdAt DESC`; решение зафиксировано в W2-0 и повторено в W3–W5 | [план W2 §решений](../../plans/web-w2-plan.md); планы W3/W4/W5 |
| 6.5 | Фильтры на списках договоров / SLA-политик / ППР-планов | отсутствуют («без фильтров — sort в контракте нет») | [ранбук W3](../../plans/web-w3-regression.md) |
| 6.6 | Справочник «категории работ» | нет; `incident.category` — свободная строка ≤64 | [план W3 §1](../../plans/web-w3-plan.md) |
| 6.7 | **`unreadOnly`-фильтр уведомлений + лента с пагинацией** | параметр в openapi есть, фронт не использует; UI — Popover последних 20, ленты нет | issue #242 «вне границ»; [план W7 §3](../../plans/web-w7-plan.md); [openapi.yaml](../../api/openapi.yaml) `/api/notifications` |
| 6.8 | Стагнация вкладки «Наряды» директора после создания инцидента | новый авто-наряд появляется только после «Обновить»; W5-4 починила только refetch при **смене** вкладок (решение владельца «поправь в этом PR») | [ранбук W5](../../plans/web-w5-regression.md); [план W5](../../plans/web-w5-plan.md); PR #215 |
| 6.9 | Скоуп инцидентов подрядчика «по зонам договоров» | не реализован: CONTRACTOR-пользователю инциденты не показываются (403) | [04-verification-ops.md](../session-2026-11-09/04-verification-ops.md) |
| 6.10 | Статус визита не рендерится в секции «Визиты» карточки | признано отсутствием UI-требования (завершённость видна косвенно); ожидание рансбука W4 не поправлено | [session-2026-11-17-w4-5](../session-2026-11-17-w4-5/README.md) (отчёт Ф3); [ранбук W4](../../plans/web-w4-regression.md) |
| 6.12 | Offline-режим и `mobile/` (Flutter) | после пилота (ADR-4/D1); API готово к мобайлу (идемпотентность с первого дня) | [system-design ADR-4](../../system-design.md); [README (mobile/ — после пилота)](../../../README.md) |

### 6.11 Code-splitting / предупреждение о размере чанка — подробный разбор

**Задача:** [#282](https://github.com/truebadoor/storeops/issues/282) — заведена 2026-11-28 из этого реестра (полный разбор, варианты (a)/(b)/(c) с ценой, рекомендация).

- **Факт (сборка 2026-11-27):** один чанк на всё приложение — `dist/assets/index-*.js` **1 629 kB min / 493 kB gzip** (плюс `index.html` 0,33 kB). Предупреждение «Some chunks are larger than 500 kB after minification» — дефолтный порог Vite; секции `build` в [vite.config.ts](../../../web/vite.config.ts) нет вовсе.
- **История.** На заглушке W1-1 (2026-11-10) бандл был 534 kB min / 173 kB gzip — «размер AntD в одном чанке»; отложение зафиксировано осознанно: «код-сплиттинг/лимиты чанков — не в границах W1-1; вернуться при наполнении экранами (W2+), когда появится что делить» ([session-2026-11-10-w1-1/03-gotchas-findings.md](../session-2026-11-10-w1-1/03-gotchas-findings.md)). Экраны наполнились (W2–W8, 20+ страниц), пункт не возвращён; ворнинг рутинно повторяется в каждой приёмке (W3-9 «предупреждение о размере чанка — как в W1/W2», W4-5, сборка 2026-11-27).
- **Почему один чанк.** Все страницы импортированы статически в [App.tsx](../../../web/src/app/App.tsx) (список/карточка наряда, 9 страниц W3, кабинеты W4–W8, модалки) — `React.lazy`/`Suspense` в `src` ноль вхождений (grep 2026-11-27). Основной вес: antd 5.29 + `@ant-design/icons` + react-dom + react-router 8 + axios; собственный код приложения (включая словари подписей `workOrderUiData`/`workOrderUi`) — меньшая доля.
- **Влияние по ролям/средам.** nginx раздаёт `/assets` immutable с gzip (`client_max_body_size`/`gzip` в [nginx/default.conf](../../../deploy/nginx/default.conf)) — в LAN/на ВМ первый заход <1 с, дальше кэш между релизами. Эффект заметен на слабой мобильной связи, а главный «полевой» сценарий D1 — техник (W4) в подвалах/холодных цехах с телефоном, которому нужны 2–3 экрана из 20+: ограничение бьёт ровно по роли, под которую #181 делал мобильный адаптив.
- **Варианты:**
  - **(a) поднять `build.chunkSizeWarningLimit`** — косметика: убирает ворнинг, ничего не меняет, маскирует дальнейший рост; 2 строки.
  - **(b) vendor-сплит** (antd / react-dom отдельными чанками) — выигрыш в кэше между релизами (деплой SPA не инвалидирует кэш библиотек); суммарный объём первого захода не уменьшается, ворнинг останется на antd-чанке. Нюанс стека: vite 8.3.7 собирает через **rolldown** — настройка через `build.rolldownOptions` (`advancedChunks`), а не классический rollup `manualChunks`.
  - **(c) route-based `React.lazy` + Suspense** по страницам `App.tsx` + (b) — техник грузит только «Мои наряды»+карточку (~100–150 kB gzip вместо 493), чанки ~150–400 kB — ворнинг уходит сам. Цена ~0,5–1 день: обёртка импортов, fallback в Suspense, перегон 501 юнит-теста + контрольный полный `dom-regression.sh` (React.lazy в jsdom/vitest работает; проверки liveDom-харнесса уже `waitFor`-based).
- **Рекомендация:** пилот в LAN не блокирует — Блок 2 можно не ждать; сделать (c)+(b) до полевых испытаний техников на телефонах (точка #182), либо минимально (b) ближайшим техдолг-PR. Решение/реализация — в задаче [#282](https://github.com/truebadoor/storeops/issues/282).

---

## 7. Принятые ограничения и расхождения контракт↔бэк (as designed)

Ограничения, зафиксированные в планах/отчётах/фикстурах как сознательные; **не дефекты**, но источники честных оговорок при демо и база для решений фазы MVP-полный.

| # | Ограничение | Источник |
|---|---|---|
| 7.1 | Действия (assign/reassign/cancel/close/submit/acceptance) возвращают **подмножество `WorkOrderView` без агрегатов** — фронт обязан перечитывать GET (урок W2-4) | [fixtures/README «Наблюдения W5»](../../../web/src/api/fixtures/README.md); javadoc `WorkOrderStateView`; [план W2](../../plans/web-w2-plan.md) |
| 7.2 | `POST /api/pm-plans/{id}/generate`: openapi объявляет `requestBody: required: true`, бэк принимает запрос **без тела** | [fixtures/README](../../../web/src/api/fixtures/README.md) (наблюдения W3) |
| 7.3 | 401 логина (controller handler, с `instance`) ≠ 401 security-фильтра (без `instance`); поля `type`/`instance` присутствуют не всегда; `errors[]` — только у 400 | [fixtures/README](../../../web/src/api/fixtures/README.md) (наблюдения W1-2/W7) |
| 7.4 | Порядок списка уведомлений **не специфицирован** — UI не полагается на порядок | [fixtures/README (наблюдения W7)](../../../web/src/api/fixtures/README.md) |
| 7.5 | Доставка уведомлений и записи аудита отстают ~2 с (outbox-poller) — после действия ждать 3–5 с | [web/README](../../../web/README.md); отчёт [session-2026-11-22-w8](../session-2026-11-22-w8/README.md) |
| 7.6 | Чек-ин **вне геозоны не блокируется** — визит создаётся с `geofenceOk=false` («допустимо, но попадает в отчёты») — осознанно | [04-verification-ops.md](../session-2026-11-09/04-verification-ops.md); [план W4](../../plans/web-w4-plan.md) |
| 7.7 | Повторный чек-ин в IN_PROGRESS — no-op на бэке; фронт кнопку повторно не гейтит | [план W4](../../plans/web-w4-plan.md) |
| 7.8 | `PATCH /api/users/{id}` аддитивный: null = «не менять» — **очистить email/phone/скоуп нельзя** | [план W8 §7](../../plans/web-w8-plan.md); отчёт W8 |
| 7.9 | Блокировка пользователя не отзывает активные JWT (см. P2 §5.2) | план W8 §7 |
| 7.10 | Датчики **не архивируются каскадно** с оборудованием — остаются «Активна»; попап предупреждает (as-designed) | [session-2026-11-17-w3-9](../session-2026-11-17-w3-9/README.md); [browser-manual 2026-11-18 (шаг 11)](../session-2026-11-18-browser-manual/README.md); `EquipmentService.archive` (grep) |
| 7.11 | Наряд SUBMITTED у магазина **без директора висит бесконечно** (эскалации нет) — «кандидат в backlog сида/бэка», не заведён | [session-2026-11-15-w2-6/02-decisions.md](../session-2026-11-15-w2-6/02-decisions.md) |
| 7.12 | NEW-наряды подрядчику не видны (404) — «забрать» нельзя (b2b-решение W6-1) | [fixtures/README](../../../web/src/api/fixtures/README.md); [web/README](../../../web/README.md) |
| 7.13 | Порядок валидаций бэка: malformed-JSON → **400 раньше ролевых 403** (curl-пробы прав «пустым телом» не работают) | [session-2026-11-17-w3-9/02-gotchas.md](../session-2026-11-17-w3-9/02-gotchas.md) |
| 7.14 | Email/SMS-каналы пишутся в лог (`NOTIFICATION_CHANNELS:IN_APP` по умолчанию) | [application.yml](../../../core/src/main/resources/application.yml); 04-verification-ops.md |
| 7.15 | Одно-ролевой сид: смена роли = перелогин; union-меню и empty-state покрыты только юнит-тестами | [session-2026-11-14-w1-4/03-gotchas-findings.md](../session-2026-11-14-w1-4/03-gotchas-findings.md) |
| 7.16 | Токен только в памяти: F5/goto = ре-логин (ADR-8, осознанно); refresh-токенов нет | [web/README](../../../web/README.md); ADR-8 |

---

## 8. Хвосты верификации (проверено частично — из отчётов регрессов/ручных проверок)

- **ophead**: assign-модал только открывался, сабмит не проверен живьём (право OPERATIONS_HEAD на assign в openapi/бэке есть) — [session-2026-11-15-w2-6/01-session-report.md](../session-2026-11-15-w2-6/01-session-report.md), повторено в 04-regression-after-fixes.
- **Шаблонный чек-лист ППР в live-прогонах не исполнялся** (WO-2 с шаблоном только открывали; исполнялся только свободный чек-лист инцидента) — [ранбук W4](../../plans/web-w4-regression.md), [план W4 §8](../../plans/web-w4-plan.md).
- **Плановое окно assign через UI** (RangePicker в автоматизации — rc-picker не коммитит значения в Form) не проверялось живо; только API-проба — [session-2026-11-15-w2-6/02-decisions.md](../session-2026-11-15-w2-6/02-decisions.md).
- **400-инлайн ошибок формы инцидента** в живом UI не воспроизводился честными данными (фронт валидирует те же правила) — подтверждён юнит-тестом фикстуры — [ранбук W2](../../plans/web-w2-regression.md).
- **204-ветка удаления запчасти** (до submit) фикстурой не снята — [fixtures/README](../../../web/src/api/fixtures/README.md).
- **409 повторного чек-ина по наряду с активным визитом** фикстурой не снимали — [fixtures/README](../../../web/src/api/fixtures/README.md).
- **Гео по LAN-IP `http://`** на стенде невоспроизводимо (127.0.0.1 = secure context) — закрывается #182 — [ранбук W4](../../plans/web-w4-regression.md).
- **Рендер `oneOf`** (#205 приёмки, #183 чек-листа) в swagger/redoc — «опционально проверить локально, вне CI», факта проверки не зафиксировано — [план W5](../../plans/web-w5-plan.md).

---

## 9. Живые грабли среды (Windows-хост) — действующие

Сводка ограничений окружения, продолжающих действовать (подробности — по источникам):

- **Кириллица в curl-argv ломает UTF-8** → тела только `--data-binary @file` (первый прогон съёма испортил сид-наряд WO-3) — [fixtures/README](../../../web/src/api/fixtures/README.md), [ранбук W5](../../plans/web-w5-regression.md), [session-2026-11-21-w5-session §5](../session-2026-11-21-w5-session/README.md).
- **`/tmp` Git Bash ≠ `/tmp` node** — файл в node передавать через stdin/cygpath — [session-2026-11-15-w2-6/03-gotchas-findings.md](../session-2026-11-15-w2-6/03-gotchas-findings.md).
- **Скрипты без execute-бита** — запускать `bash scripts/…` (chmod локально, режим не коммитить) — #138, [ранбук W3](../../plans/web-w3-regression.md).
- **`headless_shell` сегфолтится** — только полный Chromium (`channel: 'chromium'`) — [e2e-chromium.md](../../e2e-chromium.md).
- **goto/полный reload = ре-логин** (токен в памяти) — программная навигация в прогонах — планы W2–W7, [web/README](../../../web/README.md).
- **IAB ZCode**: только программные клики, file upload не поддерживается (подмена fetch), скриншоты сломаны, открытый модал перекрывает меню — [browser-manual 2026-11-18 §5](../session-2026-11-18-browser-manual/README.md), [browser-manual 2026-11-21 §2](../session-2026-11-21-browser-manual-w5/README.md).
- **Stale Vite dev-server без прокси** — «работает», но `/api` → 200 HTML; проверять по content-type — [session-2026-11-13-w1-3/03-gotchas-findings.md](../session-2026-11-13-w1-3/03-gotchas-findings.md).
- **Docker registry таймауты** при pull — повтор `stand.sh up` — [session-2026-11-15-w3-6/01-session-report.md](../session-2026-11-15-w3-6/01-session-report.md).
- **AntD-кварки тестов/прогонов**: Segmented с общим radio-name; `Form.useWatch` не видит `setFieldValue` без `Form.Item`; обе панели Tabs остаются в DOM; тосты problem+json в `.ant-notification`, success в `.ant-message`; кнопка с иконкой меняет accessible name — [session-2026-11-21-w5-session §5](../session-2026-11-21-w5-session/README.md), журнал [W7](../../plans/web-w7-plan.md) §8, [liveDom README](../../../web/src/test/liveDom/README.md).
- **CRLF-warnings git на Windows** — норма, не дефект — [ранбук W4](../../plans/web-w4-regression.md).
- ~~python = Store-заглушки~~ — **устарело**: python 3.12.10 налажен 2026-11-17 (shim `~/bin/python3`, `validate-openapi.py` зелёный) — TASK-CONTEXT п.31.

---

## 10. Рекомендуемый порядок (позиция сверки, не решение)

1. **Биллинг CI + rerun main** (§4.1) — без восстановления квоты основной канал верификации остаётся в §7.3-режиме; после 2026-12-07 сбросится сам, при spending limit — раньше.
2. **#249** — самый дешёвый продукт-фикс с максимальным эффектом для демо (вариант 2 — точечный фикс матрицы; вариант 1 — b2b с перепроверкой скоупов W2–W6; выбор за владельцем).
3. **Блок 2** (§3) с #182 как обязательным пунктом чек-листа выката (бэкапы, секреты, TLS, приёмка, обучение).
4. **Заведение кандидатов** §5.4 в issues при планировании следующего цикла (плюс — по потребности — пункты §6: отмена инцидента и unarchive — самые вероятные запросы эксплуатации).

---

**Связанные документы:** [TASK-CONTEXT](../../TASK-CONTEXT.md) (§2 хронология, §5 Q1–Q6, §6 backlog) · [реестр оговорок W4](../../plans/web-w4-followups.md) · [05-next-plan](../session-2026-11-09/05-next-plan.md) (Блоки 0–6) · [development-workflow](../../development-workflow.md) (§7.2/§7.3/§9) · issue #278 / PR #279 (гигиена, закрыто).

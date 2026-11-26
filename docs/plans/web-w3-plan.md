# План W3 — web/: справочники и договоры (диспетчерская)

**Дата:** 2026-11-15
**База:** [`05-next-plan.md`](../sessions/session-2026-11-09/05-next-plan.md) (Блок 1, итерация W3 «Диспетчер: справочники и договоры»), `docs/system-design.md` v0.4 (ADR-5/8), контракт `docs/api/openapi.yaml` (реализован в `core/` полностью; шаг W3-1 дополняет его archive-операциями зон/датчиков/SLA — **единственное изменение контракта в итерации**), [`web-w2-plan.md`](web-w2-plan.md) (итерация W2 завершена — конвейер нарядов диспетчерской).
**Задачи:** GitHub issues [#115 … #124](https://github.com/truebadoor/storeops/issues?q=is%3Aissue+W3) — W3-0…W3-9, по одной на шаг.
**Статус:** итерация выполнена (журнал — §8).
**Формат работы:** каждый шаг выполняется в **отдельной сессии** (можно новой, без истории), по итогам — полная верификация и PR. Шаги **строго последовательные** (прецедент W2: потенциально параллелимые пары отклонены владельцем — трение ребейзов/ревью/стендов не окупается; после каркаса W3-2 шаги W3-3…W3-8 правят только «свои» файлы — пары через worktrees возможны, но только по явному решению владельца на месте). Этот документ — мастер-план; issue — выжимка шага со ссылкой сюда.

---

## 1. Цель и границы W3

Раздел «Справочники» + «ППР-планы» в рабочем кабинете `/dispatcher`: CRUD сетей, зон обслуживания, магазинов, оборудования, датчиков (архивация; у магазина — с каскадом на оборудование), подрядчиков и договоров (зоны, activate/terminate), SLA-политик; ППР-планы с действием «Сгенерировать наряды» (наряды origin=PM). Решения владельца 2026-11-15: экраны справочников живут в `/dispatcher` (кнопки записи видны всем ролям кабинета, право записи решает бэк; `/admin` остаётся заглушкой до W8 «пользователи + аудит»); ППР-планы включены в W3; archive-эндпоинты ServiceZone/Sensor/SlaPolicy добавляются в core (W3-1). Итерация **почти чисто фронтендовая**: контракт реализован в core полностью, кроме W3-1.

**Вне границ W3:**

- итерации W4–W8: кабинет техника (адаптив, check-in, фото), директор магазина, подрядчик, уведомления, `/admin` (пользователи, аудит);
- unarchive справочников (архивация односторонняя, как у всех сущностей);
- авто-EXPIRED договоров шедулером (backlog P2), управление пользователями (`/api/users` — W8);
- справочник «категории работ» (в контракте нет — `incident.category` свободная строка ≤64);
- real-time / WebSocket / live-обновления; серверная сортировка списков (`sort` в контракте не экспонирован — как в W2, сортировку колонок не включать);
- изменения контракта и бэка после мерджа W3-1 (в т.ч. «попутные» исправления openapi — дефект = отдельный issue);
- ролевой UI-гейтинг кнопок записи (кнопки видны всем ролям кабинета; 403 → тост из problem+json — прецедент W2 §7 «права на close»);
- телеметрия (`source=TELEMETRY`, фаза 2), мобильный Flutter (ADR-4), интеграция 1С (Q2).

## 2. Общие требования к исполнителю (обязательны для каждой задачи W3-N)

Применение **проектного flow** ([`docs/development-workflow.md`](../development-workflow.md)) к задачам W3.

1. **Старт сессии:** прочитать `AGENTS.md`, этот план (целиком §2 + спецификацию своего шага в §5), свой issue. Правила репозитория в силе: нейминг `storeops/core` / БД `storeops` (не `eks`, не `exploit`); WorkOrder — единая сущность инцидентов и ППР через `origin`; РФ-контекст — допущение, не аксиома.
2. **Git-флоу:** изменения — в **git worktree** (workflow §3.4, обязателен): `git worktree add -b <ветка> ../storeops-wt-<N> origin/main` + `cp deploy/.env` (и `.env.stand` при наличии); ветка `feat/w3-<N>-<slug>` от свежего `main` (docs-шаги — `docs/w3-0-plan`, `docs/w3-9-acceptance`); коммиты — conventional, атомарные; **PR в `main`**: заголовок `type(scope): W3-<N> <суть> (#<issue>)` (станет заголовком squash-коммита), в описании — «Closes #<issue>», что сделано, как верифицировано (команды + вывод), DOM-выдержки для UI; при отставании — rebase (job `pr-guard` краснеет иначе); мердж — только **Squash and merge** после (а) ревью владельца и (б) зелёного CI. После мерджа — `git worktree remove` + удаление ветки.
3. **Один шаг = один PR = один issue.** Посторонние изменения не допускаются: дефекты бэка/контракта (после W3-1 — включая openapi) — отдельными issues, в своём PR не чинить.
4. **Верификация на живом стеке** (workflow §6.1): стенд задачи — `bash scripts/stand.sh up --fresh` (свободные порты 20000–39999, свой compose-проект, чистый том, readiness, `smoke.sh --quick` сам; URL — `deploy/.env.stand`); чек-лист шага прогоняется **целиком** против живого стека (все сид-пользователи, пароль `Demo1234!`); незачёркнутый пункт = задача не готова; результаты — в PR. UI-верификация — DOM браузерного агента (скриншоты IAB в этом окружении не работают — грабля W1; `goto` = full load = затирание токена в памяти — программная навигация/клики). По завершении — `stand.sh down`. Мутации не переживают границу задач; исключение — фиксы того же issue в той же сессии.
5. **Контракт и бэк не менять** — единственное исключение: **W3-1** (archive-эндпоинты зон/датчиков/SLA + `openapi.yaml` + `web/src/api/types.ts` одним PR, решение владельца 2026-11-15). Все остальные шаги — чисто фронтендовые, контракт заморожен.
6. **Код:** TypeScript strict; ESLint без ошибок; AntD 5 без кастомного CSS; весь HTTP — только в `src/api`; токен только в памяти (F5 = ре-логин); списки справочников — серверная пагинация 20/50; URL-sync фильтров; фикстуры — с живого бэка с provenance (образец — fixtures W2-1); `DIRECTORY_PAGE_SIZE=200` селектов W2 не трогать.
7. **Секреты** в код/коммиты не попадают (демо-пароль `Demo1234!` — только в документации/чек-листах).
8. По завершении шага — обновить строку своего шага в §8 «Журнал выполнения» тем же PR; squash-ша всех шагов сводятся в журнале шагом W3-9.

## 3. Стек и соглашения

Стек и структура каталогов зафиксированы в W1-1 ([`web-w1-plan.md` §3](web-w1-plan.md)), заморожены: Vite + React 19 + TS strict + AntD 5 (ru-RU) + react-router + axios; каталоги `src/api` / `src/app` / `src/pages` / `src/components`; HTTP-инфраструктура W1-2 (`http.ts`, `problem.ts` → `ApiError`, `showProblem`) и auth W1-3 — без изменений.

**Ключевые факты контракта W3** (детали — `docs/api/openapi.yaml`, теги `directory` / `contracting` / `pm-plans`; все списки — `?page=&size=` → `PageEnvelope`, ошибки — RFC 7807; DELETE нет нигде — soft-archive):

| Сущность | Эндпоинты | Обязательные поля (Upsert) | Особенности |
|---|---|---|---|
| Network | GET/POST `/api/networks`, GET/PATCH `/{id}`, POST `/{id}/archive` | `code` ≤32, `name` | архив — 409 при активных магазинах; чтение скоупится по claim `network_id` (фикс #86); запись — ADMIN |
| ServiceZone | GET/POST `/api/service-zones`, GET/PATCH `/{id}`, archive — **W3-1** | `name`, `description?` | запись — ADMIN |
| Store | GET/POST `/api/stores`, GET/PATCH `/{id}`, POST `/{id}/archive` | `networkId`, `code` ≤32, `name`; `serviceZoneId?`, `address?`, `latitude?`, `longitude?`, `timezone` (default `Europe/Moscow`) | архив **каскадно архивирует активное оборудование**, идемпотентно; запись — ADMIN + NETWORK_MANAGER (своя сеть) |
| Equipment | GET/POST `/api/equipment`, GET/PATCH `/{id}`, POST `/{id}/archive` | `storeId`, `code` ≤64, `name`, `kind`; `model?`, `serialNumber?`, `qrCode?`, `installedAt?`, `warrantyUntil?` (date) | `kind` = REFRIGERATION/HVAC/ELECTRICAL/SECURITY/OTHER; статусы ACTIVE/UNDER_REPAIR/DECOMMISSIONED/ARCHIVED; запись — ADMIN + NETWORK_MANAGER (своя сеть) |
| Sensor | GET/POST `/api/sensors`, GET/PATCH `/{id}`, archive — **W3-1** | `equipmentId`, `storeId`, `code` ≤64, `kind` (свободная строка); `unit?`, `minValue?`, `maxValue?` | запись — ADMIN + NETWORK_MANAGER (своя сеть) |
| Contractor | GET/POST `/api/contractors`, GET/PATCH `/{id}`, POST `/{id}/archive` | `name`; `inn` (`^[0-9]{10,12}$`); `phone?`, `email?`, `contactPerson?` | архив — 409 при активных договорах; запись — ADMIN |
| Contract | GET/POST `/api/contracts`, GET/PATCH `/{id}`, PUT `/{id}/zones`, POST `/{id}/activate`, POST `/{id}/terminate` | `contractorId`, `networkId`, `number`, `validFrom`, `validUntil` (dates) | ЖЦ DRAFT → ACTIVE (activate требует ≥1 зону) → TERMINATED; EXPIRED по сроку (авто-EXPIRED — backlog P2); PUT zones заменяет набор целиком; запись — ADMIN |
| SlaPolicy | GET/POST `/api/sla-policies`, GET/PATCH `/{id}`, archive — **W3-1** | `code` ≤32, `name`, `priority` (LOW/MEDIUM/HIGH/CRITICAL), `reactionMinutes`, `arrivalMinutes`, `resolutionMinutes` (все ≥1); `workingHours?` (nullable object) | запись — ADMIN; архив — 409 при активных ППР-планах |
| PmPlan | GET/POST `/api/pm-plans`, GET/PATCH `/{id}`, POST `/{id}/archive`, POST `/{id}/generate` | `networkId`, `name`, `kind` (MONTHLY/QUARTERLY/SEMI_ANNUAL/ANNUAL/CUSTOM); `equipmentKind?`, `description?`, `durationHours` (default 2), `slaPolicyId?`, `checklistTemplate` [{id,label}], `nextDueAt?` | generate создаёт наряды origin=PM; запись — DISPATCHER/ADMIN/OPERATIONS_HEAD |

Сид `V200__demo_seed.sql` (фиксированные UUID): 3 сети, 3 зоны, 12 магазинов, 32 оборудования, 16 датчиков, 3 подрядчика, 5 договоров, 4 SLA-политики (по приоритетам), 20 пользователей (все 7 ролей, пароль `Demo1234!`), 5 нарядов. Селекты W2 (`listNetworks`/`listStores`/`listContractors`, `DIRECTORY_PAGE_SIZE=200`) не трогать; страницы справочников — серверная пагинация 20/50.

## 4. Схема шагов

| Шаг | Issue | Результат | Зависимости | Оценка |
|---|---|---|---|---|
| W3-0 | #115 | Этот мастер-план + указатели в TASK-CONTEXT/README | — | 0,25 д |
| W3-1 | #116 | core: archive-эндпоинты зон/датчиков/SLA + openapi + types.ts | W3-0 | 0,5 д |
| W3-2 | #117 | Контракт-слой 9 сущностей (types/API/фикстуры/тесты) + каркас раздела (меню/роуты-заглушки) | W3-1 | 0,75 д |
| W3-3 | #118 | Страницы «Сети», «Зоны обслуживания» | W3-2 | 0,5 д |
| W3-4 | #119 | Страница «Магазины» (каскадная архивация, скоуп сети) | W3-3 | 0,5 д |
| W3-5 | #120 | Страницы «Оборудование», «Датчики» | W3-4 | 0,75 д |
| W3-6 | #121 | Страницы «Подрядчики», «Договоры» (зоны, activate/terminate) | W3-2 | 0,75 д |
| W3-7 | #122 | Страница «SLA-политики» | W3-2 | 0,5 д |
| W3-8 | #123 | Страница «ППР-планы» + «Сгенерировать наряды» | W3-2, W3-7 | 1 д |
| W3-9 | #124 | Регресс-приёмка + рансбук `web-w3-regression.md` + документация | W3-1…W3-8 | 0,5 д |

Итого ~6 д. Оценка «2 д» из 05-next-plan — только экраны; с каркасом, единственным бэк-шагом и регрессом реалистичнее ~6. Порядок **последовательный** (решение владельца, прецедент W2): функционально W3-6/W3-7 достаточно W3-2, W3-8 — W3-2 + W3-7 (селект SLA), но порядок сохраняется ради одного живого стенда, одного ревью-потока и freshness-требований pr-guard; W3-3…W3-8 после каркаса правят только «свои» файлы — пары через worktrees возможны, но только по явному решению владельца на месте.

## 5. Спецификации шагов

Полные спецификации (цель / состав работ / чек-лист верификации / вне границ) — в issues #115–#124, считаются эталоном; краткая выжимка:

- **W3-0 План (этот документ).** Мастер-план по образцу W2; указатели в TASK-CONTEXT/README; фиксация решений владельца 2026-11-15. Верификация: структура соответствует web-w2-plan.md, ссылки на issues живые, PR смержен.
- **W3-1 Archive-эндпоинты (единственный бэк-шаг).** `POST /api/service-zones/{id}/archive`, `/api/sensors/{id}/archive`, `/api/sla-policies/{id}/archive` по образцу Store/Contractor archive: идемпотентно, 404, RBAC (ADMIN), 409: зона — при активных магазинах, SLA — при активных ППР-планах, датчик — без ограничений (сверить с кодом перед реализацией); openapi.yaml (теги directory/contracting) + types.ts + тесты core.
- **W3-2 Контракт-слой + каркас.** types.ts: ServiceZoneView/SensorView/ContractView/SlaPolicyView/PmPlanView + Upsert-схемы 1:1 openapi (`PageEnvelope<T>` из W2-1); API-функции: list/get/create/update/archive × 8 сущностей + contracts (PUT zones, activate, terminate) + pm-plans generate; фикстуры с provenance; юнит-тесты (query/envelope/ошибки 400/403/409); меню «Справочники» (8 пунктов) + «ППР-планы» в `/dispatcher`, роуты со страницами-заглушками. http.ts/problem.ts/token.ts и селекты W2 не трогать.
- **W3-3 Сети и зоны.** Таблица (code/name/status/createdAt; зоны — description), фильтры status+q, серверная пагинация, URL-sync; создание/редактирование — Modal+Form; архивация — Popconfirm; 400/403/409 → showProblem; тесты по фикстурам.
- **W3-4 Магазины.** Форма (сеть*, зона?, код*, имя*, адрес/координаты/таймзона default Europe/Moscow); фильтры сеть/зона/status/q; архивация — Popconfirm с предупреждением о каскаде на оборудование; скоуп NETWORK_MANAGER — одна сеть в селекте, честное пустое состояние при пересечении с фильтром (прецедент #80); тесты.
- **W3-5 Оборудование и датчики.** Оборудование: kind-enum (5), гарантия с меткой истечения, DatePicker; перед реализацией — сверить с core семантику archive оборудования (датчики) и отразить в предупреждении. Датчики: каскад магазин→оборудование, kind строкой (не enum!), пороги min/max с валидацией min<max; archive (W3-1); тесты.
- **W3-6 Подрядчики и договоры.** Подрядчики: ИНН-валидация `^[0-9]{10,12}$`, archive 409 при активных договорах. Договоры: форма (подрядчик*, сеть*, номер*, срок* until>from, зоны multi-select); ЖЦ-гейтинг: activate — из DRAFT (≥1 зона — проверить до отправки + 409-ветка), terminate — Popconfirm; PATCH полей; тесты.
- **W3-7 SLA-политики.** Форма: priority-селект, пороги InputNumber ≥1 (в таблице — чч:мм), workingHours по структуре openapi (если сложнее простых полей — минимальный редактор, решение по месту); archive с 409-веткой (активные ППР-планы); тесты.
- **W3-8 ППР-планы + generate.** Форма: сеть*, имя*, kind*, equipmentKind?, длительность (default 2), slaPolicyId?, редактор чек-листа (Form.List [{id,label}]), nextDueAt; «Сгенерировать наряды» — Popconfirm → POST generate → тост с результатом → переход к списку нарядов с фильтром origin=PM; перед демо сверить логику generate в core (окна/дубли); демо-план по сид-сети Альфа; archive плана; тесты.
- **W3-9 Приёмка + доки.** Стенд с нуля; регресс чек-листов W3-1…W3-8 на одном стенде без правок кода (дефекты — отдельные issues); ролевые проверки (ADMIN всё; NETWORK_MANAGER — магазины/оборудование/датчики своей сети пишутся, остальное — 403-тосты; DISPATCHER/OPERATIONS_HEAD — ППР-планы); сквозной демо-сценарий на чистом томе: сеть → зона → магазин → оборудование → датчик → подрядчик → договор+зоны → activate → SLA → ППР-план → generate → наряды origin=PM в списке; `smoke.sh --quick` + CI main; доки: TASK-CONTEXT (§2/§6/§7), README, web/README (демо-сценарий W3), журнал §8; **процедура прогона — рансбук [`web-w3-regression.md`](web-w3-regression.md)** (создаётся этим же шагом по образцу web-w2-regression.md).

## 6. Definition of Done W3

1. Все issues #115–#124 закрыты мерджами, пайплайн main зелёный.
2. На стенде с чистого тома (`stand.sh up --fresh`) под диспетчером воспроизводится сквозной сценарий §5 (W3-9): полный цикл «сеть → … → ППР-план → generate → наряды origin=PM», архивация (вкл. каскад магазина) работает, ролевые проверки пройдены.
3. Контракт и бэк изменены только шагом W3-1; `smoke.sh --quick` зелёный; CI main зелёный.
4. Документация актуализирована: TASK-CONTEXT, README, web/README (демо-сценарий W3), журнал §8 заполнен; system-design — только при отклонениях (не планируются).

## 7. Риски и заметки

- **Роли и запись.** Контракт: запись справочников — в основном ADMIN; NETWORK_MANAGER — магазины/оборудование/датчики своей сети; ППР-планы — DISPATCHER/ADMIN/OPERATIONS_HEAD. Фронт кнопки не прячет (прецедент W2 §7): неуполномоченная роль получит 403 → тост из problem+json. Если UX окажется шумным — решение владельца в сессии шага.
- **409-семантика архивации:** сеть (активные магазины), подрядчик (активные договоры), SLA (активные ППР-планы), зона (активные магазины — после W3-1). Кнопки заранее не гейтить (данные могли устареть) — окончательная инстанция бэк, 409 → человекочитаемый тост.
- **Каскад магазина → оборудование:** явное предупреждение в Popconfirm; после archive списка не «чинить» локально — перечитывать с сервера.
- **W3-1 — единственное касание openapi/types.ts;** archive зон/датчиков/SLA появляется в UI только после его мерджа (последовательность гарантирует). Далее контракт заморожен: «попутные» правки openapi в PR шагов запрещены (§2 п.3).
- **Скоуп NETWORK_MANAGER ∩ фильтры** — честное пустое состояние, не подмена (прецедент #80); селекты сетей для NM — одна сеть (фикс #86).
- **Датчики: kind — свободная строка**, не enum — селект из фиксированного списка сломает существующие данные. Пороги: валидация min < max на фронте, бэк — инстанция.
- **workingHours** SLA-политики — структура по openapi; при усложнении — минимальный редактор, решение по месту (W3-7), зафиксировать в PR.
- **generate ППР-плана:** перед демо сверить логику в core (окна/дубли/nextDueAt), чтобы результат был ненулевым; демо-план — по сид-сети Альфа (есть магазины и оборудование).
- **Токен в памяти ⇒ F5 = ре-логин:** URL-sync фильтров каждой страницы справочника — механизм возврата (как W2-2); программная навигация вместо goto.
- **Формат дат:** installedAt/warrantyUntil/validFrom/validUntil — date без времени; nextDueAt — datetime (сверить с openapi); AntD DatePicker с явным форматом.
- **Гигиена CI:** rebase перед PR; pr-guard проверяет формат заголовка `type(scope): W3-<N> … (#N)`, closing keyword, target main, свежесть ветки; зависший check-run — полный `gh run rerun`; на docs-PR web-job SKIPPED — норма (прецедент #114).
- **Пагинация:** страницы справочников — серверная 20/50; `DIRECTORY_PAGE_SIZE=200` — только селекты W2, не трогать.

## 8. Журнал выполнения

| Шаг | Issue | Ветка | PR | Статус |
|---|---|---|---|---|
| W3-0 | #115 | `docs/w3-0-plan` | [#125](https://github.com/truebadoor/storeops/pull/125) | выполнен — мастер-план итерации W3 (этот документ) + указатели в TASK-CONTEXT/README; issues #115–#124 заведены |
| W3-1 | #116 | `feat/w3-1-directory-archive` | [#128](https://github.com/truebadoor/storeops/pull/128) | выполнен — archive зон/датчиков/SLA-политик (идемпотентно, 404, RBAC; 409: зона — активные магазины, SLA — активные ППР-плана); `V140` — статус у `sla_policy` (единственный справочник без статуса); `PmPlanUsagePort` (contracting → ops); openapi + types.ts; TDD 485/485 + 18/18 curl на живом ядре |
| W3-2 | #117 | `feat/w3-2-directory-api-shell` | [#131](https://github.com/truebadoor/storeops/pull/131) | выполнен — контракт-слой 9 сущностей (types.ts: ContractView/PmPlanView + 9 Upsert-схем; `list*Page` + get/create/update/archive в directories.ts, новые contracting.ts и pmPlans.ts; `generatePmPlanWorkOrders`); каркас раздела: меню «Справочники» (8 пунктов) + «ППР-планы» в `/dispatcher`, роуты-заглушки `SectionStubPage` под CabinetRouteGate; 15 фикстуров с живого стенда (9 конвертов + 400/403/409) с provenance; TDD 155/155 web-тестов (+39), lint/typecheck/build зелёные, DOM-верификация живого стенда (dispatcher: меню/заглушки/клики; tech-servis-1 → гвард на свой кабинет) |
| W3-3 | #118 | `feat/w3-3-networks-zones` | [#143](https://github.com/truebadoor/storeops/pull/143) | выполнен — страницы «Сети» и «Зоны обслуживания»: AntD Table (серверная пагинация 20/50, URL-sync), фильтры status (+q у сетей), Modal+Form (code ≤32/name; name/description), Popconfirm-архивация, 400 → инлайн-ошибки, 403/409 → тост problem+json; общий каркас `pages/directoryList.ts` (paging/URL/refetch) и `components/problemForm.ts`; **расширение скоупа по решению владельца**: ADMIN добавлен в роли кабинета `/dispatcher` (запись справочников — только ADMIN, без роли кабинет был недоступен); TDD 180/180 web-тестов (+24), lint/typecheck/build зелёные; архивация зон проверена после fix #141 |
| W3-4 | #119 | `feat/w3-4-stores` | [#147](https://github.com/truebadoor/storeops/pull/147) | выполнен — страница «Магазины»: AntD Table (код/название/сеть/зона/адрес/статус; серверная пагинация 20/50, URL-sync), независимые фильтры networkId/zoneId/status/q; Modal+Form (сеть*, код* ≤32, имя*, зона?, адрес, широта/долгота, таймзона Europe/Moscow); архивация — Popconfirm с предупреждением о каскаде на оборудование; **скоуп NETWORK_MANAGER** — `/api/stores` бэком не скоупится (в отличие от `/api/networks`, #86), сеть форсируется на фронте, чужой networkId → честный пустой список (прецедент #80); живые фикстуры 400/403/409; TDD 199/199 web-тестов (+19), lint/typecheck/build зелёные; DOM-верификация живого стенда (admin 12 магазинов/3 сети, manager-alpha 4/1 сеть, фильтр «Бета Март»; каскад ALFA-003: оборудование 3 ACTIVE → 0, все ARCHIVED, повторный вызов идемпотентен 200) |
| W3-5 | #120 | `feat/w3-5-equipment-sensors` | [#150](https://github.com/truebadoor/storeops/pull/150) | выполнен — страницы «Оборудование» и «Датчики»: AntD Table (серверная пагинация 20/50, URL-sync), фильтры (оборудование: storeId/status/q; датчики: storeId/equipmentId каскадом); формы (оборудование: магазин*/код* ≤64/имя*/тип* enum/модель/серийник/QR/даты DatePicker; датчики: магазин*→оборудование* каскадом, код* ≤64, тип* строкой, пороги min<max); архивация оборудования — предупреждение «датчики не архивируются каскадно» (сверено с core: EquipmentService.archive не трогает датчики); архивация датчиков (W3-1); живые фикстуры 400/403/409; TDD 227/227 web-тестов (+28), lint/typecheck/build зелёные; DOM-верификация живого стенда (создание оборудования → каскад магазин→оборудование → датчик → архивация оборудования, датчик остаётся ACTIVE) |
| W3-6 | #121 | `feat/w3-6-contractors-contracts` | [#155](https://github.com/truebadoor/storeops/pull/155) | выполнен — страницы «Подрядчики» и «Договоры»: AntD Table (серверная пагинация 20/50, URL-sync); подрядчики — форма (name*, inn* по паттерну ^[0-9]{10,12}$, phone/email/contactPerson), архивация с 409 при активных договорах → тост; договоры — форма (contractorId*/networkId*/number*/срок с проверкой until>from, зоны multi-select), PATCH полей + отдельный PUT /{id}/zones, подрядчик/сеть неизменяемы вне DRAFT, ЖЦ activate (из DRAFT; без зон — предупреждение + 409-ветка) / terminate (Popconfirm); живые фикстуры 400/403/409; TDD 248/248 web-тестов (+21), lint/typecheck/build зелёные; DOM-верификация живого стенда (подрядчик → договор с зонами → activate → terminate) |
| W3-7 | #122 | `feat/w3-7-sla-policies` | [#156](https://github.com/truebadoor/storeops/pull/156) | выполнен — страница «SLA-политики»: AntD Table (код/название/приоритет-тег/три порога в чч:мм/рабочие часы/статус; серверная пагинация 20/50, URL-sync); форма (code* ≤32, name*, priority* LOW/MEDIUM/HIGH/CRITICAL, reaction/arrival/resolution InputNumber ≥1, workingHours — свободный объект через JSON-редактор с валидацией); архивация с 409 при активных ППР-планах → тост; живые фикстуры 400/403; TDD 260/260 web-тестов (+12), lint/typecheck/build зелёные; DOM-верификация живого стенда (4 сид-политики → создать → изменить → заархивировать) |
| W3-8 | #123 | `feat/w3-8-pm-plans` | [#157](https://github.com/truebadoor/storeops/pull/157) | выполнен — страница «Планы ППР»: AntD Table (название/периодичность-тег/equipmentKind/сеть/длительность/nextDueAt/isActive; серверная пагинация 20/50, URL-sync); форма (сеть*/имя*/периодичность* MONTHLY/QUARTERLY/SEMI_ANNUAL/ANNUAL/CUSTOM, equipmentKind?, описание, длительность default 2, SLA?, чек-лист Form.List [{id,label}], nextDueAt datetime); «Сгенерировать наряды» (для активных) — Popconfirm → POST generate → тост с количеством → переход к списку нарядов `/dispatcher?origin=PM` (идемпотентность — на бэке); архивация плана; живые фикстуры 400 и ответа generate; TDD 269/269 web-тестов (+9), lint/typecheck/build зелёные; DOM-верификация живого стенда (создать план → «Сгенерировать наряды» → наряды origin=PM в списке) |
| W3-9 | #124 | `docs/w3-9-acceptance` | [#158](https://github.com/truebadoor/storeops/pull/158) | выполнен — регресс чек-листов W3-1…W3-8 на живом стенде без правок кода: 14 DOM-проверок (фазы 1–5) + сквозной демо-сценарий на чистом томе (фаза 6); дефектов не найдено; рансбук [`web-w3-regression.md`](web-w3-regression.md), отчёт [`sessions/session-2026-11-17-w3-9/`](../sessions/session-2026-11-17-w3-9/README.md); доки: TASK-CONTEXT (§2 п.27, §6, §7), README, web/README (демо-сценарий W3); гигиена: smoke --quick зелёный, lint/typecheck/**269/269 web**/build зелёные |

### 8.1. Точечные фиксы и инфраструктура в ходе и после итерации (2026-11-15…17 — вне плана W3)

Дефекты и находки верификации W3 закрывались по общему правилу «дефект → отдельный issue → свой PR»; контракт после W3-1 заморожен, «попутных» правок в шагах нет. Журнал шагов выше отражает состояние на момент мерджа шага; строки W3-4/W3-5 про форс сети на фронте перекрыты фиксами read-scope (#148/#151) — теперь скоупинг `GET /api/stores`, `/api/equipment`, `/api/sensors` делает бэк.

| Issue | Что | PR | squash |
|---|---|---|---|
| #133 | `GET /api/networks` — фильтр `q` по code/name | [#136](https://github.com/truebadoor/storeops/pull/136) | `a270d94` |
| #134 | 409 архивации подрядчика — имя и согласованный счётчик | [#135](https://github.com/truebadoor/storeops/pull/135) | `f2a4d9f` |
| #132 | openapi: PmPlanView — createdBy/createdAt в контракте | [#137](https://github.com/truebadoor/storeops/pull/137) | `d22b36b` |
| #138 | stand.sh: `up --fresh` без smoke-ошибки, безопасный `down` без файла состояния | [#140](https://github.com/truebadoor/storeops/pull/140) | `bfb8d4c` |
| #141 | архивация сервисной зоны сохраняет статус | [#142](https://github.com/truebadoor/storeops/pull/142) | `b962209` |
| #144 | правило eol-last — перевод строки в конце файлов web/ | [#145](https://github.com/truebadoor/storeops/pull/145) | `d8007f4` |
| #148 | `GET /api/stores` — read-scope по claim `network_id` (снимает форс сети на фронте W3-4) | [#149](https://github.com/truebadoor/storeops/pull/149) | `4f7c16b` |
| #151 | `GET /api/equipment` и `/api/sensors` — read-scope по claim `network_id` (снимает форс на фронте W3-5) | [#152](https://github.com/truebadoor/storeops/pull/152) | `f243493` |
| #153 | актуализация журнала §8 | [#154](https://github.com/truebadoor/storeops/pull/154) | `4639c22` |
| #159 | детерминированный живой DOM-регресс W3: харнесс + `scripts/dom-regression.sh` (автоматизация рансбука W3-9) | [#160](https://github.com/truebadoor/storeops/pull/160) | `648834a` |
| #161 | e2e-smoke в Chromium на playwright-core (`web/e2e/smoke.mjs`, `scripts/e2e-smoke.sh`; решение и факты — [`../e2e-chromium.md`](../e2e-chromium.md)) | [#162](https://github.com/truebadoor/storeops/pull/162) | `30a9fff` |

Гигиена main после всего: core **494/494**, web **269/269** (+11 skipped live), CI зелёный; открытых issues нет.

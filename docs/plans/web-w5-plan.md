# План W5 — web/: директор магазина (приёмка нарядов + инциденты)

**Дата:** 2026-11-20
**База:** [`05-next-plan.md`](../session-2026-11-09/05-next-plan.md) (Блок 1, итерация W5 «Директор магазина»: «Наряды моего магазина» (SUBMITTED → приёмка), accept/reject с комментарием — reject → причина обязательна), контракт `docs/api/openapi.yaml` (теги `work-orders` + `acceptance` + `incidents` — реализованы в `core/`), [`web-w4-plan.md`](web-w4-plan.md) (W4 завершена), [`web-w3-plan.md`](web-w3-plan.md) (W3 завершена).
**Задачи:** GitHub issues [#204 … #210](https://github.com/truebadoor/storeops/issues?q=is%3Aissue+W5) — W5-0…W5-6, по одной на шаг.
**Статус:** итерация начата (2026-11-20; журнал — §8).
**Формат работы:** каждый шаг — отдельная ветка в **git worktree** (workflow §3.4), полный чек-лист верификации на живом стенде и PR; шаги **строго последовательные** (прецедент W2/W3/W4: владелец смержил предыдущий шаг — следующий ветвится от свежего main). Этот документ — мастер-план; issue — выжимка шага со ссылкой сюда.

---

## Решения владельца 2026-11-20 (расширение скоупа, согласование b2b)

1. **Причина отклонения приёмки обязательна на уровне контракта и бэка**, не только UI. Продуктовое правило 05-next-plan («reject → причина обязательна») переносится в контракт: POST `/api/work-orders/{id}/acceptance` — `REJECTED` требует непустой `comment` (≤1000). Это **первое b2b-изменение контракта** после фиксации; согласование — решение владельца в чате 2026-11-20 (правка = W5-1).
2. **В скоуп W5 добавлены инциденты директором своего магазина** (контракт позволяет: `POST /api/incidents` — STORE_DIRECTOR своего магазина; `GET /api/incidents` — read-scope бэка подставляет `user.storeId`): **список инцидентов своего магазина + регистрация** (переиспользуется модалка инцидента W2-5).
3. **Имя регистратора инцидента — в контракте**: `IncidentView` дополняется `registeredByName` (nullable) — b2b-изменение в W5-1, по прецеденту `decidedByName` приёмок (батч-обогащение `UserLookupPort.findNamesByIds`).

## 1. Цель и границы W5

Кабинет `/director` (роль STORE_DIRECTOR — меню есть с W1-4, до сих пор заглушка) в двух вкладках — **«Наряды моего магазина»** и **«Инциденты магазина»** — + приёмка наряда на общем роуте карточки `/work-orders/:id` (решение W2-0: карточка переиспользуется в W4/W5/W6) + регистрация инцидента своего магазина. ЖЦ приёмки по контракту: наряд SUBMITTED → **ACCEPTED** (создаётся акт DRAFT) или **REOPENED** (reject, SLA-resolution перезапускается, наряд возвращается в исполнение — чек-ин из REOPENED покрыт W4-3).

**Вне границ W5:**

- итерации W6–W8: подрядчик (акты + подтверждение сумм), уведомления, `/admin` (пользователи, аудит); подтверждение актов (CONFIRMED) — вне W5;
- редактирование/отмена инцидентов в UI директора (контракт cancel — DISPATCHER; статусные переходы инцидента — вне W5);
- изменения контракта/бэка, кроме W5-1 (решение владельца §выше); «попутные» исправления — дефект = отдельный issue;
- серверная сортировка списков (`sort` не экспонирован — как W2/W3/W4);
- real-time / WebSocket; offline (ADR-4 — мобайл MVP-полный; в пилоте D1 — стабильный интернет на объекте);
- адаптив AppLayout (#181), CHECKLIST_PHOTO (#179), чек-ин без гео (#180), TLS (#182) — бэклог `web-w4-followups.md`.

## 2. Общие требования к исполнителю (обязательны для каждой задачи W5-N)

Применение **проектного flow** ([`docs/development-workflow.md`](../development-workflow.md)) к задачам W5 — по образцу §2 плана W4, с поправками:

1. **Старт сессии:** прочитать `AGENTS.md`, этот план (целиком §2–§3 + спецификацию своего шага в §5), свой issue. Правила репозитория в силе: нейминг `storeops/core` / БД `storeops`; WorkOrder — единая сущность инцидентов и ППР через `origin`; РФ-контекст — допущение, не аксиома.
2. **Git-флоу:** git worktree (workflow §3.4): `git worktree add -b <ветка> ../storeops-wt-<N> origin/main` + `cp deploy/.env`; ветка `feat/w5-<N>-<slug>` от свежего `main` (docs-шаги — `docs/w5-0-plan`, `docs/w5-6-acceptance`); коммиты — conventional, атомарные; **PR в `main`**: заголовок `type(scope): W5-<N> <суть> (#<issue>)`, в описании — «Closes #<issue>», что сделано, как верифицировано (команды + вывод, DOM-выдержки для UI); при отставании — rebase (job `pr-guard` краснеет иначе); мердж — только **Squash and merge** после ревью владельца и зелёного CI. После мерджа — `git worktree remove` + удаление ветки.
3. **Один шаг = один PR = один issue.** Дефекты бэка/контракта — отдельными issues, в своём PR не чинить.
4. **Верификация на живом стеке** (workflow §6.1): стенд задачи — `bash scripts/stand.sh up --fresh`; чек-лист шага прогоняется **целиком** против живого стенда (сид-пользователи, пароль `Demo1234!`); результаты — в PR. UI-верификация — DOM браузерного агента (программная навигация/клики; `goto` = full load = затирание токена в памяти). По завершении — `stand.sh down`.
5. **Контракт и бэк:** в W5-1 изменяются (исключение по решению владельца 2026-11-20, по образцу W3-1); в остальных шагах — не менять.
6. **Код:** TypeScript strict; ESLint без ошибок; AntD 5 без кастомного CSS; HTTP — только в `src/api`; токен только в памяти; списки — серверная пагинация 20/50; URL-sync фильтров; фикстуры — с живого бэка с provenance (образец — fixtures W2-1/W4-1); селекты/страницы W2–W4 не трогать (кроме гейта панелей в карточке — механика W4-3).
7. **TDD** (workflow §1): тест на требуемую функциональность — сначала red, потом green.
8. **Секреты** в код/коммиты не попадают (`Demo1234!` — только в документации/чек-листах).
9. По завершении шага — обновить строку своего шага в §8 «Журнал выполнения» тем же PR.

## 3. Стек и соглашения

Стек и структура каталогов зафиксированы в W1-1, заморожены. HTTP-инфраструктура W1-2 (`http.ts`, `problem.ts` → `ApiError`, `showProblem`), auth W1-3 (токен в памяти, `useAuth().user` — `CurrentUserView` c `id` **и `storeId`**), карточка W2-3 (`WorkOrderDetailsPage` на `/work-orders/:id`: шапка, Descriptions, SLA-панель, Timeline, визиты, запчасти, **приёмки** (комментарий рендерится), акт, вложения blob), список W2-2 (`WorkOrdersPage`), панели W2-4/W4-3 (выбор панели по ролям — механика W4-3), инцидент W2-5 (`IncidentCreateModal` на списке диспетчера, `createIncident` в `api/workOrders.ts:145`) — без изменений.

**Ключевые факты контракта W5** (ошибки — RFC 7807):

| Операция | Эндпоинт | Переход / правило | Особенности |
|---|---|---|---|
| Приёмка | POST `/api/work-orders/{id}/acceptance` | SUBMITTED → ACCEPTED\|REOPENED, **STORE_DIRECTOR своего магазина** (`user.storeId` === наряд; иначе 403) | body: decision=ACCEPTED → comment опционален; **decision=REJECTED → comment ОБЯЗАТЕЛЕН** (непустой, ≤1000 — после W5-1; blank → 400 problem «При отклонении наряда обязательно укажите причину»). ACCEPTED → создаётся акт DRAFT (`act.created`); REJECTED → REOPENED, SLA-resolution перезапускается. Повтор/невалидный статус → 409 |
| История приёмок | — | — | В агрегате `WorkOrderView.acceptances` (после reopen — несколько); отдельный GET `/api/work-orders/{id}/acceptances` в UI не нужен |
| Список нарядов | GET `/api/work-orders?storeId=` | — | Фильтр `storeId` в контракте есть; **обязателен** в UI: `storeId = useAuth().user.storeId` (урок W4-2 — фильтр не полагаться на бэковский read-scope) |
| Инцидент | POST `/api/incidents` | STORE_DIRECTOR — своего магазина (403 иначе) | body `IncidentCreate`: `storeId*`, `category*` (≤64), `priority*`, `description*`, `equipmentId?` (nullable) → 201 `IncidentView` с `workOrderId` авто-наряда (origin=INCIDENT, статус NEW) |
| Список инцидентов | GET `/api/incidents` | read-scope бэка (`applyReadScope`): `user.storeId` директора **форсируется на бэке**; подрядчику — 403 | Параметры `networkId/storeId/status/priority/q/page/size` → PageResponse; `IncidentView`: source, category, priority, description, status (`REGISTERED/IN_PROGRESS/RESOLVED/CANCELLED`), `workOrderId?` (ссылка на наряд), registeredAt. UI всё равно шлёт явный `storeId=user.storeId` (единообразие с уроком W4-2) |

**Сид V200:** директора — `director-alfa-001` (Елена Кузнецова, магазин ALFA-001 Химки), `director-alfa-002`, `director-alfa-003`, `director-beta-001` (Дмитрий Соколов), `director-beta-003`, `director-gamma-001`, `director-gamma-004`, пароль `Demo1234!`. Сид-наряды в статусе SUBMITTED — **не готовы на свежем томе**: наряд для приёмки готовится прогоном техника до submit (по рансбуку W4) или curl; сид-наряды WO-1/WO-2 не расходовать (правило «мутации сид-нарядов» — §7).

## 4. Схема шагов

| Шаг | Issue | Результат | Зависимости | Оценка |
|---|---|---|---|---|
| W5-0 | #204 | Этот мастер-план + указатели в TASK-CONTEXT/README | — | 0,25 д |
| W5-1 | #205 | core+openapi: REJECTED → comment обязателен (openapi oneOf, `AcceptanceService`, негативные E2E, smoke-шаг) + `IncidentView.registeredByName` | W5-0 | 0,75 д |
| W5-2 | #206 | Контракт-слой acceptance: типы + `acceptWorkOrder` + фикстуры + тесты | W5-1 | 0,5 д |
| W5-3 | #207 | Страница `/store` «Мой магазин»: вкладка «Наряды» («Наряды моего магазина») вместо заглушки | W5-2 | 0,5 д |
| W5-4 | #208 | Инциденты директора: список своего магазина (`listIncidents`) + регистрация (`IncidentCreateModal` c фиксированным магазином) на `/store` | W5-3 | 1 д |
| W5-5 | #209 | Панель директора в карточке: принять / отклонить (причина обязательна) | W5-4 | 0,75 д |
| W5-6 | #210 | Регресс-приёмка + рансбук `web-w5-regression.md` + документация | W5-1…W5-5 | 0,5 д |

Итого ~4,25 д (оценка «1 д» из 05-next-plan — только экраны; с b2b-изменениями, контракт-слоем, инцидентами (список + регистрация) и регрессом реалистичнее ~4,25). Порядок **последовательный** (прецедент W2/W3/W4): W5-1 — контрактный фундамент (без него 400-фикстура W5-2 не снята с живого бэка), W5-2 — контракт-слой, W5-3 — точка входа (список), W5-4 — инциденты (вкладка + регистрация), W5-5 — карточка (панель приёмки), W5-6 — приёмка.

## 5. Спецификации шагов

Полные спецификации (цель / состав работ / чек-лист верификации / вне границ) — в issues #204–#210, считаются эталоном; краткая выжимка:

- **W5-0 План (этот документ).** Мастер-план по образцу W4; указатели в TASK-CONTEXT/README; issues #204–#210 заведены. Верификация: структура соответствует web-w4-plan.md, ссылки живые, PR смержен.
- **W5-1 Контракт+бэк: причина отклонения обязательна + имя регистратора инцидента.** openapi: (а) requestBody acceptance → `oneOf` (ACCEPTED: comment опционален ≤1000; REJECTED: comment `required`, `minLength: 1`, ≤1000), description обновить; (б) `IncidentView` + `registeredByName` (nullable) — b2b-изменения по решениям владельца 2026-11-20; валидатор структурный — oneOf безопасен. Бэк: (а) `AcceptanceService.decide` — REJECTED и comment blank → `IllegalArgumentException` («При отклонении наряда обязательно укажите причину») → 400 problem+json (`GlobalExceptionHandler.java:84`); ставший мёртвым тернарник нормализации blank→null упростить; DTO `@Size(max=1000)` оставить; (б) `IncidentService` — инъекция `UserLookupPort`, батч-обогащение имён по образцу `WorkOrderService.java:569` (`findNamesByIds`): расширить `toView` (4 точки вызова: create :105, cancel :131, get-by-id :139, list :147), `registeredBy == null` (авто-инциденты сенсоров) → `registeredByName = null`. Тесты (TDD red→green): `AcceptanceActE2ETest` — 2 негатива (без comment → 400 + message; blank → 400; хелпер `acceptanceBody` поддерживает null-comment); тест инцидентов (ops) — `registeredByName` в list/get (позитив + null у авто-инцидента). Smoke: негативный шаг «REJECTED без причины → expect 400» перед шагом приёмки ACCEPTED (наряд остаётся SUBMITTED). Верификация: mvnw test зелёные, `python3 scripts/validate-openapi.py`, полный smoke, стенд. Доки: TASK-CONTEXT §2 — фикс решений владельца 2026-11-20.
- **W5-2 Контракт-слой acceptance.** types.ts: `AcceptanceDecision`, union-тип тела (ACCEPTED — comment?, REJECTED — comment обязателен) — 1:1 openapi после W5-1 (`AcceptanceView` есть с W2-1); api: `acceptance.ts` по образцу visits.ts W4-1 — `acceptWorkOrder(id, body)` → 200 WorkOrderView. Фикстуры с живого стенда с provenance: 200 ACCEPTED (наряд + акт DRAFT), 200 REJECTED (REOPENED), 400 REJECTED без причины (problem+json), 403 чужой магазин, 409 не SUBMITTED. Юнит-тесты по фикстурам (envelope/ошибки). http.ts/problem.ts/token.ts не трогать.
- **W5-3 Страница «Наряды моего магазина».** `/store` вместо `CabinetStubPage` (фактический путь кабинета директора из конфига W1-4 — «Мой магазин»; план W5-0 ошибочно называл `/director`, исправлено в W5-3), по образцу W4-2: AntD Table (номер-ссылка в карточку, статус-тег, приоритет, оборудование из справочника, дедлайн SLA с breach-меткой, окно), **обязательный `storeId = user.storeId`** в каждом запросе, фильтры status/overdueOnly + «Сбросить», пагинация 20/50, URL-sync (F5 → ре-логин → returnTo), «Обновить» + refetch-on-focus (#83), ошибка → тост + «Повторить», пустое состояние «Нарядов нет». SUBMITTED подсвечен («Ждёт приёмки») — actionable-статус директора. Каркас страницы сразу закладывает вкладки (Tabs «Наряды» / «Инциденты» с URL-sync `?tab=` — реализуются в W5-3/W5-4 соответственно). TDD red→green (pageAdapter).
- **W5-4 Инциденты директора (список + регистрация).** Вкладка «Инциденты» на `/store`: список инцидентов СВОЕГО магазина — `listIncidents` (новая функция в `api/workOrders.ts`: GET `/api/incidents?storeId=` — бэк форсит скоуп `applyReadScope`, UI всё равно шлёт явный `storeId=user.storeId`), тип `IncidentView` дополняется `registeredByName` (контракт W5-1), фикстуры с живого стенда с provenance + юнит-тест (envelope); AntD Table (статус-тег REGISTERED/IN_PROGRESS/RESOLVED/CANCELLED, приоритет, категория, описание, source, дата регистрации, «Кто зарегистрировал» = `registeredByName ?? registeredBy` — по образцу `decidedByName` карточки, ссылка-номер на наряд если `workOrderId`), фильтр status, пагинация 20/50, «Обновить», пустое состояние «Инцидентов нет». Регистрация: `IncidentCreateModal` — проп `fixedStoreId?: string`: селект магазина скрыт/заблокирован, `storeId = user.storeId` (submit без него невозможен), имя магазина — GET `/api/stores/{id}` (контракт-слой W3; при ошибке — без имени); equipment-селект по магазину — как есть (`listEquipment(storeId)`, equipmentId nullable); кнопка «Зарегистрировать инцидент» на вкладке «Инциденты» (только STORE_DIRECTOR); после создания — тост с номером авто-наряда + refetch вкладки «Инциденты» (инцидент REGISTERED со ссылкой на наряд NEW). Контракт/бэк не трогать (`createIncident` и тесты есть с W2-1/W2-5). TDD red→green.
- **W5-5 Панель приёмки в карточке.** На `/work-orders/:id`: роль STORE_DIRECTOR + `order.storeId === user.storeId` + статус SUBMITTED → `DirectorAcceptancePanel` (выбор панели по ролям — механика W4-3; панели диспетчера/техника не рендерятся): «Принять» (модал, комментарий опционален ≤1000 со счётчиком; успех → ACCEPTED, акт DRAFT в секции «Акт»), «Отклонить» (модал: «Причина отклонения» **обязательна в UI** — TextArea, непусто после trim, ≤1000, счётчик, кнопка disabled до валидности, «Укажите причину отклонения»; 400 от бэка → showProblem — defense in depth). Успех → перечитывание GET (урок W2-4); REJECTED → наряд REOPENED, причина видна в «Приёмках» (рендер W2-3, красный тег). Чужой магазин / другой статус → панель скрыта (403/409 из UI не достижимы). TDD red→green (панель + интеграция в карточке).
- **W5-6 Приёмка + доки.** Стенд с нуля; регресс чек-листов W5-1…W5-5 на одном стенде **без правок кода** (дефекты — отдельные issues); ролевые проверки (director-alfa-001 — только свой магазин: списки нарядов/инцидентов, панель приёмки, инцидент; чужой магазин — пусто/панели скрыты; диспетчер/техник/менеджер — панели директора нет); сквозной демо-сценарий на чистом томе: директор регистрирует инцидент (вкладка «Инциденты» → REGISTERED со ссылкой на наряд) → диспетчер assign → техник полный ЖЦ (W4) → submit → директор ACCEPT (акт DRAFT); второй наряд — REJECT (негатив: без причины кнопка недоступна → позитив: с причиной) → REOPENED → причина в «Приёмках» → повторное исполнение → ACCEPT; негатив контракта W5-1 (400 без причины) на стенде; `smoke.sh --quick` + полный smoke + CI main; доки: TASK-CONTEXT (§2/§6/§7), README, web/README (демо-сценарий W5), журнал §8; **процедура прогона — рансбук [`web-w5-regression.md`](web-w5-regression.md)** (создаётся этим же шагом по образцу web-w4-regression.md).

## 6. Definition of Done W5

1. Все issues #204–#210 закрыты мерджами, пайплайн main зелёный.
2. На стенде с чистого тома (`stand.sh up --fresh`) воспроизводится сквозной сценарий §5 (W5-6): инцидент (вкладка «Инциденты» — REGISTERED, имя регистратора, ссылка на наряд) → assign → полный ЖЦ техника → submit → ACCEPT (акт DRAFT); второй наряд — REJECT с обязательной причиной → REOPENED → повторное исполнение → ACCEPT.
3. Контрактное правило REJECTED → comment: validate-openapi зелёный, негативные тесты core (400) и smoke-шаг зелёные, web — 400-фикстура + UI-валидация.
4. Контракт/бэк изменены ТОЛЬКО в W5-1; `smoke.sh --quick` зелёный; CI main зелёный.
5. Документация актуализирована: TASK-CONTEXT, README, web/README (демо-сценарий W5), журнал §8 заполнен; system-design — только при отклонениях (не планируются).

## 7. Риски и заметки

- **Обязательность причины — тройной enforcement:** контракт (oneOf, minLength 1) + бэк (400 problem) + UI (disabled до валидности). UI-валидация — мгновенный фидбек без round-trip, 400-обработка — defense in depth (гонка/устаревание формы). Blank на бэке → 400 (нормализация blank→null в W5-1 удалена — проверять негативом blank, не только отсутствием поля).
- **oneOf в openapi 3.1:** валидатор `validate-openapi.py` структурный (парс YAML + счётчики) — безопасен; swagger/redoc рендерят oneOf корректно (опционально проверить локально, вне CI).
- **Приёмка только SUBMITTED:** действие на другом статусе → 409; панель гейтится статусом и скрывается после приёмки (данные перечитываются GET'ом).
- **Скоуп директора:** `storeId = user.storeId` — обязательный фильтр списка (не полагаться на бэковский read-scope — урок W4-2 про `technicianId`); панель приёмки гейтится сравнением `order.storeId === user.storeId`.
- **Сид-наряды на стенде:** на свежем томе нет SUBMITTED-наряда магазина директора — рансбук готовит наряд прогоном техника (по рансбуку W4-5) или curl ДО приёмки; WO-1/WO-2 не расходовать (правило «мутации сид-нарядов», урок W4 §7).
- **Инциденты директора:** read-scope списка форсится бэком (`applyReadScope`, IncidentService.java:177 — `user.storeId` подставляется принудительно; подрядчику 403) — UI шлёт явный `storeId` для единообразия; валидации category/priority/description — как W2-5; авто-наряд создаётся в NEW того же магазина и виден директору в списке после refetch; `registeredByName` (W5-1) — у авто-инцидентов сенсоров `registeredBy = null` → имя null → в UI «—»; 403 чужой магазин из UI не достижим (storeId фиксирован).
- **Акт DRAFT после ACCEPT:** секция «Акт» W2-3 рендерит созданный акт; подтверждение акта — вне W5 (§1).
- **Токен в памяти ⇒ F5 = ре-логин:** URL-sync фильтров списка — механизм возврата; программная навигация вместо goto.
- **`directoryList.ts` / страницы W2–W4 не трогать:** список директора — свой лёгкий хук по образцу W4-2; единственная точка правки общих файлов — `WorkOrderDetailsPage` (выбор панели) и `IncidentCreateModal` (проп fixedStoreId) — держать диффы минимальными.
- **Гигиена CI:** rebase перед PR; pr-guard — формат заголовка `type(scope): W5-<N> … (#N)`, closing keyword, target main, свежесть; на docs-PR web-job SKIPPED — норма (прецедент #114, #173).

## 8. Журнал выполнения

| Шаг | Issue | Ветка | PR | Статус |
|---|---|---|---|---|
| W5-0 | #204 | `docs/w5-0-plan` | [#211](https://github.com/truebadoor/storeops/pull/211) | выполнен — смержен (squash `a3fc8e9`) — мастер-план итерации W5 (этот документ) + указатели в TASK-CONTEXT/README; issues #204–#210 заведены; скоуп расширен четырьмя решениями владельца 2026-11-20 (причина отклонения в контракте+бэке; инциденты директора — список + регистрация; имя регистратора в контракте) |
| W5-1 | #205 | `feat/w5-1-reject-reason` | [#212](https://github.com/truebadoor/storeops/pull/212) | выполнен — смержен (squash `939689c`) — два b2b-изменения: (1) причина отклонения обязательна — openapi oneOf (REJECTED → comment required minLength 1 ≤1000) + `AcceptanceService` 400 «При отклонении наряда обязательно укажите причину» + 2 негативных E2E (`AcceptanceActE2ETest`, red→green) + негативный smoke-шаг 15 (smoke 20 → 21, e2e-flow.md синхронизирован); (2) `IncidentView.registeredByName` — openapi + `IncidentService`/`UserLookupPort.findNamesByIds` (батч, образец WorkOrderService:569; toView ×4: create/cancel/get/list) + 2 теста (`OpsPersistenceIntegrationTest`: «Диспетчер» в list/get; TELEMETRY `registered_by = NULL` → null); core **498/498**, validate-openapi OK, полный smoke **21 шаг SMOKE OK** (stand-05939), живая проверка `registeredByName: Ирина Смирнова` под director-alfa-001; стенд снят |
| W5-2 | #206 | `feat/w5-2-acceptance-contract` | [#213](https://github.com/truebadoor/storeops/pull/213) | выполнен — смержен (squash `f8093b9`) — контракт-слой приёмки: `types.ts` `AcceptanceRequest` (union 1:1 openapi oneOf — REJECTED требует comment, `@ts-expect-error`-тест) + `api/acceptance.ts` `acceptWorkOrder` + экспорт index.ts + **5 фикстур с живого стенда** (stand-07831→23789 `--fresh`: 200 ACCEPTED на WO-1 после полного ЖЦ, 200 REJECTED→REOPENED на сид WO-3, 400 без причины, 403 чужой магазин (BETA-001), 409 REOPENED) с provenance в fixtures/README (5 строк + «Наблюдения W5»: 200 = подмножество WorkOrderStateView без агрегатов; грабля съёма — кириллица через argv curl.exe → битый JSON → 400, тела через `--data-binary @file`, первый прогон испортил WO-3 — стенд пересоздан) + `acceptance.test.ts` 7 тестов (TDD red→green); lint/typecheck OK (поймали дубликат экспорта), vitest **355** passed, build OK; стенд снят |
| W5-3 | #207 | `feat/w5-3-director-orders` | [#214](https://github.com/truebadoor/storeops/pull/214) | выполнен — кабинет директора: фактический путь `/store` «Мой магазин» (план W5-0 ошибочно называл `/director` — исправлено в плане и issues #207/#208) — `StoreWorkOrdersPage` по образцу W4-2: вкладки «Наряды»/«Инциденты» с URL-sync `?tab=` (каркас W5-4), обязательный `storeId=user.storeId`, SUBMITTED «Ждёт приёмки» (gold-Tag), фильтры status/overdueOnly, пагинация 20/50, URL-sync, «Обновить»+refetch-on-focus #83, breach-метка SLA, «Нарядов нет»; App.tsx /store → новая страница; 16 тестов (pageAdapter, TDD), web **371 passed**, lint/typecheck/build OK; live DOM (stand `--fresh`): director-alfa-001 — только WO-1 («Всего нарядов: 1»), НЕ видит WO-2/WO-3/WO-4, director-alfa-002 — WO-3 SUBMITTED с меткой, 0 ошибок консоли; стенд снят |
| W5-4 | #208 | `feat/w5-4-director-incidents` | — | ожидает |
| W5-5 | #209 | `feat/w5-5-director-acceptance` | — | ожидает |
| W5-6 | #210 | `docs/w5-6-acceptance` | — | ожидает |

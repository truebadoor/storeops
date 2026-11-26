# План W4 — web/: кабинет техника (адаптив, mobile-first)

**Дата:** 2026-11-17
**База:** [`05-next-plan.md`](../sessions/session-2026-11-09/05-next-plan.md) (Блок 1, итерация W4 «Техник (адаптив, mobile-first)»), `docs/system-design.md` v0.5 (ADR-8, D1 — подрядчик в пилоте адаптивный веб: фото file input, гео Web Geolocation API), контракт `docs/api/openapi.yaml` (тег `visits` — реализован в `core/` полностью, изменений контракта/бэка в итерации нет), [`web-w3-plan.md`](web-w3-plan.md) (W3 завершена).
**Задачи:** GitHub issues [#167 … #172](https://github.com/truebadoor/storeops/issues?q=is%3Aissue+W4) — W4-0…W4-5, по одной на шаг.
**Статус:** итерация выполнена (2026-11-17; журнал — §8).
**Формат работы:** каждый шаг — отдельная ветка в **git worktree** (workflow §3.4), полный чек-лист верификации на живом стенде и PR; шаги **строго последовательные** (прецедент W2/W3: владелец смержил предыдущий шаг — следующий ветвится от свежего main). Этот документ — мастер-план; issue — выжимка шага со ссылкой сюда.

---

## 1. Цель и границы W4

Кабинет `/technician` («Мои наряды», роли TECHNICIAN — меню уже есть с W1-4, до сих пор заглушка) + выполнение работ на общем роуте карточки `/work-orders/:id` (решение W2-0: карточка переиспользуется в W4/W5/W6). Полный исполнительский ЖЦ техника по journey из `docs/diagrams.md`: **acknowledge → en-route → check-in (гео) → фото ДО/ПОСЛЕ + чек-лист + запчасти → submit**. Mobile-first (используется в подвалах/холодных цехах — крупные тач-таргеты), но без отдельного mobile-UI: адаптив = AntD + `size="large"` на исполнительских контролах, минимум колонок списка.

**Вне границ W4:**

- итерации W5–W8: директор магазина (приёмка), подрядчик, уведомления, `/admin` (пользователи, аудит);
- изменения контракта и бэка (контракт visits реализован в core полностью; «попутные» исправления openapi — дефект = отдельный issue);
- REOPENED-ветка приёмки магазина (reject→reopen) в UI техника не проектируется отдельно — check-in из REOPENED покрыт (см. §3), сам reject — W5;
- offline-режим (ADR-4 — мобайл MVP-полный; в пилоте D1 — стабильный интернет на объекте);
- CHECKLIST_PHOTO в UI загрузки (вид фото в контракте есть, UI-потребность не заявлена в 05-next-plan — «фото до/после»);
- ручной ввод координат чек-ина (fallback при отказе геолокации — не заявлен; если понадобится — решение владельца отдельным issue);
- серверная сортировка списков (`sort` не экспонирован — как W2/W3);
- real-time / WebSocket; DOM-регресс/e2e-smoke W4-харнессов (харнесс W3 переиспользуется на W4-5 по необходимости, новых раннеров не заводим).

## 2. Общие требования к исполнителю (обязательны для каждой задачи W4-N)

Применение **проектного flow** ([`docs/development-workflow.md`](../development-workflow.md)) к задачам W4 — по образцу §2 плана W3, с поправками:

1. **Старт сессии:** прочитать `AGENTS.md`, этот план (целиком §2–§3 + спецификацию своего шага в §5), свой issue. Правила репозитория в силе: нейминг `storeops/core` / БД `storeops`; WorkOrder — единая сущность инцидентов и ППР через `origin`; РФ-контекст — допущение, не аксиома.
2. **Git-флоу:** git worktree (workflow §3.4): `git worktree add -b <ветка> ../storeops-wt-<N> origin/main` + `cp deploy/.env`; ветка `feat/w4-<N>-<slug>` от свежего `main` (docs-шаги — `docs/w4-0-plan`, `docs/w4-5-acceptance`); коммиты — conventional, атомарные; **PR в `main`**: заголовок `type(scope): W4-<N> <суть> (#<issue>)`, в описании — «Closes #<issue>», что сделано, как верифицировано (команды + вывод, DOM-выдержки для UI); при отставании — rebase (job `pr-guard` краснеет иначе); мердж — только **Squash and merge** после ревью владельца и зелёного CI. После мерджа — `git worktree remove` + удаление ветки.
3. **Один шаг = один PR = один issue.** Дефекты бэка/контракта — отдельными issues, в своём PR не чинить.
4. **Верификация на живом стеке** (workflow §6.1): стенд задачи — `bash scripts/stand.sh up --fresh` (свободные порты, свой compose-проект, чистый том, `smoke.sh --quick` сам); чек-лист шага прогоняется **целиком** против живого стенда (сид-пользователи, пароль `Demo1234!`); результаты — в PR. UI-верификация — DOM браузерного агента (программная навигация/клики; `goto` = full load = затирание токена в памяти). По завершении — `stand.sh down`.
5. **Контракт и бэк не менять** — в итерации W4 исключений нет (в отличие от W3-1).
6. **Код:** TypeScript strict; ESLint без ошибок; AntD 5 без кастомного CSS; HTTP — только в `src/api`; токен только в памяти; списки — серверная пагинация 20/50; URL-sync фильтров; фикстуры — с живого бэка с provenance (образец — fixtures W2-1/W3-2); селекты/страницы W2–W3 не трогать.
7. **TDD** (workflow §1): тест на требуемую функциональность — сначала red, потом green.
8. **Секреты** в код/коммиты не попадают (`Demo1234!` — только в документации/чек-листах).
9. По завершении шага — обновить строку своего шага в §8 «Журнал выполнения» тем же PR.

## 3. Стек и соглашения

Стек и структура каталогов зафиксированы в W1-1, заморожены. HTTP-инфраструктура W1-2 (`http.ts`, `problem.ts` → `ApiError`, `showProblem`), auth W1-3 (токен в памяти, `useAuth().user` — `CurrentUserView` c `id`), карточка W2-3 (`WorkOrderDetailsPage` на `/work-orders/:id`: шапка, Descriptions, SLA-панель, Timeline, визиты, запчасти, приёмки, акт, вложения blob), список W2-2 (`WorkOrdersPage`), панель диспетчера W2-4 (`WorkOrderActionsPanel`, гейтинг по таблице переходов) — без изменений.

**Ключевые факты контракта W4** (тег `visits` openapi + действия наряда; ошибки — RFC 7807):

| Операция | Эндпоинт | Переход / правило | Особенности |
|---|---|---|---|
| Принять | POST `/api/work-orders/{id}/acknowledge` | ASSIGNED → ACKNOWLEDGED, только назначенный TECHNICIAN | — |
| Выехал | POST `/api/work-orders/{id}/en-route` | ACKNOWLEDGED → EN_ROUTE | — |
| Чек-ин | POST `/api/work-orders/{id}/check-in` | EN_ROUTE\|REOPENED → IN_PROGRESS (повторный в IN_PROGRESS — идемпотентный no-op) | body `{latitude, longitude, clientOperationId?, accuracyM?}` → **201 `VisitView`**; `geofenceOk` от координат магазина (радиус `storeops.geo.default-checkin-radius-m`; вне радиуса — визит создаётся с `false`); 409 — невалидный статус |
| Фото | POST `/api/visits/{visitId}/photos` | TECHNICIAN — свой визит | **multipart/form-data**: `file`, `kind` = PHOTO_BEFORE\|PHOTO_AFTER\|CHECKLIST_PHOTO, `clientOperationId`; → 201 `AttachmentView`; 413 — размер (лимит nginx 25m) |
| Чек-лист | PUT `/api/visits/{visitId}/checklist` | свой визит, visit.status = IN_PROGRESS («Визит уже завершён — чек-лист изменить нельзя») | `{items: [{id, answer: OK\|FAIL\|NA, comment?}]}` → 200 `VisitView` |
| Запчасть + | POST `/api/visits/{visitId}/parts` | свой визит | `PartConsumptionUpsert`: `name*`, `partCode?`, `quantity*>0`, `unit` (default `шт`), `unitPrice?`, `comment ≤500` → 201 |
| Запчасть − | DELETE `/api/parts/{id}` | автор записи или DISPATCHER, **только до submit** | 204; 409 — после submit |
| Сдать | POST `/api/work-orders/{id}/submit` | IN_PROGRESS → SUBMITTED, RESOLUTION-таймер MET | gate (409 с человекочитаемым перечнем недостающего): ≥1 PHOTO_BEFORE, ≥1 PHOTO_AFTER, чек-лист по правилу шаблона |

**Правило чек-листа** (core `Visit.checklistProblems`): шаблон непустой (наряды ППР — `checklistTemplate` из ППР-плана) — ответы обязаны покрывать **все** пункты шаблона, вне-шаблонные id запрещены; шаблон пустой (инциденты) — минимум одна запись, id произвольные. Ответы существующего визита — `VisitView.checklistResult` (частичное сохранение разрешено, PUT перезаписывает целиком).

**Скоуп техника:** `GET /api/work-orders?technicianId=<user.id>` — подрядчик-пользователь скоупится бэком по `contractorId` (applyReadScope); «Мои» = обязательный фильтр `technicianId` = `useAuth().user.id` (иначе видны наряды всего подрядчика). Данные техника (`technicianName`, визиты, части, вложения) в агрегате карточки уже есть с W2-3.

**Сид V200:** техники — `tech-servis-1` (Алексей Морозов, СервисПро), `tech-servis-2` (Игорь Лебедев), `tech-teplo-1`, `tech-climat-1`, пароль `Demo1234!`. Сид-наряды в исполнительских статусах: WO-2 ASSIGNED (tech-servis-2 — как в регрессе W2-6; переиспользовать нельзя — см. §7), свежие наряды для техника готовятся назначением через диспетчера (сид WO-1 NEW → assign в рансбуке).

## 4. Схема шагов

| Шаг | Issue | Результат | Зависимости | Оценка |
|---|---|---|---|---|
| W4-0 | #167 | Этот мастер-план + указатели в TASK-CONTEXT/README | — | 0,25 д |
| W4-1 | #168 | Контракт-слой visits: types + `api/visits.ts` + acknowledge/enRoute/submit в `api/workOrders.ts` + фикстуры + тесты | W4-0 | 0,5 д |
| W4-2 | #169 | Страница «Мои наряды» `/technician` вместо заглушки | W4-1 | 0,5 д |
| W4-3 | #170 | Панель техника в карточке: acknowledge / en-route / check-in (Geolocation API) / submit | W4-2 | 0,75 д |
| W4-4 | #171 | Выполнение работ в карточке: фото ДО/ПОСЛЕ, чек-лист (шаблон + свободный), запчасти ± | W4-3 | 1 д |
| W4-5 | #172 | Регресс-приёмка + рансбук `web-w4-regression.md` + документация | W4-1…W4-4 | 0,5 д |

Итого ~3,5 д. Оценка «2 д» из 05-next-plan — только экраны; с контракт-слоем и регрессом реалистичнее ~3,5. Порядок **последовательный** (прецедент W2/W3): W4-1 — фундамент всех экранов, W4-2 — точка входа (список), W4-3/W4-4 — карточка (действия ЖЦ, потом исполнение визита), W4-5 — приёмка.

> Примечание (решение владельца 2026-11-17): параллельные волны — волна 1 = W4-1∥W4-2 (файлы не пересекаются), волна 2 = W4-3∥W4-4 (после мерджа W4-1; известная точка конфликта — подключение панелей в WorkOrderDetailsPage), W4-5 последним.

## 5. Спецификации шагов

Полные спецификации (цель / состав работ / чек-лист верификации / вне границ) — в issues #167–#172, считаются эталоном; краткая выжимка:

- **W4-0 План (этот документ).** Мастер-план по образцу W3; указатели в TASK-CONTEXT/README; issues #167–#172 заведены. Верификация: структура соответствует web-w3-plan.md, ссылки живые, PR смержен.
- **W4-1 Контракт-слой visits.** types.ts: `CheckInRequest`, `PhotoKind`, `ChecklistItemUpdate`/`ChecklistUpdateRequest`, `PartConsumptionUpsert` (1:1 openapi; `VisitView`/`AttachmentView`/`PartConsumptionView` уже есть с W2-1); API: `visits.ts` — `checkIn` (→ 201 VisitView), `uploadPhoto` (FormData multipart), `saveChecklist`, `addPart`, `deletePart` (204); `workOrders.ts` — `acknowledgeWorkOrder`, `startEnRoute`, `submitWorkOrder` (→ 200 WorkOrderView). Фикстуры с живого бэка с provenance (201 visit, 200 checklist, 201 part, 201 attachment, 200 submit, 409 повторный чек-ин, 409 submit-gate, 403 чужой наряд). Юнит-тесты по фикстурам (envelope/ошибки). http.ts/problem.ts/token.ts не трогать.
- **W4-2 Страница «Мои наряды».** `/technician` вместо `CabinetStubPage`: список **своих** нарядов (обязательный `technicianId=user.id`), AntD Table mobile-friendly (номер-ссылка в карточку, статус-тег, приоритет, магазин, оборудование, дедлайн SLA, окно), фильтры: status + overdueOnly (достаточно; остальное — не заявлено), серверная пагинация 20/50, URL-sync, «Обновить» + refetch-on-focus (механика #83), ошибка → тост + «Повторить». Пустое состояние — «Нет назначенных нарядов». Гардероб статусов — словарь из `workOrderUiData.ts`.
- **W4-3 Панель техника в карточке.** На `/work-orders/:id`: при `useAuth().user` с ролью TECHNICIAN панель диспетчера **не рендерится**, вместо неё — `TechnicianActionsPanel` (только для своего наряда: `order.technicianId === user.id`): гейтинг по статусам — ASSIGNED → «Принять» (acknowledge), ACKNOWLEDGED → «Выехал» (en-route), EN_ROUTE|REOPENED → «Чек-ин» (крупная кнопка; `navigator.geolocation.getCurrentPosition` → POST → 201 VisitView → refetch карточки; ошибки геолокации — человекочитаемо: отказ/недоступность/таймаут), IN_PROGRESS → «Сдать работу» (submit, комментарий опционален; 409 — перечень недостающего человекочитаемо, панель не закрывать). Успех/ошибка действия: 400/403/409 → `showProblem`; после успеха карточка перечитывается GET'ом (урок W2-4: ответ действия не содержит агрегатов). Гео-факт — `geofenceOk` визита уже рендерится секцией «Визиты» (W2-3).
- **W4-4 Выполнение работ в карточке.** Секция «Выполнение работ» (только техник, свой наряд, активный визит IN_PROGRESS) над read-only секцией «Визиты»: **фото** — загрузка file input `capture="environment"`/`accept="image/*"` (AntD Upload с `beforeUpload` → наш POST multipart; clientOperationId = UUID на попытку; 413 → showProblem; превью уже загруженных ДО/ПОСЛЕ активного визита с подписями; удаление вложений контрактом не предусмотрено); **чек-лист** — режим шаблона: пункты `checklistTemplate`, Segmented OK/FAIL/NA + комментарий, «Сохранить чек-лист» (PUT; предзаполнение из `checklistResult`); режим без шаблона (инцидент): свободные пункты (label текст, id генерируем), минимум один для submit; **запчасти** — таблица частей визита + форма добавления (`name*`, `partCode?`, `quantity*>0`, `unit` default шт, `unitPrice?`, `comment ≤500`) + удаление своей записи (Popconfirm, до submit). После submit секция скрывается (визит COMPLETED), снимок остаётся в read-only секциях.
- **W4-5 Приёмка + доки.** Стенд с нуля; регресс чек-листов W4-1…W4-4 на одном стенде **без правок кода** (дефекты — отдельные issues); ролевые проверки (tech-servis-1 — только свои наряды и своё исполнение; чужой наряд — панель скрыта; диспетчер/админ — карточка без панели техника, действия W2-4 работают); сквозной демо-сценарий на чистом томе: диспетчер assign WO-1 → tech-servis-1: acknowledge → en-route → check-in (гео) → фото ДО/ПОСЛЕ → чек-лист → запчасть → submit → (приёмка директора — W5, вне W4); `smoke.sh --quick` + CI main; доки: TASK-CONTEXT (§2/§6/§7), README, web/README (демо-сценарий W4), журнал §8; **процедура прогона — рансбук [`web-w4-regression.md`](web-w4-regression.md)** (создаётся этим же шагом по образцу web-w3-regression.md).

## 6. Definition of Done W4

1. Все issues #167–#172 закрыты мерджами, пайплайн main зелёный.
2. На стенде с чистого тома (`stand.sh up --fresh`) воспроизводится сквозной сценарий §5 (W4-5): полный исполнительский ЖЦ «assign → acknowledge → en-route → check-in → фото/чек-лист/запчасти → submit» через UI техника.
3. Контракт и бэк не изменены; `smoke.sh --quick` зелёный; CI main зелёный.
4. Документация актуализирована: TASK-CONTEXT, README, web/README (демо-сценарий W4), журнал §8 заполнен; system-design — только при отклонениях (не планируются).

## 7. Риски и заметки

- **Geolocation API — secure context:** работает на `http://localhost` (стенд) и HTTPS; на телефоне по LAN-IP `http://` браузер API не даст (ограничение D1/пилота; HTTPS на пилотной ВМ — вне W4). Ошибки геолокации (denied/unavailable/timeout) — человекочитаемый тост, чек-ин не отправлять. Ручной ввод координат — вне границ (§1).
- **Идемпотентность чек-ина:** повторный чек-ин в IN_PROGRESS — no-op на бэке; фронт кнопку не гейтит повторно (данные могли устареть), 409/200 — обрабатываются showProblem/успехом. `clientOperationId` — UUID на попытку.
- **409 submit-gate — человекочитаемый список недостающего** (`detail` problem+json: «Наряд нельзя сдать: …; …») — показать тостом целиком, не парсить по полям.
- **Панель диспетчера vs техника:** сейчас `WorkOrderActionsPanel` гейтит только статусом — техник на ASSIGNED видел бы «Назначить» (403 на действии). W4-3 делает выбор панели по ролям пользователя (сценарий «техник смотрит чужой наряд подрядчика» — обе панели скрыты). Диспетчерские переходы для техника не теряются: у техники их и не было.
- **Чек-лист инцидента без шаблона:** бэк требует ≥1 запись даже без шаблона — свободный режим обязателен, «пустой чек-лист» для инцидента submit не пройдёт (урок для W4-4, проверено по `Visit.checklistProblems`).
- **Фото:** multipart через axios — не AntD `action` (нужен Bearer из памяти и клиентский `clientOperationId`); размер — лимит nginx 25m, бэк 413; повторная загрузка того же файла — новый clientOperationId. Превью — механизм blob из W2-3.
- **Токен в памяти ⇒ F5 = ре-логин:** URL-sync фильтров списка — механизм возврата; программная навигация вместо goto.
- **Мутации сид-нарядов на стенде:** проверка панелей на WO-2 (ASSIGNED) необратимо двигает его статус — рансбук готовит наряды для техника assign'ом WO-1 (как в W2-6), WO-2 не расходует.
- **`directoryList.ts` / страницы W3 не трогать:** список техника — свой лёгкий хук (фильтры проще), переиспользование общих словарей — ок.
- **Гигиена CI:** rebase перед PR; pr-guard — формат заголовка `type(scope): W4-<N> … (#N)`, closing keyword, target main, свежесть; на docs-PR web-job SKIPPED — норма (прецедент #114).

## 8. Журнал выполнения

| Шаг | Issue | Ветка | PR | Статус |
|---|---|---|---|---|
| W4-0 | #167 | `docs/w4-0-plan` | [#173](https://github.com/truebadoor/storeops/pull/173) | выполнен — смержен (squash `4b345c9`) — мастер-план итерации W4 (этот документ) + указатели в TASK-CONTEXT/README; issues #167–#172 заведены |
| W4-1 | #168 | `feat/w4-1-visit-contract` | [#175](https://github.com/truebadoor/storeops/pull/175) | выполнен — смержен (squash `6ec6ce2`) — контракт-слой visits: `types.ts` (+CheckInRequest/PhotoKind/ChecklistItemUpdate/ChecklistUpdateRequest/PartConsumptionUpsert 1:1 openapi), `api/visits.ts` (checkIn/uploadPhoto multipart/saveChecklist/addPart/deletePart), действия техника в `workOrders.ts` (acknowledge/enRoute/submit, урок W2-4 в докстрингах), 10 фикстур с живого стенда с provenance, 18 юнит-тестов (red→green) |
| W4-2 | #169 | `feat/w4-2-my-orders` | [#174](https://github.com/truebadoor/storeops/pull/174) | выполнен — смержен (squash `dd882ec`) — страница «Мои наряды» `/technician` вместо заглушки: обязательный `technicianId=user.id` в каждом запросе, AntD Table (номер-ссылка, статус, приоритет, магазин, оборудование из справочника, плановое окно, SLA-дедлайн с breach-меткой), фильтры status/overdueOnly + «Сбросить», пагинация 20/50, URL-sync (F5 → ре-логин → returnTo возвращает состояние), «Обновить» + refetch-on-focus #83, пустое состояние «Нет назначенных нарядов»; TDD red→green (11 тестов, pageAdapter); live-верификация: скоуп с/без `technicianId` на стенде + DOM-прогоны |
| W4-3 | #170 | `feat/w4-3-technician-actions` | [#176](https://github.com/truebadoor/storeops/pull/176) | выполнен — смержен (squash `d97bf0b`) — панель техника в карточке: `TechnicianActionsPanel` (гейтинг ASSIGNED→принять / ACKNOWLEDGED→выехал / EN_ROUTE\|REOPENED→чек-ин (гео: `getCurrentPosition`, `clientOperationId`-UUID на попытку, без координат запрос не отправляется, ошибки человекочитаемо) / IN_PROGRESS→сдать (модал, 409-гейт detail целиком, модал открыт); size=large block), выбор панели по ролям в `WorkOrderDetailsPage` (TECHNICIAN → панель техника только на своём наряде, чужой — обе скрыты; прочие — диспетчерская W2-4), успех → перечитывание GET'ом, 400/403/409 → showProblem; TDD red→green (тесты панели + роли в карточке); live: assign WO-1 → принять → выехал → гео-ошибка DOM (запрос не ушёл) → curl-чек-ин 201 `geofenceOk=true` → DOM IN_PROGRESS + визит «Гео OK» → submit 409 с полным перечнем, модал открыт; диспетчер — панель W2-4 как раньше |
| W4-4 | #171 | `feat/w4-4-visit-execution` | [#177](https://github.com/truebadoor/storeops/pull/177) | выполнен — смержен (squash `bdf964f`) — секция «Выполнение работ» в карточке (`VisitExecutionPanel`): фото ДО/ПОСЛЕ (AntD Upload `beforeUpload` → multipart `uploadPhoto`, `clientOperationId` = UUID на попытку, `capture="environment"`; превью не дублируется — blob-механика «Вложений» W2-3), чек-лист шаблонный/свободный (правило бэка `Visit.checklistProblems`: все пункты шаблона или ≥1 свой; сохранение заблокировано без ответов; PUT 1:1), запчасти ± (Modal, Popconfirm своей записи, 409 → тост); гейтинг TECHNICIAN + свой наряд + активный визит IN_PROGRESS; TDD red→green (22 теста панели + интеграционный в карточке); live-верификация: полный сценарий assign→…→check-in→фото ДО (file input в DOM)→чек-лист→запчасть±→submit curl (409-гейт → SUBMITTED) → секция скрыта, снимок в read-only |
| W4-5 | #172 | `docs/w4-5-acceptance` | [#178](https://github.com/truebadoor/storeops/pull/178) | выполнен — смержен (squash `a8c66b3`) — регресс чек-листов W4-1…W4-4 на живом стенде без правок кода (стенды stand-38115/stand-39130, headless Chromium `playwright-core`): Ф1 «Список» (пустое состояние tech-servis-2, таблица/фильтры/URL-sync/клик-номер), Ф2 «ЖЦ карточки» (assign → принять → выехал → гео-ошибка-тост (позитив DOM) → curl-чек-ин 201 `geofenceOk=true` → IN_PROGRESS + «Гео OK» → 409-гейт с открытым модалом), Ф3 «Выполнение работ» (фото ДО/ПОСЛЕ file input → «Вложения», чек-лист свободный 2 пункта, запчасть ± Popconfirm, submit 200 → секция скрыта, снимок в read-only), Ф4 **новое покрытие — совместная работа панелей W4-3+W4-4**: полный цикл одним прогоном кнопками (чек-ин кнопкой с `grantPermissions`+`setGeolocation` — без curl-подстраховки), обе панели в IN_PROGRESS одновременно, панели гейтятся до/после визита, после submit скрываются; Ф5 «Роли» (tech-servis-1 — только свои; tech-servis-2 — пустой список, чужая карточка обе панели скрыты + returnTo; dispatcher/admin — диспетчерская панель, у SUBMITTED панели нет; manager-alpha — read-only без панелей техника); демо-сценарий W4 на чистом томе одной UI-цепочкой (assign WO-1 → … → 409 на преждевременную сдачу → заполнение → успех); **дефектов не найдено** (уточнён сид-факт: WO-2 — Морозов, §4 рансбука); рансбук [`web-w4-regression.md`](web-w4-regression.md), отчёт [`sessions/session-2026-11-17-w4-5/`](../sessions/session-2026-11-17-w4-5/README.md); доки: TASK-CONTEXT (§2 п.30, §6, §7), README, web/README (демо-сценарий W4); гигиена: smoke --quick зелёный, lint/typecheck/**348 web-тестов**/build зелёные |

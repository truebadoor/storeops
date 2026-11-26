# План W8 — web/: админ + аудит (пользователи, журнал аудита)

**Дата:** 2026-11-22
**База:** [`05-next-plan.md`](../sessions/session-2026-11-09/05-next-plan.md) (Блок 1, итерация W8 «Админ + аудит»: «Пользователи (создание, роли, скоупы, сброс пароля, блокировка), журнал аудита с фильтрами (read-only)» — последняя web-итерация Блока 1), контракт `docs/api/openapi.yaml` (теги `users` и `audit` — **реализованы в `core/` целиком с MVP**, b2b-изменений не нужно), [`web-w7-plan.md`](web-w7-plan.md) (W7 завершена 2026-11-22), [`web-w6-plan.md`](web-w6-plan.md), [`web-w5-plan.md`](web-w5-plan.md), [`web-w4-plan.md`](web-w4-plan.md), [`web-w3-plan.md`](web-w3-plan.md).
**Задачи:** GitHub issues [#253 … #257](https://github.com/truebadoor/storeops/issues?q=is%3Aissue+W8) — W8-0…W8-4, по одной на шаг.
**Статус:** выполнена полностью (2026-11-22) — все шаги W8-0…W8-4 смержены, приёмка без дефектов (§8).
**Формат работы:** каждый шаг — отдельная ветка в **git worktree** (workflow §3.4), полный чек-лист верификации на живом стенде и PR; шаги **строго последовательные** (прецедент W2–W7: владелец смержил предыдущий шаг — следующий ветвится от свежего main). Этот документ — мастер-план; issue — выжимка шага со ссылкой сюда.

---

## 1. Цель и границы W8

Кабинет `/admin` «Администрирование» (роли `ADMIN`, конфиг W1-4) получает два реальных раздела вместо заглушки:

- **«Пользователи»** (`/admin/users`): список с фильтрами (роль, активность), создание, редактирование (профиль, роли, скоупы), сброс пароля, блокировка/разблокировка;
- **«Журнал аудита»** (`/admin/audit`): read-only список с фильтрами (тип сущности, действие, период).

Бэк и контракт **готовы с MVP** (как W7 — web-итерация без правок core/openapi): `GET/POST /api/users`, `GET/PATCH /api/users/{id}`, `GET /api/audit`. RBAC бэка: список пользователей — ADMIN/DISPATCHER (CONTRACTOR_MANAGER — только свои, «contractor scope wins», W6-1); create/patch — **только ADMIN**; аудит — ADMIN/DISPATCHER/OPERATIONS_HEAD. В UI кабинет /admin — только ADMIN (конфиг W1-4; диспетчер/опс-хед API-доступ имеют, но интерфейса в /admin им план не заводит).

**Вне границ W8:**

- правки core/openapi — **не нужны вовсе**; «попутные» исправления — дефект = отдельный issue;
- JWT revocation при блокировке (активные токены живут до истечения TTL — backlog P2);
- сброс пароля «самим собой» без админа / e-mail-инвайт — не запрошены 05-next-plan;
- очистка email/phone/скоупа через PATCH — **невозможна в бэке** (аддитивная семантика, см. §3) — UI очистку не предлагает; если понадобится — отдельное b2b-изменение контракта;
- фильтры списка пользователей `networkId`/`contractorId` и фильтры аудита `entityId`/`networkId` — в контракте есть, UI не экспонирует (нет пользовательского сценария-точки входа; параметры остаются на бэке);
- массовые операции над пользователями, группы/команды — не запрошены;
- бэклог #249 (сетевые уведомления сид-пользователей), #180/#181/#182/#183 — вне W8.

## 2. Общие требования к исполнителю (обязательны для каждой задачи W8-N)

Применение **проектного flow** ([`docs/development-workflow.md`](../development-workflow.md)) к задачам W8 — по образцу §2 плана W7, с поправками:

1. **Старт сессии:** прочитать `AGENTS.md`, этот план (целиком §2–§3 + спецификацию своего шага в §5), свой issue. Правила репозитория в силе: нейминг `storeops/core` / БД `storeops`; WorkOrder — единая сущность инцидентов и ППР через `origin`; РФ-контекст — допущение, не аксиома.
2. **Git-флоу:** git worktree (workflow §3.4): `git worktree add -b <ветка> ../storeops-wt-<N> origin/main` + `cp deploy/.env`; ветка `feat/w8-<N>-<slug>` от свежего `main` (docs-шаги — `docs/w8-0-plan`, `docs/w8-4-acceptance`); коммиты — conventional, атомарные; **PR в `main`**: заголовок `type(scope): W8-<N> <суть> (#<issue>)`, в описании — «Closes #<issue>», что сделано, как верифицировано (команды + вывод, DOM-выдержки для UI); при отставании — rebase (job `pr-guard` краснеет иначе); мердж — только **Squash and merge** после ревью владельца и зелёного CI (при исчерпанной квоте Actions — исключение workflow §7.3: локальная верификация + ack владельца в PR; квота исчерпана до сброса 2026-12-07 — все PR W8 идут по §7.3). После мерджа — `git worktree remove` + удаление ветки.
3. **Один шаг = один PR = один issue.** Дефекты бэка/контракта — отдельными issues, в своём PR не чинить.
4. **Верификация на живом стеке** (workflow §6.1): стенд задачи — `bash scripts/stand.sh up --fresh`; чек-лист шага прогоняется **целиком** против живого стенда (сид-пользователи, пароль `Demo1234!`); результаты — в PR. UI-верификация — DOM браузерного агента (программная навигация/клики; `goto` = full load = затирание токена в памяти). По завершении — `stand.sh down`.
5. **Контракт и бэк:** не меняются ни в одном шаге W8 (как W7).
6. **Код:** TypeScript strict; ESLint без ошибок; AntD 5 без кастомного CSS; HTTP — только в `src/api`; токен только в памяти; списки — серверная пагинация 20/50 на каркасе `directoryList.ts`; фикстуры — с живого бэка с provenance (образец — fixtures W2-1/W4-1/W5-2/W6-2/W7-1); страницы W2–W7 не трогать (общие файлы: `menu.tsx` + `App.tsx` — минимальный дифф; удаление `CabinetStubPage` — W8-2, см. §3).
7. **TDD** (workflow §1): тест на требуемую функциональность — сначала red, потом green.
8. **Секреты** в код/коммиты не попадают (`Demo1234!` — только в документации/чек-листах).
9. По завершении шага — обновить строку своего шага в §8 «Журнал выполнения» тем же PR.

## 3. Стек и соглашения

Стек и структура каталогов зафиксированы в W1-1, заморожены. Каркас списков W3-3 (`directoryList.ts`: parseListPaging/buildListQuery/usePagedList, MAX_PAGE_SIZE=100, refetch-on-focus троттл 5с), формы справочников (`problemForm.ts`: applyProblemErrors — 400 → инлайн-поля, 403/409 → тост), теги (`directoryUi.tsx`), pageAdapter-тесты («неизвестный запрос → громкий фейл»), URL-sync — без изменений.

**Кабинет /admin (UI-решения W8 — фиксируются планом, объём согласован 05-next-plan):**

- `menu.tsx`: кабинету `/admin` — группы «Пользователи» (`/admin/users`) и «Журнал аудита» (`/admin/audit`); W8-2 заводит обе группы (аудит до W8-3 — роут-заглушка `SectionStubPage`, механика W3-2);
- `App.tsx`: корень `/admin` → `<Navigate to="/admin/users" replace />` (первый раздел — как дефолтный; deep-link на `/admin` ведёт на список пользователей); `/admin/users` → `UsersPage` (W8-2), `/admin/audit` → `AuditPage` (W8-3);
- после W8-2 заглушка кабинета `CabinetStubPage` остаётся **без единого потребителя** (все 5 кабинетов W1-конфига получают реальные экраны) → удаляется вместе с тестом в W8-2 (deletion beats addition; `SectionStubPage` остаётся — им пользуются заглушки разделов).

**Ключевые факты контракта W8 — пользователи** (ошибки — RFC 7807):

| Операция | Эндпоинт | Правило | Особенности |
|---|---|---|---|
| Список | GET `/api/users` | ADMIN, DISPATCHER; CONTRACTOR_MANAGER — только свои | фильтры `role`/`networkId`/`contractorId`/`isActive` + `page`/`size` (default 20); ответ `PageResponse_UserView` |
| Создать | POST `/api/users` | только ADMIN | 201 `UserView`; **409** — дубликат username/email; **409** — инвариант ролей/скоупа |
| Пользователь по id | GET `/api/users/{id}` | ADMIN, DISPATCHER | UI **не использует** (все поля есть в строке списка) — в api-слое не экспортируется |
| Изменить | PATCH `/api/users/{id}` | только ADMIN | 200 `UserView` |

`UserView`: `id` (uuid), `username`, `fullName`, `email?`, `phone?`, `roles[]` (RoleName), `networkId?`, `storeId?`, `contractorId?`, `isActive`. `RoleName`: DISPATCHER, OPERATIONS_HEAD, NETWORK_MANAGER, STORE_DIRECTOR, CONTRACTOR_MANAGER, TECHNICIAN, ADMIN — тип уже в types.ts (W2-1).

`UserUpsert` (POST): `username` (maxLength 64), `password` (minLength 8), `fullName`, `roles` (обязательные); `email?`, `phone?`, `networkId?`, `storeId?`, `contractorId?`.
`UserPatch` (PATCH): все поля опциональны + `password?` (minLength 8 — **сброс пароля**) и `isActive?` (**блокировка/разблокировка**).

**Семантика PATCH по бэку** (`UserService.patch` + `User`, проверено по коду при планировании): `null`/отсутствующее поле = **не менять**; `roles` заменяется **набором целиком**; scope-поля применяются только если не null. Следствия:

- очистить email/phone/скоуп через API **нельзя** (пустая строка → blankToNull → игнор) — форма правки всегда шлёт актуальные значения всех полей; очистка — вне W8 (см. §1);
- `fullName` пустой/blank не применяется — в форме fullName обязателен (required, как в контракте UserUpsert);
- смена пароля — только явным вводом в поле «Новый пароль» (пустое = не менять).

**Инварианты агрегата User** (`validateInvariants`; нарушение → `DomainRuleViolationException` → **409**): `roles` непусто; `CONTRACTOR_MANAGER`/`TECHNICIAN` требуют `contractorId`; `STORE_DIRECTOR` — `storeId`; `NETWORK_MANAGER` — `networkId`. Дубликаты username/email тоже **409** («Пользователь с логином … уже существует»). Клиентская валидация в форме повторяет инварианты (UX), 409 бэка — страховка.

**Блокировка:** `isActive=false` → вход блокированного — 401 «Учётная запись отключена» (AuthService; в аудит пишется `login_failure`); уже выданный JWT **не отзывается** (revocation — backlog P2, срок жизни токена пилота). UI: кнопка «Заблокировать»/«Разблокировать» в строке (Popconfirm, success → перечитывание списка); для **своей** строки кнопка блокировки не показывается (защита от само-блокировки; снятие ролей с себя UI не гардит — риск §7).

**Ключевые факты контракта W8 — аудит:**

| Операция | Эндпоинт | Правило | Особенности |
|---|---|---|---|
| Список | GET `/api/audit` | ADMIN, DISPATCHER, OPERATIONS_HEAD | фильтры `entityType`/`entityId`/`action`/`networkId`/`from`/`to` + `page`/`size` (default 20); read-only — мутаций у тега нет |

`AuditEntryView`: `id` (int64), `occurredAt` (date-time), `actorUserId?`, `actorUsername?`, `action`, `entityType`, `entityId?`, `networkId?`, `payload?` (свободный объект). Фильтры — точное равенство (`AuditSpecifications`).

**Источник записей** (`AuditWriter`, проверено по коду): обработчик **всех** outbox-событий — `action` = тип события (`wo.created/assigned/acknowledged/en_route/checkin/submitted/accepted/rejected/closed/cancelled/reassigned/sla_breached/sla_escalated`, `act.created/confirmed`, `incident.created`, `pm.generated`, `user.created/updated`), `entityType` = агрегат (`work_order`, `act`, `incident`, `pm_plan`, `user`, …); плюс ручные `login_success`/`login_failure` (`entityType=auth`, payload `{username, outcome}`). **Журнал непуст даже на свежом томе** (сид-события + каждый логин) — приёмке W8-3/W8-4 не нужен пролог ЖЦ для наполнения.

**UI-решения аудита:** фильтры `entityType` (Select по известным агрегатам, allowClear) и `action` (Select по известным значениям из §3, allowClear) — статичные списки в коде; неизвестные типы будущих событий страницу не ломают (таблица рендерит значение как есть, Select — только фильтр); период `from`/`to` — RangePicker с showTime, сериализация dayjs → ISO (UTC-зона браузера, как везде в приложении); `entityId`/`networkId` не экспонируются (§1). Колонки: время, actorUsername, action, entityType, entityId (короткий), payload (компактный JSON, ellipsis). Никаких действий над записями.

## 4. Схема шагов

| Шаг | Issue | Результат | Зависимости | Оценка |
|---|---|---|---|---|
| W8-0 | #253 | Этот мастер-план + указатели в TASK-CONTEXT/README | — | 0,25 д |
| W8-1 | #254 | Контракт-слой users+audit: types + `api/users.ts` + `api/audit.ts` + фикстуры + тесты | W8-0 | 0,5 д |
| W8-2 | #255 | Страница «Пользователи»: список/фильтры, создание/правка, сброс пароля, блокировка; меню + редирект корня /admin; удаление CabinetStubPage | W8-1 | 0,75 д |
| W8-3 | #256 | Страница «Журнал аудита»: read-only список с фильтрами | W8-1…W8-2 | 0,5 д |
| W8-4 | #257 | Регресс-приёмка + рансбук `web-w8-regression.md` + документация | W8-1…W8-3 | 0,5 д |

Итого ~2,5 д (оценка «1 д» из 05-next-plan — только экраны; с контракт-слоем, фикстурами с живого бэка и обязательной фазой регресса реалистичнее). Порядок **последовательный** (прецедент W2–W7): W8-1 — фундамент данных, W8-2 — первый экран (+ навигация кабинета), W8-3 — второй экран, W8-4 — приёмка (полный `dom-regression.sh`, 21 тест — обязательная фаза e2e-flow.md).

## 5. Спецификации шагов

Полные спецификации (цель / состав работ / чек-лист верификации / вне границ) — в issues #253–#257, считаются эталоном; краткая выжимка:

- **W8-0 План (этот документ).** Мастер-план по образцу W7; указатели в TASK-CONTEXT/README; issues #253–#257 заведены. Верификация: структура соответствует web-w7-plan.md, ссылки живые, PR смержен.
- **W8-1 Контракт-слой users + audit.** types.ts: `UserUpsert`, `UserPatch`, `AuditEntryView`, `UserListParams` (role/networkId/contractorId/isActive/page/size), `AuditListParams` (entityType/entityId/action/networkId/from/to/page/size). api: `api/users.ts` — `listUsersPage(params)` → `PageEnvelope<UserView>` (omitEmptyQuery), `createUser(UserUpsert)` → 201, `updateUser(id, UserPatch)` → `UserView`; `api/audit.ts` — `listAuditEntries(params)` → `PageEnvelope<AuditEntryView>`; экспорт index.ts. GET `/api/users/{id}` не экспортируется (§3). Фикстуры с живого стенда с provenance: users-200 (сид-пользователи), users-409-duplicate (дубль username), users-409-role-scope (TECHNICIAN без contractorId), user-patch-200 (блокировка), audit-200 (журнал после логинов/действий), audit-403 (TECHNICIAN — роль без права). Юнит-тесты по фикстурам (пути/параметры/envelope/поля/тела запросов) — TDD red→green; http.ts/problem.ts/token.ts не трогать.
- **W8-2 Страница «Пользователи».** `UsersPage` (pages/): каркас directoryList (пагинация 20/50, URL-sync `?role=&isActive=&page=&size=`, deep-link, «Обновить»/«Сбросить», refetch-on-focus); фильтры role (Select по RoleName) + isActive (Активен/Заблокирован); колонки: username, fullName, роли (Tag), email, phone, скоуп (названия по словарям listNetworksPage/listStoresPage/listContractorsPage size=100, memo id→name), isActive-тег, действия. `UserFormModal` (pages/): создание (username/password/fullName/roles/email/phone/скоупы) и правка (пароль пустой = не менять, roles набором, скоупы по инвариантам); клиентская валидация инвариантов (§3); ошибки — applyProblemErrors. Блокировка/разблокировка — Popconfirm → PATCH isActive; своей строке кнопка блокировки не показывается. Меню/роуты: группы /admin в menu.tsx, редирект корня в App.tsx, удаление CabinetStubPage (+тест). Тесты (TDD red→green): рендер списка по фикстуре, фильтры в query, пагинация, открытие модалки create/edit, сабмит create (тело = UserUpsert), edit без пароля (password отсутствует в теле), edit с паролем, инвариант-валидация (TECHNICIAN без contractorId не сабмитится), блокировка → PATCH, своя строка без кнопки, 409 → тост. Live DOM: список сид-пользователей, фильтры, создание техника подрядчика → вход новым, блокировка → 401 «Учётная запись отключена», сброс пароля → вход новым паролем.
- **W8-3 Страница «Журнал аудита».** `AuditPage` (pages/): каркас directoryList (URL-sync `?entityType=&action=&from=&to=&page=&size=`); фильтры/колонки — §3; read-only. Тесты (TDD red→green): рендер по фикстуре, фильтры в query (entityType/action/from/to), пагинация, пустое состояние, отсутствие мутаций. Live DOM: журнал свежого тома непуст (login_success после входа), фильтры сужают, URL-sync восстанавливает.
- **W8-4 Приёмка + доки.** Стенд с нуля; регресс чек-листов W8-1…W8-3 на одном стенде **без правок кода**; **обязательная фаза e2e-flow.md: полный `dom-regression.sh` (21 тест)**; ролевые проверки (пункт меню /admin только у ADMIN; прямой URL /admin/users под диспетчером → CabinetRouteGate на свой кабинет; curl-негативы: TECHNICIAN на GET /api/users → 403, PATCH → 403, GET /api/audit → 403); сквозной сценарий на чистом томе: логин admin → создание пользователя (техник подрядчика) → вход новым → блокировка → повторный вход 401 → разблокировка → сброс пароля → вход новым паролем → аудит: user.created/user.updated/login_success/login_failure видны, фильтры работают; `smoke.sh --quick` + полный smoke + CI main; доки: TASK-CONTEXT (§2/§6/§7), README (таблица «Статус»: W8 закрыта — **Блок 1 web выполнен**), web/README (демо-сценарий W8), журнал §8; рансбук [`web-w8-regression.md`](web-w8-regression.md) (создаётся этим же шагом по образцу web-w7-regression.md); отчёт `docs/sessions/session-2026-11-22-w8/README.md`.

## 6. Definition of Done W8

1. Все issues #253–#257 закрыты мерджами, пайплайн main зелёный (или §7.3 задокументирован).
2. На стенде с чистого тома (`stand.sh up --fresh`) воспроизводится сквозной сценарий §5 (W8-4): admin создаёт/блокирует/разблокирует пользователя, сбрасывает пароль; вход блокированного → 401; журнал аудита фиксирует все шаги.
3. Полный `dom-regression.sh` (21 тест) зелёный на финальном main; `smoke.sh --quick` и полный smoke зелёные.
4. Контракт/бэк не изменены ни в одном шаге; core-счётчики 508/508 не изменились; web-счётчики выросли на тесты W8.
5. Документация актуализирована: TASK-CONTEXT, README (Блок 1 web закрыт), web/README (демо-сценарий W8), журнал §8 заполнен; system-design — только при отклонениях (не планируются).

## 7. Риски и заметки

- **PATCH аддитивный:** очистка email/phone/скоупа невозможна через API (§3) — форма правки шлёт актуальные значения; UI очистку не предлагает; если владельцу понадобится — b2b-изменение контракта отдельным issue.
- **Саморазрушение ADMIN:** бэк не запрещает админу разжаловать себя/последнего ADMIN (инвариантов «минимум один ADMIN» нет). UI-гард минимальный: своя строка без кнопки блокировки; снятие ролей с себя не гардится — восстановление через сид/БД (пилот). Если владельцу нужен гард — отдельное issue на бэк.
- **Блокировка не убивает активные сессии** (JWT revocation — backlog P2): заблокированный пользователь с живым токеном работает до истечения TTL; вход заново — 401. В чек-листах проверяется именно повторный вход.
- **Статичные списки entityType/action в Select:** новые типы событий бэка не сломают страницу (таблица рендерит как есть; фильтр просто не предложит новое значение) — осознанный компромисс против «свободного ввода» (опечатки дают пустой результат без диагностики).
- **Время в фильтрах from/to:** RangePicker с showTime в локальной зоне браузера, сериализация в ISO — как остальное приложение; сравнение на бэке — точное неравенство по occurredAt.
- **Роли в таблице —(Tag на каждую роль):** комбинации ролей у сид-пользователей не встречаются, но контракт допускает (roles[]); рендер — список тегов без предположений о порядке.
- **Токен в памяти ⇒ F5 = ре-логин:** как W2–W7; программная навигация вместо goto; returnTo-политика W1-3 возвращает на /admin/users.
- **Гигиена CI:** rebase перед PR; pr-guard — формат заголовка `type(scope): W8-<N> … (#N)`, closing keyword, target main, свежесть; квота Actions исчерпана (сброс 2026-12-07) — PR идут по исключению §7.3 (локальная верификация + ack владельца).

## 8. Журнал выполнения

| Шаг | Issue | Ветка | PR | Статус |
|---|---|---|---|---|
| W8-0 | #253 | `docs/w8-0-plan` | [#258](https://github.com/truebadoor/storeops/pull/258) | выполнен — смержен (squash `371b403`) — мастер-план итерации W8 (этот документ) + указатели в TASK-CONTEXT/README; issues #254–#257 заведены; b2b-изменений нет |
| W8-2 | #255 | `feat/w8-2-users-page` | [#262](https://github.com/truebadoor/storeops/pull/262) | выполнен — смержен (squash `a22fbcc`) — UsersPage (таблица, фильтры role/isActive с URL-sync, скоуп названиями по словарям size=100) + UserFormModal (создание/правка, инварианты ролей клиентски, пароль пустой = «не менять», username заблокирован в правке) + блокировка/разблокировка (Popconfirm → PATCH isActive, своя строка без кнопки) + навигация (группы /admin в menu.tsx, корень /admin → редирект /admin/users) + **удаление CabinetStubPage** (все 5 кабинетов — реальные экраны); menu.test обновлён; 14 тестов — TDD red→green; vitest **482 passed** (+15); live DOM (stand-06890, IAB): создание tech-w8-live → вход → фильтр → блокировка → 401 «Учётная запись отключена» → сброс пароля → вход новым → разблокировка; стенд снят |
| W8-3 | #256 | `feat/w8-3-audit-page` | [#263](https://github.com/truebadoor/storeops/pull/263) | выполнен — смержен (squash `19a6b67`) — AuditPage: read-only таблица GET /api/audit на каркасе directoryList (пагинация 20/50, URL-sync `?entityType=&action=&from=&to=&page=&size=`), фильтры entityType/action (статичные списки — §3) + период RangePicker showTime → ISO; колонки время/актор/действие/сущность/ID-короткий+Tooltip/payload-JSON+Tooltip; мутаций нет; App.tsx → /admin/audit; 8 тестов — TDD red→green; vitest **490 passed** (+8); live DOM (stand-07497): журнал непуст на свежом томе (2 записи login_success смоука), фильтры сужают + URL-sync, «Сбросить», deep-link периода через returnTo; стенд снят |
| W8-4 | #257 | `docs/w8-4-acceptance` | — | выполнен — регресс-приёмка по рансбуку [`web-w8-regression.md`](web-w8-regression.md) (создан этим шагом) на финальном main `19a6b67` без правок кода: Ф0 (web 490, lint/typecheck/build; core 508/508 — счётчик не изменился, core/openapi диффы W8 пусты; openapi 63/61; stand.test 12/12), Ф1 ролевые (curl-негативы: tech 403 ×4, dispatcher read 200/мутации 403; UI-гвард: без пункта меню, ре-логин через returnTo → CabinetRouteGate на /dispatcher), Ф2 сквозной на чистом томе (12 шагов: создание tech-w8-live → вход → фильтр → блокировка → 401 «Учётная запись отключена» → сброс пароля → разблокировка → вход новым → журнал 17 записей со всеми типами событий + фильтр), Ф3 полный smoke **SMOKE OK**, Ф4 dom-regression **21/21** (обязательная фаза); **дефектов нет**; отчёт [`sessions/session-2026-11-22-w8/README.md`](../sessions/session-2026-11-22-w8/README.md); доки: TASK-CONTEXT (§2 п.37, §6, §7), README (таблица «Статус» — W8 закрыта, **Блок 1 web выполнен**), web/README (демо-сценарий W8) |
| W8-1 | #254 | `feat/w8-1-users-audit-contract` | [#261](https://github.com/truebadoor/storeops/pull/261) | выполнен — смержен (squash `c00fa58`) — контракт-слой users+audit: types (`UserUpsert`/`UserPatch` с комментарием аддитивной семантики/`AuditEntryView`) + `api/users.ts` (listUsersPage/createUser/updateUser; GET /users/{id} не экспортирован) + `api/audit.ts` (listAuditEntries) + экспорт index.ts; **7 фикстур с живого стенда** (users-200, users-201-created, users-409-duplicate «уже существует», users-409-role-scope «требует привязки к подрядчику», user-patch-200 блокировка, audit-200 9 записей, audit-403 «Требуется одна из ролей…») + provenance; тесты 10 — TDD red→green; vitest **467 passed** (+10); НАХОДКА: lint red на main (unused `actionCall` в NotificationBell.test.tsx — регресс #252, CI не поймал из-за квоты) → issue #259 + hotfix PR #260 (squash `616c0ea`); стенд снят |

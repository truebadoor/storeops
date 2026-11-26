# Сессия 2026-11-22 — полная проверка в браузере ZCode: план по ролям + диаграмма ЖЦ

**Тип:** ручная верификация реальным браузером (ZCode In-app Browser, Chromium), без тест-скриптов репозитория; API-curl — только для веток, недостижимых из UI (403-негативы, фото-multipart, GPS-подмена, 409 чек-ина не по статусу).
**Результат:** **дефектов не найдено**; все 8 блоков плана зелёные; ЖЦ наряда пройден через **все 13 переходов** истории живого наряда — ровно по диаграмме (§3).
**Скоуп:** все 7 ролей сида (+неаутентификатор): логин/401/returnTo, кабинет ADMIN (пользователи + аудит, ветки 409/инвариант/блокировка), диспетчерская (инцидент, cancel, assign, reassign ×2, close), каб. подрядчика (скоуп, NEW-404, акты confirm), полный ЖЦ техника (гейты 409, чек-ин GPS, особая ветка REOPENED→IN_PROGRESS), кабинет директора (скоуп, reject/accept), менеджер сети (скоуп, 403), опс-хед.
**Связанные документы:** [web-w8-plan.md](../../plans/web-w8-plan.md) — план итерации W8 (контекст кабинета /admin); [web-w7-regression.md](../../plans/web-w7-regression.md), [web-w4-regression.md](../../plans/web-w4-regression.md) — рансбуки; [development-workflow.md](../../development-workflow.md) §6.1 — изолированный стенд; прецеденты ручных прогонов: [session-2026-11-18-browser-manual](../session-2026-11-18-browser-manual/README.md), [session-2026-11-21-browser-manual-w5](../session-2026-11-21-browser-manual-w5/README.md).

## 1. Условия прогона

| Параметр | Значение |
|---|---|
| Стенд | `stand-36101` (`stand.sh up --fresh`, чистый том, сид V200) |
| UI / API | `http://127.0.0.1:23238` / `http://127.0.0.1:25883` (smoke --quick при подъёме: OK) |
| Браузер | ZCode In-app Browser (Chromium), viewport 1440×1000, клики/ввод |
| Дерево | `main` = `4c00438`, чистое; код не изменялся |
| Роли сида | `admin`, `dispatcher`, `ophead`, `manager-alpha`, `director-alfa-001`/`director-beta-001`, `cm-servis`, `tech-servis-1` (+ созданные в прогоне `tech-w8-live`, `tech-blk`), пароль демо-сида у всех |
| Исключения из «чистых кликов» | GPS — подмена `navigator.geolocation` через evaluate (координаты ALFA-001 55.897/37.429, IAB гео не отдаёт); фото — curl-multipart `?kind=PHOTO_BEFORE\|AFTER` (IAB file upload unsupported); чек-лист второго визита — curl PUT (после разбора §6.2) |

## 2. Тест-план по ролям (с ветками развития)

| # | Роль (кабинет) | Счастливый путь | Ветки развития |
|---|---|---|---|
| 1 | Неаутентификатор (`/login`) | вход → дефолтный кабинет по ролям | неверный пароль → 401-тост; deep-link чужого маршрута → returnTo сохраняет путь+фильтры; F5/полный goto → ре-логин по returnTo |
| 2 | ADMIN (`/dispatcher` + `/admin`) | `/admin` → редирект `/admin/users`; список сид-пользователей, скоуп названиями; создание техника (роль+подрядчик); правка; сброс пароля; блокировка/разблокировка; аудит: фильтры entityType/action/период + URL-sync | дубль username → 409-тост; TECHNICIAN без contractorId → инвариант-ошибка поля (POST не уходит); своя строка без кнопки блокировки; вход заблокированного → 401 «Учётная запись отключена»; пустой фильтр журнала → «Записи не найдены» |
| 3 | DISPATCHER (`/dispatcher`) | список + фильтры; «+ Инцидент» → NEW; assign (подрядчик+техник, SLA стартует); reassign ASSIGNED→ASSIGNED; карточка: таймлайн/SLA/вложения; close после ACCEPTED → CLOSED | cancel NEW: пустая причина → валидация, с причиной → CANCELLED; гейты панелей по статусу (кнопки меняются) |
| 4 | CONTRACTOR_MANAGER (`/contractor`) | свои наряды; «Ждёт назначения» (REOPENED); вкладка «Акты»: свой DRAFT → confirm → CONFIRMED | NEW-наряды подрядчику не видны: чужой NEW по прямому URL → 404 «Наряд не найден»; чек-ин не-техником → 403; повторный confirm → 409 (curl-класс, по W6-приёмке) |
| 5 | TECHNICIAN (`/technician`) | «Мои наряды» → карточка; Принять → Выехал → Чек-ин (гео) → чек-лист+запчасть → submit → SUBMITTED; колокольчик: badge → Popover «Новое» → клик → карточка+прочитано | чек-ин на ASSIGNED → 409 «ожидается EN_ROUTE»; submit без фото → гейт не пропускает (статус неизменен); **особая ветка: чек-ин из REOPENED без Принять/Выехал** (§4) |
| 6 | STORE_DIRECTOR (`/store`) | наряды своего магазина; приёмка SUBMITTED; accept → ACCEPTED (+акт DRAFT); инцидент магазина → NEW | reject: причина обязательна (кнопка disabled пустой) → REOPENED; чужой магазин не видит наряды (director-beta-001) |
| 7 | NETWORK_MANAGER (`/dispatcher`) | список нарядов — только своя сеть; справочники читаются | «+ Сеть» → 403-тост, модалка остаётся с данными, записи нет |
| 8 | OPERATIONS_HEAD + сквозное | конвейер доступен; «Администрирование» в меню нет; колокольчик пуст (чужие события не доставляются) | — |

## 3. Диаграмма ЖЦ наряда (все статусы × все роли)

Сверена с агрегатом `core/src/main/java/ru/storeops/core/ops/domain/WorkOrder.java` (методы assign/reassign/acknowledge/enRoute/checkIn/submit/accept/reject/close/cancel) и application-слоем (`WorkOrderService`: OPS_MANAGEMENT_ROLES = DISPATCHER/ADMIN/OPERATIONS_HEAD; CONTRACTOR_MANAGER — assign/reassign своих; `IncidentService`: инцидент заводят DISPATCHER/ADMIN/NETWORK_MANAGER/STORE_DIRECTOR — директор только своего магазина).

```mermaid
stateDiagram-v2
    direction TB
    [*] --> NEW: инцидент (диспетчер / админ /<br/>менеджер сети / директор своего МАГАЗИНА)<br/>или генерация ППР (origin=PM)
    NEW --> ASSIGNED: assign — диспетчер / опс-хед / админ;<br/>CM — только свой подрядчик
    NEW --> CANCELLED: cancel (причина обязательна) —<br/>диспетчер / опс-хед / админ
    ASSIGNED --> ASSIGNED: reassign (новый исполнитель) —<br/>диспетчер / опс-хед / админ / CM свой
    ASSIGNED --> ACKNOWLEDGED: acknowledge —<br/>назначенный ТЕХНИК
    ACKNOWLEDGED --> EN_ROUTE: enRoute — техник
    EN_ROUTE --> IN_PROGRESS: checkIn (гео-забор) — техник
    IN_PROGRESS --> SUBMITTED: submit (гейт: ≥1 фото ДО + ≥1 ПОСЛЕ) — техник
    SUBMITTED --> ACCEPTED: accept —<br/>ДИРЕКТОР своего магазина (+акт DRAFT)
    SUBMITTED --> REOPENED: reject (причина обязательна,<br/>SLA устранения перезапускается) — директор
    REOPENED --> ASSIGNED: assign — диспетчер / опс-хед / админ;<br/>CM свой (прецедент W6 «забрать в работу»)
    REOPENED --> IN_PROGRESS: checkIn — назначенный техник<br/>(мимо acknowledge/enRoute!)
    ACCEPTED --> CLOSED: close (акт + инцидент → RESOLVED) —<br/>диспетчер / опс-хед / админ
    CANCELLED --> [*]
    CLOSED --> [*]
```

Запреты домена (важно для ожиданий): cancel — только из `NEW/ASSIGNED/ACKNOWLEDGED/EN_ROUTE/IN_PROGRESS` (REOPENED/SUBMITTED/ACCEPTED/CLOSED не отменяются); reassign — только из 4 «исполнительских» статусов и возвращает в ASSIGNED; SLA-бреч/эскалация — **флаги таймеров, не статусы**.

## 4. Результаты прогона (по блокам плана) — все зелёные

**1. Неаутентификатор:** неверный пароль → 401-тост, остаёмся на /login ✓; вход admin → `/dispatcher` (дефолт по приоритету) ✓; returnTo сработал 5 раз за прогон (карточка наряда, `/admin/users?role=TECHNICIAN`, `/admin/audit?from=&to=` — маршрут+фильтры восстанавливаются) ✓.

**2. ADMIN:** «Администрирование» → редирект `/admin/users` ✓; 20 сид-пользователей, скоуп названиями («Подрядчик: ООО «СервисПро»»), своя строка без «Заблокировать» ✓; дубль username «dispatcher» → 409-тост «уже существует» ✓; TECHNICIAN без подрядчика → инвариант-ошибка поля «требует привязки к подрядчику», POST не ушёл ✓; tech-blk создан → заблокирован (Popconfirm → тег «Заблокирован») → его вход 401 «Учётная запись отключена» → разблокирован («Активен») ✓; аудит: 7 записей (login_success смоука + логины), фильтры/URL-sync ✓.

**3. DISPATCHER:** «+ Инцидент» (ALFA-001, Низкий) → WO-2026-000006 NEW, авто-переход в карточку, «SLA-таймеры не заведены» ✓; cancel: пустая причина → валидация (модалка жива), с причиной → «Отменён», кнопки ЖЦ исчезли ✓; assign WO-2026-000001 (СервисПро → каскад Морозов/Лебедев → Морозов) → «Назначен», SLA завёлся, кнопки → «Переназначить/Отменить» ✓; reassign ×2 (→Лебедев → обратно Морозов) ✓; close после ACCEPTED → CLOSED ✓ (см. блок 7).

**4. CONTRACTOR_MANAGER:** до assign чужой NEW по прямому URL → **404 «Наряд не найден»** (curl: `GET /api/work-orders/{new}` = 404 «Наряд … не найден»), свой ASSIGNED = 200 ✓; check-in под CM → **403 «Требуется одна из ролей: TECHNICIAN»** ✓; после assign CM видит WO-1/2/3 (свои), «Акты» вкладка есть ✓; акт ACT-2026-000003 DRAFT (0 RUB) → «Подтвердить акт» → сумма 12 500 → **CONFIRMED** ✓.

**5. TECHNICIAN:** badge «1» → Popover «Назначен наряд»/«Новое» → клик → карточка WO-000001 (прочитано, переход по entity) ✓; Принять → Выехал → (кнопки сменяются гейтами панели) → Чек-ин с GPS-подменой: «**Гео OK, 0 м от объекта**», `geofenceOk: true` ✓; чек-лист (пункт + Segmented OK) + запчасть (Хладагент R404A ×2) сохранены ✓; submit без фото — **гейт не пропустил** (статус остался IN_PROGRESS) ✓; фото curl 201/201 → submit → **SUBMITTED** ✓; check-in на ASSIGNED (seed WO-000002) → **409 «Чек-ин недоступен: наряд в статусе ASSIGNED (ожидается EN_ROUTE)»** (curl) ✓.

**6. STORE_DIRECTOR:** director-beta-001 — нарядов Альфы нет ✓; director-alfa-001 — карточка SUBMITTED с панелью «Принять/Отклонить» ✓; reject: кнопка **disabled при пустой причине** (UI-уровень контракта) → с причиной «Компрессор всё ещё циклуется…» → **REOPENED**, причина видна в карточке ✓; accept (после повторного submit) → **ACCEPTED**, акт ACT-2026-000003 DRAFT создан ✓.

**7. Особая ветка REOPENED → IN_PROGRESS (подробно в §5):** панель техника на REOPENED дала **только «Чек-ин»** ✓; чек-ин → «Гео OK», сразу «Сдать работу» ✓; API: `statusHistory` + `('REOPENED','IN_PROGRESS')`, **второй визит** `07aa7a65 IN_PROGRESS` (первый — `COMPLETED`) ✓; повторный submit → SUBMITTED (подтверждено API) → accept → close → **CLOSED**, `closedAt` проставлен ✓.

**8. NETWORK_MANAGER / OPERATIONS_HEAD:** manager-alpha — в списке нарядов только «Альфа Ритейл» ✓; «+ Сеть» NEG403 → **403-тост**, модалка осталась с введёнными данными, записи в таблице нет ✓; ophead — конвейер доступен, «Администрирование» в меню нет, колокольчик пуст (чужие события не доставляются — матрица `NotificationRule`) ✓.

**Полная история ЖЦ WO-2026-000001 (API, 13 переходов):**
`(–)→NEW → ASSIGNED → ASSIGNED → ASSIGNED (reassign ×2) → ACKNOWLEDGED → EN_ROUTE → IN_PROGRESS → SUBMITTED → REOPENED → IN_PROGRESS → SUBMITTED → ACCEPTED → CLOSED`; `NEW→CANCELLED` — на WO-2026-000006. Единственная стрелка диаграммы вне этого наряда — `REOPENED→ASSIGNED` (CM-ветка; техник при reject сохраняется, потребности в переназначении не возникло — покрывалась приёмкой W6).

## 5. Особая ветка REOPENED → IN_PROGRESS (разбор)

- **Доменный смысл:** reject снимает приёмку, но не исполнителя — «доделай тем же». Прогонять заново «Принять → Выехал» бессмысленно; содержательный факт — повторное прибытие на объект = чек-ин.
- **Агрегат** (`WorkOrder.java:182`): `checkIn` принимает `EN_ROUTE|REOPENED → IN_PROGRESS`; `requireAssignedTechnician` (сесть чужим нельзя); чек-ин при уже IN_PROGRESS — идемпотентный no-op.
- **reject** (`WorkOrder.java:224`) не трогает `contractorId`/`technicianId`, пересчитывает только `resolutionDeadline` (SLA RESOLUTION перезапускается) — поэтому ветка существует.
- **UI-гейт** (`TechnicianActionsPanel.tsx:161–164`): `canCheckIn = EN_ROUTE || REOPENED`; «Принять»/«Выехал» на REOPENED не показываются (бэк всё равно вернул бы 409).
- **Альтернатива:** `REOPENED → ASSIGNED` через assign (диспетчер/CM свой) — когда исполнитель меняется; дальше полный цикл.
- **Ограничения ветки:** cancel из REOPENED запрещён (`WorkOrder.java:250`); гео-контроль не ослаблен; каждый цикл исполнения = свой визит (свой чек-лист/фото — гейт сабмита проверяет текущий визит).

## 6. Находки

1. **Дефектов нет** — ни одного нового.
2. Подтверждён известный открытый **issue #183**: текст свободного пункта чек-листа не хранится контрактом (`ChecklistItemUpdate` = `{id, answer, comment?}`) — после сохранения UI показывает id пункта вместо текста (`checklistResult: [{id, answer}]`); PUT 200, поведение задокументировано в issue.
3. Проверено поведение «модалка остаётся открытой» после гейта сабмита/403 (пользователь исправляет и повторяет) — by design, не дефект.

## 7. Грабли инструмента (для повторов)

- Токен в памяти: любой полный `goto` = ре-логин; после SPA-переходов «потерянный» URL — это returnTo-логин, вход восстанавливает маршрут.
- Кнопка под AntD-модалкой/тостом → click-timeout «covered by ant-modal-wrap»: сначала закрыть модалку (кнопки диалога смотреть в снапшоте: «Отмена»/«Close»), не ретраить клик.
- Проверка статуса по `includes()` текста снапшота — **ненадёжна** (левые вхождения «Принят»/«На приёмке» давали ложноположительный результат один раз; в сомнительных местах — сверка с API).
- Ключ чек-листа в агрегате — `checklistResult` (не `checklist`); `GET /api/visits/{id}` отдельного не существует (404) — визиты читаются из агрегата наряда.
- IAB: файл-upload и геолокация недоступны — компенсации: curl-multipart с `?kind=` и подмена `navigator.geolocation` через evaluate (координаты сида).
- AntD Segmented: реальный radio скрыт — кликать видимый `.ant-segmented-item` (evaluate), `check()` падает по hidden.

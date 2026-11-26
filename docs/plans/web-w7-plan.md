# План W7 — web/: уведомления (колокольчик, список, «прочитать все»)

**Дата:** 2026-11-22
**База:** [`05-next-plan.md`](../sessions/session-2026-11-09/05-next-plan.md) (Блок 1, итерация W7 «Уведомления»: «Колокольчик + `unread-count` (polling 30с), список, «прочитать все»; переход по entity»), контракт `docs/api/openapi.yaml` (тег `notifications` — **реализован в `core/` целиком**, b2b-изменений не нужно), [`web-w6-plan.md`](web-w6-plan.md) (W6 завершена 2026-11-21), [`web-w5-plan.md`](web-w5-plan.md), [`web-w4-plan.md`](web-w4-plan.md), [`web-w3-plan.md`](web-w3-plan.md).
**Задачи:** GitHub issues [#240 … #243](https://github.com/truebadoor/storeops/issues?q=is%3Aissue+W7) — W7-0…W7-3, по одной на шаг.
**Статус:** запланирована (2026-11-22).
**Формат работы:** каждый шаг — отдельная ветка в **git worktree** (workflow §3.4), полный чек-лист верификации на живом стенде и PR; шаги **строго последовательные** (прецедент W2–W6: владелец смержил предыдущий шаг — следующий ветвится от свежего main). Этот документ — мастер-план; issue — выжимка шага со ссылкой сюда.

---

## 1. Цель и границы W7

Глобальный колокольчик в Header `AppLayout` (виден во всех кабинетах — уведомления не привязаны к роли): Badge с числом непрочитанных (polling 30с), Popover со списком последних уведомлений, «Прочитать все», переход по entity в карточку наряда. Бэк и контракт **готовы с первого дня пилота** (W7 — единственная web-итерация без правок core/openapi): 4 эндпоинта `/api/notifications*`, `NotificationView`, генерация — consumer доменных событий нарядов (`SlaNotificationHandler` → матрица `NotificationRule`, все каналы `IN_APP`).

**Вне границ W7:**

- итерация W8: `/admin` (пользователи, аудит);
- WebSocket/real-time (P3 backlog — polling 30с зафиксирован решением 05-next-plan);
- e-mail/SMS-каналы (`channel` имеет enum, бэк создаёт только `IN_APP`; доставка наружу — вне пилота);
- настройка правил/получателей уведомлений в UI (матрица `NotificationRule` — доменная политика бэка, не UI);
- полноценная страница-лента уведомлений с пагинацией/фильтрами (список = последние 20 в Popover + «Обновить»; лента не запрошена 05-next-plan; `unreadOnly`-параметр контракта не экспонируется в UI);
- изменения контракта/бэка — **не нужны вовсе**; «попутные» исправления — дефект = отдельный issue;
- адаптив AppLayout (#181), CHECKLIST_PHOTO (#179), чек-ин без гео (#180), TLS (#182), фото-multipart-500 (#218) — бэклог.

## 2. Общие требования к исполнителю (обязательны для каждой задачи W7-N)

Применение **проектного flow** ([`docs/development-workflow.md`](../development-workflow.md)) к задачам W7 — по образцу §2 плана W6, с поправками:

1. **Старт сессии:** прочитать `AGENTS.md`, этот план (целиком §2–§3 + спецификацию своего шага в §5), свой issue. Правила репозитория в силе: нейминг `storeops/core` / БД `storeops`; WorkOrder — единая сущность инцидентов и ППР через `origin`; РФ-контекст — допущение, не аксиома.
2. **Git-флоу:** git worktree (workflow §3.4): `git worktree add -b <ветка> ../storeops-wt-<N> origin/main` + `cp deploy/.env`; ветка `feat/w7-<N>-<slug>` от свежего `main` (docs-шаги — `docs/w7-0-plan`, `docs/w7-3-acceptance`); коммиты — conventional, атомарные; **PR в `main`**: заголовок `type(scope): W7-<N> <суть> (#<issue>)`, в описании — «Closes #<issue>», что сделано, как верифицировано (команды + вывод, DOM-выдержки для UI); при отставании — rebase (job `pr-guard` краснеет иначе); мердж — только **Squash and merge** после ревью владельца и зелёного CI (при исчерпанной квоте Actions — исключение workflow §7.3: локальная верификация + ack владельца в PR). После мерджа — `git worktree remove` + удаление ветки.
3. **Один шаг = один PR = один issue.** Дефекты бэка/контракта — отдельными issues, в своём PR не чинить.
4. **Верификация на живом стеке** (workflow §6.1): стенд задачи — `bash scripts/stand.sh up --fresh`; чек-лист шага прогоняется **целиком** против живого стенда (сид-пользователи, пароль `Demo1234!`); результаты — в PR. UI-верификация — DOM браузерного агента (программная навигация/клики; `goto` = full load = затирание токена в памяти). По завершении — `stand.sh down`.
5. **Контракт и бэк:** не меняются ни в одном шаге W7 (отличие от W5-1/W6-1).
6. **Код:** TypeScript strict; ESLint без ошибок; AntD 5 без кастомного CSS; HTTP — только в `src/api`; токен только в памяти; список уведомлений — серверная пагинация (size=20); фикстуры — с живого бэка с provenance (образец — fixtures W2-1/W4-1/W5-2/W6-2); страницы/селекты W2–W6 не трогать (единственная точка правки общих файлов — `AppLayout` + barrel `index.ts` — держать дифф минимальным).
7. **TDD** (workflow §1): тест на требуемую функциональность — сначала red, потом green.
8. **Секреты** в код/коммиты не попадают (`Demo1234!` — только в документации/чек-листах).
9. По завершении шага — обновить строку своего шага в §8 «Журнал выполнения» тем же PR.

## 3. Стек и соглашения

Стек и структура каталогов зафиксированы в W1-1, заморожены. HTTP-инфраструктура W1-2 (`http.ts`, `problem.ts` → `ApiError`, `showProblem`), auth W1-3 (токен в памяти, `useAuth().user` — `CurrentUserView`), layout W1-4 (`AppLayout`: Header = имя + теги ролей + «Выйти» — колокольчик добавляется слева от тегов ролей), карточка наряда W2-3 (`/work-orders/:id` — общий роут всех кабинетов, чужая — 404-ветка «Наряд не найден» W5-3), refetch-on-focus #83, reloadSignal при смене вкладок W5-4 — без изменений.

**Ключевые факты контракта W7** (ошибки — RFC 7807; бэк готов целиком):

| Операция | Эндпоинт | Правило | Особенности |
|---|---|---|---|
| Список | GET `/api/notifications` | свои (RBAC — любой аутентифицированный) | параметры `unreadOnly?`/`page`/`size` (default 20); ответ `PageResponse_NotificationView` (PageEnvelope + content) |
| Счётчик | GET `/api/notifications/unread-count` | свои | ответ `{ count: number }` |
| Прочитать | POST `/api/notifications/{id}/read` | только своё | `204`; чужое → `403` problem; повтор (уже прочитанное) — идемпотентно `204` |
| Прочитать все | POST `/api/notifications/read-all` | свои | `204` |

`NotificationView`: `id` (uuid), `eventType` (`wo.assigned`/`wo.sla_breached`/`wo.rejected`/`wo.accepted`/`wo.closed`), `title` («Назначен наряд», «Нарушение SLA», «Наряд отклонён», «Наряд принят», «Наряд закрыт» — матрица `NotificationRule`), `body?` (текст с номером наряда), `entityType?` (`"work_order"`), `entityId?`, `channel` (enum IN_APP/EMAIL/SMS — бэк создаёт только IN_APP), `readAt?` (**фактический контракт, W7-1: openapi заявлял `isRead` — расхождение #245**; у непрочитанных ключ отсутствует, непрочитанность = `readAt == null`), `createdAt`. Порядок ответа не специфицирован. Дедупликация — `(recipient, eventType, entityId)` (NotificationService.existsDuplicate); для SLA-событий `entityId` = `"<workOrderId>.<timerKind>"` (REACTION/RESOLUTION — разные факты) — **переход по entity берёт первую часть до точки**.

Генерация на живом стенде: события нарядов (assign → получатели техник + менеджер подрядчика; reject → менеджер + диспетчер сети; accepted → техник; closed → директор магазина; sla_breached → диспетчер сети + OPERATIONS_HEAD, таймер breach — ~50 мин поллер на свежом томе, в сценарии W7 не ждём). На свежем томе у сид-пользователей уведомлений нет (пустой список + count 0) — живые уведомления готовятся прологом ЖЦ (рансбук W4/W5/W6 или curl).

**UI-решения W7 (фиксируются планом, владелец согласовал объём 05-next-plan):**

- колокольчик — в Header `AppLayout` слева от тегов ролей (`Badge` на `Button` с `BellOutlined`; `count>0` → числовой badge, 0 → без цифры); клик — Popover со списком;
- список в Popover: последние 20 (`GET /api/notifications?size=20`), каждый элемент — title (полужирный для непрочитанных) + body + время (AntD), непрочитанные выделены; клик по непрочитанному → `POST {id}/read`; клик по элементу с `entityType=work_order` → `navigate('/work-orders/' + entityId до '.')` + закрытие Popover;
- шапка Popover: «Уведомления» + кнопка «Прочитать все» (disabled при count 0) → `POST read-all`;
- polling: `unread-count` каждые 30с (`setInterval`, cleanup при unmount) + refetch count при focus-возврате (#83) + перечитывание списка при открытии Popover и после read/read-all;
- ошибки фонового polling — **silent** (шторм тостов каждые 30с при недоступном сервере недопустим; 401 обрабатывает глобальный logout-интерцептор); ошибки явных действий (read/read-all) — `showProblem`;
- компонент рендерится только аутентифицированным (внутри `AppLayout`), токен в памяти — F5 = ре-логин (returnTo-политика W1-3).

## 4. Схема шагов

| Шаг | Issue | Результат | Зависимости | Оценка |
|---|---|---|---|---|
| W7-0 | #240 | Этот мастер-план + указатели в TASK-CONTEXT/README | — | 0,25 д |
| W7-1 | #241 | Контракт-слой notifications: types + `api/notifications.ts` + фикстуры + тесты | W7-0 | 0,5 д |
| W7-2 | #242 | Колокольчик в AppLayout: Badge + polling 30с + Popover-список + «Прочитать все» + переход по entity | W7-1 | 0,75 д |
| W7-3 | #243 | Регресс-приёмка + рансбук `web-w7-regression.md` + документация | W7-1…W7-2 | 0,5 д |

Итого ~2 д (оценка «0,5 д» из 05-next-plan — только экран; с контракт-слоем, фикстурами с живого бэка и обязательной фазой регресса реалистичнее ~2). Порядок **последовательный** (прецедент W2–W6): W7-1 — фундамент данных (без фикстур тесты колокольчика врут), W7-2 — единственная UI-точка правки (`AppLayout`), W7-3 — приёмка (по e2e-flow.md — обязательная фаза: полный `dom-regression.sh`, 21 тест).

## 5. Спецификации шагов

Полные спецификации (цель / состав работ / чек-лист верификации / вне границ) — в issues #240–#243, считаются эталоном; краткая выжимка:

- **W7-0 План (этот документ).** Мастер-план по образцу W6; указатели в TASK-CONTEXT/README; issues #240–#243 заведены. Верификация: структура соответствует web-w6-plan.md, ссылки живые, PR смержен.
- **W7-1 Контракт-слой notifications.** types.ts: `NotificationView`, `NotificationChannel` (union IN_APP/EMAIL/SMS), `NotificationListParams` (unreadOnly/page/size), `NotificationUnreadCount` (`{count}`); api: `api/notifications.ts` по образцу acts.ts W6-2 — `listNotifications(params?)` → `PageEnvelope<NotificationView>`, `getUnreadCount()` → `{count}`, `markNotificationRead(id)` → 204 (void), `markAllNotificationsRead()` → 204 (void); экспорт index.ts (функции + типы). Фикстуры с живого стенда с provenance (стенд `--fresh`, пролог ЖЦ до REJECTED для пачки событий — как W6-2): notifications-200 (список с живыми уведомлениями, read и unread), notifications-unread-count-200, notifications-empty-200 (свежий пользователь без событий), notifications-read-204 (пустое тело). Юнит-тесты по фикстурам (envelope/поля/204/параметры query) — TDD red→green. http.ts/problem.ts/token.ts не трогать.
- **W7-2 Колокольчик.** Компонент `NotificationBell` (components/, использует `useAuth` косвенно через AppLayout — пропсов с токеном не нужно: http.ts берёт токен из token.ts) интегрирован в Header AppLayout (единственная правка общих файлов): Badge+Button → Popover (trigger click) со списком (механика §3 «UI-решения»): шапка «Уведомления»+«Прочитать все», элементы (title/body/время, unread-выделение), клик → read + переход `/work-orders/:id` (entityId до точки; entityType≠work_order — только read, без перехода), пустое состояние «Уведомлений нет», «Обновить»; polling 30с (fake-timers в тестах) + refetch-on-focus count; silent-fail фоновых ошибок, showProblem на действиях. Тесты (TDD red→green): рендер bell, badge-цифра, открытие → список по фикстурам, «Прочитать все» disabled при 0 / вызывает api, клик по unread → read+navigate, entityType≠work_order — без navigate, polling-таймер тикает count, ошибка действия → showProblem. web-счётчики: +N тестов, lint/typecheck/build. Live DOM (стенд `--fresh` + пролог ЖЦ): badge у техника/cm после assign, Popover-список, «Прочитать все» → badge исчез, переход в карточку по клику.
- **W7-3 Приёмка + доки.** Стенд с нуля; регресс чек-листов W7-1…W7-2 на одном стенде **без правок кода** (дефекты — отдельные issues); **обязательная фаза по e2e-flow.md: полный `dom-regression.sh` (21 тест, включая фото-путь `postPhotoMultipart`)**; ролевые проверки (колокольчик у 3+ ролей: диспетчер/техник/cm/директор — свои уведомления по матрице, чужое read → 403 недостижимо из UI — defense in depth); сквозной демо-сценарий на чистом томе: диспетчер assign → у колокольчика техника badge → Popover → переход в карточку → полный ЖЦ → reject директором → у диспетчера/cm «Наряд отклонён» → «Прочитать все»; `smoke.sh --quick` + полный smoke + CI main; доки: TASK-CONTEXT (§2/§6/§7), README, web/README (демо-сценарий W7), журнал §8; **процедура прогона — рансбук [`web-w7-regression.md`](web-w7-regression.md)** (создаётся этим же шагом по образцу web-w6-regression.md).

## 6. Definition of Done W7

1. Все issues #240–#243 закрыты мерджами, пайплайн main зелёный (или §7.3 задокументирован).
2. На стенде с чистого тома (`stand.sh up --fresh`) воспроизводится сквозной сценарий §5 (W7-3): событие наряда → badge → список → переход → «Прочитать все» → badge 0.
3. Полный `dom-regression.sh` (21 тест) зелёный на финальном main; `smoke.sh --quick` и полный smoke зелёные.
4. Контракт/бэк не изменены ни в одном шаге; core-счётчики 507/507 не изменились; web-счётчики выросли на тесты W7.
5. Документация актуализирована: TASK-CONTEXT, README, web/README (демо-сценарий W7), журнал §8 заполнен; system-design — только при отклонениях (не планируются).

## 7. Риски и заметки

- **Шторм тостов от polling:** ошибки фоновых опросов молчат (решение §3); видимые ошибки — только на явных действиях пользователя. Проверить, что silent-fail не глотает 401 — глобальный logout-интерцептор срабатывает независимо (W1-2/W1-3).
- **entityId SLA-событий — составной** (`"<uuid>.<timerKind>"`): переход — всегда первая часть; юнит-тест на парсинг обязателен (W7-2).
- **Уведомления только про наряды** (матрица `NotificationRule`): переход по entity реализуем для `work_order`; неизвестный entityType/пустой entityId — элемент без перехода (не падать).
- **Дедупликация бэка** (`recipient+eventType+entityId`): повторное событие того же типа по тому же наряду не создаёт дубликат — badge-счётчик согласован со списком, но не гоняется в тестах (бэковое поведение).
- **SLA-бречи на свежом томе не дождать** (~50 мин поллер): сценарии W7 не зависят от sla_breached-уведомлений; cover типами wo.assigned/rejected/accepted/closed (полог ЖЦ).
- **Popover и F5:** список/состояние в памяти — после ре-логина по returnTo-политике пользователь возвращается на свой маршрут, колокольчик стартует заново (count-запрос при mount).
- **Токен в памяти ⇒ F5 = ре-логин:** как W2–W6; программная навигация вместо goto.
- **Гигиена CI:** rebase перед PR; pr-guard — формат заголовка `type(scope): W7-<N> … (#N)`, closing keyword, target main, свежесть; квота Actions исчерпана (сброс 2026-12-07) — PR идут по исключению §7.3 (локальная верификация + ack владельца).

## 8. Журнал выполнения

| Шаг | Issue | Ветка | PR | Статус |
|---|---|---|---|---|
| W7-0 | #240 | `docs/w7-0-plan` | [#244](https://github.com/truebadoor/storeops/pull/244) | выполнен — смержен (squash `3762443`) — мастер-план итерации W7 (этот документ) + указатели в TASK-CONTEXT/README; issues #240–#243 заведены; b2b-изменений нет |
| W7-1 | #241 | `feat/w7-1-notifications-contract` | [#246](https://github.com/truebadoor/storeops/pull/246) | выполнен — смержен (squash `2dbd299`) — контракт-слой notifications: types (`NotificationView`/`NotificationChannel`/`NotificationListParams`/`NotificationUnreadCount`) + `api/notifications.ts` (`listNotifications` c omitEmptyQuery / `getUnreadCount` / `markNotificationRead` / `markAllNotificationsRead`) + экспорт index.ts; **4 фикстуры с живого стенда** (stand --fresh + пролог ЖЦ до REJECTED, ~2 c poller'а): notifications-200 (смешанный: rejected unread + assigned read), notifications-unread-count-200 ({count:1}), notifications-empty-200 (cm-climat), notifications-read-403 (чужое) + notifications-read-204 (null — 204 без тела) + provenance + «Наблюдения W7»; тесты 8 (путь/параметры/envelope/поля/204/403) — TDD red→green (порядок ответа бэка не специфицирован — ассерты порядконезависимые); **НАХОДКА: расхождение openapi ↔ бэк — `isRead` (контракт, required) vs фактический `readAt` (у непрочитанных ключ отсутствует) → issue #245 (openapi приводится к факту отдельным PR); тип W7-1 описывает факт** (`readAt?: string|null`, непрочитанность = null), план §3 поправлен этим же PR; Прогон: vitest **443 passed** (+8), lint/typecheck/build OK; стенд снят |
| W7-2 | #242 | `feat/w7-2-notification-bell` | [#248](https://github.com/truebadoor/storeops/pull/248) | выполнен — смержен (squash `aebc139`) — `NotificationBell` (components/): Badge (count>0 цифра, 0 скрыт AntD) на кнопке с BellOutlined в Header AppLayout **для всех ролей** (дифф AppLayout: 2 строки — импорт + `<NotificationBell />` перед тегами ролей); polling 30с unread-count с visibility-guard (#83) + silent-ошибки (шторм тостов исключён); Popover (клик): шапка «Уведомления» + «Обновить» + «Прочитать все» (disabled при 0; POST read-all → badge скрыт + refetch списка), список 20 (непрочитанные — фон + жирный title + тег «Новое», словарь eventType→тег/цвет с fallback), клик по элементу: непрочитанное → mark-read (оптимистично count-1, 403 → showProblem) + переход по entity (entityType=work_order, SLA-entityId «<id>.<timerKind>» → до точки; прочтённое — переход без read; ошибки read не мешают переходу); пустое «Уведомлений нет»; перечитывание списка при каждом открытии Popover. TDD: **13 тестов** (badge 0/1, polling fake-timers ×2, silent, список/«Новое», пустое, переоткрытие, read-all disabled/поток, клик unread→read+navigate, клик read→navigate без read, 403→showProblem+navigate, AppLayout-интеграция) — **грабли: fake-timers ломают RTL waitFor/AntD-анимации → `shouldAdvanceTime: true`; кастомный adapter обязан возвращать Promise (sync-объект = fetch'и не резолвились, тесты «проходили вакуумно»); badge при 0 — AntD прячет через data-show=false (sup остаётся в DOM)**; web **456 passed** (+13), lint/typecheck/build OK; live DOM (стенд --fresh + 2 assign, poller ~2 c): badge «2» → Popover 2 элемента «Новое» → клик → **карточка /work-orders/:id + badge 1** → «Прочитать все» → **badge исчез**, «Новое» 0; стенд снят |
| W7-3 | #243 | `docs/w7-3-acceptance` | — | выполнен — регресс-приёмка W7 по рансбуку [`web-w7-regression.md`](web-w7-regression.md) (создан этим шагом) на финальном main `aebc139` без правок кода: Ф0 локальные чеки (web **456 passed**, lint/typecheck/build; core **507/507**; validate-openapi 63/61; stand.test 12/12); Ф1 ролевые проверки (матрица доставки: tech 1 assigned / cm 2 assigned+rejected / **dispatcher 0** / director 0+«Уведомлений нет»+disabled; техник: клик «Новое» → **карточка WO-2026-000006** + badge скрыт; менеджер: badge 2 → «Прочитать все» → скрыт, «Новое» 0); Ф2 сквозной демо на чистом томе (полный ЖЦ до CLOSED; tech: badge 2 «Назначен наряд»+«Наряд принят» → read-all → скрыт; директор пусто); Ф3 полный smoke **23 шага SMOKE OK** (шаг 23 — бэк-контроль доставки); Ф4 полный dom-regression **21/21** (обязательная фаза); **продукт-находка → issue #249**: сид-диспетчер/директора с `network_id=NULL` не матчатся правилами «DISPATCHER/DIRECTOR **сети**» (точный network_id) → rejected/closed/sla_breached на свежом томе не доставляются никому кроме менеджера (решение владельца: сид vs правило vs принять); 3 отклонения = уточнения ожиданий (рансбук Ф2 поправлен: EVT_ACCEPTED → technician); отчёт [`sessions/session-2026-11-22-w7-3/README.md`](../sessions/session-2026-11-22-w7-3/README.md); доки: TASK-CONTEXT (§2 п.35, §6, §7), README, web/README (демо-сценарий W7) |

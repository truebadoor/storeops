# storeops web

SPA-кабинеты платформы storeops (инциденты, ППР, телеметрия, обслуживание подрядчиками).
Каркас — W1-1, HTTP-слой с разбором ошибок API — W1-2, аутентификация — W1-3,
layout кабинетов с меню по ролям — W1-4, nginx-раздача в compose — W1-5; итерация W1
завершена приёмкой W1-6. План и журнал —
[`docs/plans/web-w1-plan.md`](../docs/plans/web-w1-plan.md), архитектура — [`docs/system-design.md`](../docs/system-design.md).

## Стек

Vite + React 19 + TypeScript (strict) + Ant Design 5 (locale ru-RU) + react-router + axios;
тесты — vitest, качество — ESLint + Prettier.

## Требования

- **Node 22 LTS** (зафиксирован в `.nvmrc` и `engines`). Проверить: `node -v`.
- Живой бэк для dev-режима: стек из `deploy/` на `http://localhost:8080`
  (`docker compose -f deploy/docker-compose.yml up -d`; сид-пользователи и пароль — в плане W1).
- Для **изолированного стенда задачи** (чистый том, свободные порты, свой compose-проект —
  несколько стендов могут жить параллельно): `bash scripts/stand.sh up --fresh` → URL в выводе
  и `deploy/.env.stand`; снять — `bash scripts/stand.sh down` (подробнее — §6.1 workflow).

Пилотная раздача без Node на хосте — **nginx в compose (W1-5)**:
`docker compose -f deploy/docker-compose.yml up -d --build` → http://localhost:8081
(статика из `web/Dockerfile`, reverse-proxy `/api`,`/auth`,`/photos` → core —
`deploy/nginx/default.conf`). На пилотной ВМ — `WEB_EXPOSE=0.0.0.0:80:80` в `deploy/.env`.

## Quickstart

```bash
cd web
npm ci
npm run dev
```

Открыть http://localhost:5173 — без сессии `RouteGuard` переведёт на `/login`.
Вход — под любым сид-пользователем (пароль демо-сида — в плане W1); после входа —
layout кабинета с меню по ролям (`src/app/menu.ts`): `dispatcher`/`ophead`/`manager-alpha`
→ «Диспетчерская», `tech-*` → «Мои наряды», `director-*` → «Мой магазин», `cm-*` →
«Подрядчик», `admin` → «Администрирование». Кабинеты в W1 — заглушки (наполнение — W2–W8).

Dev-сервер проксирует на `http://localhost:8080` пути контракта API:
`/api`, `/auth`, `/photos` (пути идут от корня, без `/api`-префикса для `/auth/*`).
Без запущенного бэка UI-каркас работает; API-вызовы через прокси получат 502
от самого прокси (тост «ответ не по контракту»; настоящая network-ветка —
когда HTTP-ответа нет вообще).

## Скрипты

| Скрипт | Что делает |
|---|---|
| `npm run dev` | Dev-сервер Vite с прокси на бэк (:8080) |
| `npm run build` | Прод-сборка в `dist/` |
| `npm run preview` | Локальный просмотр прод-сборки |
| `npm run lint` | ESLint (в т.ч. `eol-last` — перевод строки в конце файла, #144) |
| `npm run typecheck` | `tsc --noEmit` (app + node конфиги) |
| `npm run test` | vitest (single run) |
| `npm run format` | Prettier (запись) |

## Живой DOM-регресс W3 (без браузера)

Браузера в окружении нет, поэтому UI-приёмка выполняется рендером `<App/>` в jsdom с настоящим
axios-адаптером на стенд. Прогон детерминированный: раннер сам поднимает **чистый** стенд,
гоняет набор и снимает его.

```bash
bash scripts/dom-regression.sh    # фазы 1–5 (справочники/договоры/SLA/ППР/роли) + демо
```

Харнесс и правила — [`src/test/liveDom/README.md`](src/test/liveDom/README.md).
В обычном `npm test` живые наборы пропускаются (`VITE_STOREOPS_LIVE` не задан).

## Структура

| Каталог | Назначение |
|---|---|
| `src/api` | HTTP-слой (W1-2) + сессия (W1-3) + контракт-слой нарядов (W2-1): `http.ts` — axios-instance (timeout 30с, Bearer-интерцептор; 401 защищённого запроса → сброс сессии), `token.ts` — хранилище токена в памяти + подписка на принудительный logout, `auth.ts` — `login`/`fetchMe`, `problem.ts` — `ApiError` + разбор RFC 7807 (`toApiError`: problem+json / иной JSON / HTML / network), `workOrders.ts` — list/get/assign/reassign/cancel/close/createIncident, `directories.ts` — сети/магазины/подрядчики/техники/оборудование, `types.ts` — типы из `docs/api/openapi.yaml` 1:1, `fixtures/` — фикстуры ошибок и живых ответов с бэка |
| `src/app` | Роуты, провайдеры, guards, layout (W1-3/W1-4): `AuthProvider` + `useAuth` (статусы anonymous/authenticating/authenticated), `RouteGuard` (редирект на `/login?returnTo=…`), `CabinetRouteGate` (кабинет не своей роли → дефолтный, #53), `menu.ts` — конфиг «роль → кабинеты» (union по ролям, дефолт — первый по приоритету), `AppLayout` (Sider/Header/Content, пустое состояние без кабинетов) |
| `src/pages` | Страницы-экраны: `LoginPage`, `WorkOrdersPage` — список нарядов на `/dispatcher` (W2-2: фильтры/пагинация/URL-sync), `WorkOrderDetailsPage` — карточка `/work-orders/:id` (W2-3: все агрегаты + вложения), `WorkOrderActionsPanel` (W2-4: assign/reassign/cancel/close), `IncidentCreateModal` (W2-5), `CabinetStubPage` — заглушки остальных кабинетов |
| `src/components` | Переиспользуемые UI-компоненты (`notifications.ts` — `showProblem`, тост об ошибке API; `workOrderUiData.ts`/`workOrderUi.tsx` — словари подписей и метки нарядов: статусы/приоритеты/origin/SLA) |
| `src/lib` | Чистые утилиты без React и HTTP |

Любая ошибка из `catch` приводится `toApiError` к `ApiError` с готовым русским
`message`; показ — `showProblem(err)` (AntD notification: заголовок = `status · title`,
тело = `detail` + ошибки валидации списком).

Токен сессии хранится **только в памяти** (`api/token.ts`, module-scope + React-контекст;
ADR-8: stateless JWT до конца TTL, refresh-токенов нет) — F5 = ре-логин, осознанное
поведение; 401 защищённого запроса (истёк TTL/отзыв) → автоматический logout и редирект
на `/login` с возвратом на исходный путь после повторного входа.

## Демо-сценарий W1 (~5 минут)

1. `cd deploy && cp .env.example .env` — задать `PG_PASSWORD`, `JWT_SECRET` →
   `docker compose up -d --build` (поднимутся web :8081 + core :8080 + postgres).
2. Открыть **http://localhost:8081** — без сессии `RouteGuard` переведёт на `/login`.
3. Вход **`dispatcher` / `Demo1234!`** → «Диспетчерская» (заглушка), header:
   «Ирина Смирнова» + тег `DISPATCHER`, кнопка «Выйти».
4. «Выйти» → вход **`director-alfa-001`** → «Мой магазин» (`/store`).
5. «Выйти» → вход **`tech-servis-1`** → «Мои наряды» (`/technician`).
6. Глубокая ссылка + F5 (например `/admin` под админом) → `/login?returnTo=…` →
   после повторного входа возврат на исходный путь.
7. DevTools → Application → Local/Session Storage — пусто: токен только в памяти,
   F5 = ре-логин (осознанное поведение пилота, ADR-8).

Сид-пользователи: `admin`, `dispatcher`, `ophead`, `manager-alpha` (Диспетчерская),
`director-alfa-001` (Химки), `director-alfa-002` (Мытищи), `director-alfa-003` (Тверская)
(Мой магазин), `cm-servis` (Подрядчик), `tech-servis-1` (Мои наряды)
— пароль у всех `Demo1234!` (демо-сид `V200`).

## Демо-сценарий W2 — «конвейер диспетчера» (~5–7 минут)

Выполняется одной непрерывной UI-цепочкой на **свежем сиде** (для чистого тома —
`docker compose -f deploy/docker-compose.yml down -v` перед `up -d --build`).

1. Открыть **http://localhost:8081**, вход **`dispatcher` / `Demo1234!`** → «Диспетчерская»:
   список 5 сид-нарядов (свежий том — без breach-меток, их ставит поллер по протухшим SLA).
2. **«+ Инцидент»** → магазин «Альфа Ритейл — Химки» → оборудование каскадом
   («Морозильный ларь (ALFA-001-RF-01)») → категория «Холодильное оборудование»,
   приоритет «Высокий», описание → «Создать инцидент» → тост
   «Инцидент создан, наряд WO-2026-000006» → авто-переход на карточку
   (NEW, SLA «не заведены» — дедлайны стартуют при назначении).
3. **«Назначить»** → подрядчик «ООО «СервисПро»» → техник каскадом «Алексей Морозов» →
   плановое окно (опционально) → статус ASSIGNED, в карточке появились SLA-дедлайны.
   Этапы техника (подтвердить → выезд → чек-ин → фото → чек-лист → сдача на приёмку) —
   итерация **W4**; полный сквозной прогон ЖЦ есть в `scripts/smoke.sh`.
4. **«Назад к списку»** → новый наряд сверху списка. Открыть **WO-2026-000004**
   (Принят) → **«Закрыть»** (комментарий опционален) → CLOSED; акт остаётся
   «Черновик — на подтверждении».
5. Роли (каждый шаг — «Выйти» → вход другим пользователем): **`ophead`** — просмотр
   списков/карточек, close доступен, assign-модал открывается; **`manager-alpha`** —
   только наряды сети «Альфа Ритейл»; **`tech-servis-1`** — пункта «Диспетчерская» нет,
   прямой URL `/dispatcher` возвращает в кабинет техника.

## Что уже работает в «Диспетчерской» (W2 завершена)

Под `dispatcher` на http://localhost:8081 (регресс-приёмка W2-6 пройдена 2026-11-15,
issues #40–#46 закрыты; рансбук прогона — [`../docs/plans/web-w2-regression.md`](../docs/plans/web-w2-regression.md)):

- **Список нарядов** `/dispatcher`: 8 фильтров + «Только просроченные», серверная
  пагинация 20/50, URL-sync (deep-link и F5 → re-login → возврат в то же состояние),
  кнопка «Обновить» + авто-обновление при возврате на вкладку (#83), SLA-метка breach
  в колонке «Срок решения»; номер — ссылка на карточку.
- **Карточка наряда** `/work-orders/:id`: Descriptions (создатель и решения приёмок —
  именами, #79), SLA-панель трёх таймеров (BREACHED — красным), таймлайн статусов
  с именами инициаторов, визиты (гео, чек-лист), запчасти, приёмки, акт,
  фото-вложения (Bearer→blob). Роут общий — без пункта меню.
- **Действия диспетчера**: Назначить/Переназначить (подрядчик → техник каскадом,
  плановое окно), Отменить (причина обязательна), Закрыть — доступность кнопок по
  статусу наряда; ошибки переходов — человекочитаемый тост из problem+json.
- **«+ Инцидент»**: регистрация с авто-нарядом (магазин → оборудование каскадом,
  категория ≤64, приоритет, описание) → тост с номером → карточка авто-наряда.
- **Ролевой скоупинг**: NETWORK_MANAGER видит только наряды своей сети, словарь
  фильтра «Сеть» — только свою (#86); чужая сеть в фильтре (API) даёт пустой список,
  а не подмену скоупом (#80).
- Проверки через nginx `:8081`; API-скрипты (`scripts/smoke.sh`) — на core `:8080`
  (nginx `/actuator` сознательно не проксирует).

## CI

Job `web` в [`.github/workflows/ci.yml`](../.github/workflows/ci.yml):
`npm ci → lint → typecheck → test → build` (Node 22 из `.nvmrc`, кэш npm).
Запускается при изменениях в `web/**` или самом workflow.
`.gitlab-ci.yml` не затрагивается до решения Q1.

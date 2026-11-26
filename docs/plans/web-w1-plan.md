# План W1 — web/: каркас кабинетов + аутентификация

**Дата:** 2026-11-09
**База:** `docs/sessions/session-2026-11-09/05-next-plan.md` (Блок 1, итерация W1), `docs/system-design.md` v0.4 (стек раздел 5, развёртывание 8.6, ADR-7/8), контракт `docs/api/openapi.yaml`.
**Задачи:** GitHub issues [#2 … #7](https://github.com/truebadoor/storeops/issues?q=is%3Aissue+W1) — W1-1…W1-6, по одной на шаг.
**Формат работы:** каждый шаг выполняется в **отдельной сессии** (можно новой, без истории), по итогам — полная верификация и PR. Этот документ — мастер-план; issue — выжимка шага со ссылкой сюда.

---

## 1. Цель и границы W1

Работающий каркас SPA-кабинетов: scaffold, логин, JWT-сессия в памяти, layout с меню по ролям, раздача через nginx в едином compose.

**Вне границ W1:** бизнес-экраны (W2–W8), refresh-токены, WebSocket-уведомления, Playwright-e2e, нативный мобайл.

## 2. Общие требования к исполнителю (обязательны для каждой задачи W1-N)

Ниже — применение **проектного flow** ([`docs/development-workflow.md`](../development-workflow.md), обязателен для всей разработки в проекте) к задачам W1; W1-специфика — ветка `feat/w1-<N>-<slug>` и шаговая структура.

1. **Старт сессии:** прочитать `AGENTS.md`, этот план (целиком раздел 2 + спецификацию своего шага), свой issue. Правила репозитория (нейминг, WorkOrder, РФ-контекст — не аксиома) — в силе.
2. **Git-флоу:**
   - ветка `feat/w1-<N>-<slug>` от актуального `main` (перед началом `git pull --rebase origin main`);
   - коммиты — conventional commits (`feat(web): …`, `chore(web): …`, `test(web): …`), атомарные;
   - по итогам — **PR в `main`**: заголовок `type(scope): W1-<N> <суть> (#<issue>)` — например `feat(web): W1-2 HTTP-клиент + разбор RFC 7807 (#3)`. Заголовок PR становится заголовком **единственного коммита задачи в main**; в описании PR — «Closes #<issue>», что сделано, как верифицировано (команды + краткий вывод), скриншоты для UI-изменений;
   - при отставании ветки — **rebase** на `main`; контролирует CI: job `pr-guard` краснеет, если ветка отстаёт от main или заголовок PR не соответствует формату (см. §7);
   - мердж — только **«Squash and merge»** (остальные методы отключены в настройках репозитория): одна задача = один коммит в main, детальная история атомарных коммитов остаётся в PR. Суффикс `(#N)` в сообщениях коммитов ветки — опционально (при наличии попадает в тело squash-коммита);
   - **мердж только после** (а) ревью владельца репозитория — пока репозиторий в одном аккаунте GitHub не позволяет апрувить собственный PR, поэтому approve = ручная проверка PR перед Merge (при появлении второго ревьюера включим required approval) — и (б) зелёного пайплайна GitHub Actions (включая job `web`).
3. **Один шаг = один PR = один issue.** Посторонние изменения (бэк-код, миграции БД, `openapi.yaml`) в PR шага не допускаются. Обнаружен дефект бэка/контракта — завести отдельный issue, в своём PR не чинить.
4. **Верификация:** чек-лист шага прогоняется полностью; незачёркнутый пункт = задача не готова. Результаты фиксируются в PR. Живой бэк для ручных проверок: `docker compose -f deploy/docker-compose.yml up -d` (все сид-пользователи, пароль `Demo1234!`).
5. **Контракт API (`docs/api/openapi.yaml`) не менять** — он зафиксирован до параллельной разработки фронт/бэк.
6. **Код:** TypeScript strict; ESLint без ошибок; UI — компоненты Ant Design (без кастомного CSS там, где есть компонент); весь HTTP — только в `src/api`; токен **только в памяти** (решение пилота — ADR-8: stateless JWT до конца TTL, refresh-токенов нет).
7. **Секреты** в код/коммиты не попадают (демо-пароль `Demo1234!` — только в документации/чек-листах).
8. По завершении шага — обновить строку своего шага в разделе 8 «Журнал выполнения» этого документа (ветка/PR/статус) тем же PR.

## 3. Стек и соглашения (фиксируются в W1-1, далее не меняются без отдельного решения)

| Слой | Выбор |
|---|---|
| Сборка/dev | Vite, Node 22 LTS (`.nvmrc`, `engines`) |
| UI | React 18+ (актуальная stable), Ant Design 5, locale ru-RU |
| Роутинг | react-router |
| HTTP | axios; единый instance в `src/api/http.ts` |
| Тесты | vitest (юнит-уровень фронта) |
| Качество | ESLint + typescript-eslint + Prettier, `typecheck` отдельным скриптом |
| Каталоги | `src/api` (HTTP+типы), `src/app` (роуты/провайдеры/guards/меню-конфиг), `src/pages`, `src/components`, `src/lib` |
| Dev-прокси | `/api`, `/auth`, `/photos` → `http://localhost:8080` |
| Токен | в памяти (module-scope + React context); reload = ре-логин — осознанно |

Ключевые факты контракта (детали — в openapi.yaml): `POST /auth/login {username,password}` → `{token, user: CurrentUserView}`; `GET /api/me` → `CurrentUserView` (`id, username, fullName, roles[], networkId?, storeId?, contractorId?`); все ошибки — RFC 7807 problem+json; путы идут от корня (без `/api`-префикса для `/auth/*`).

## 4. Схема шагов

| Шаг | Issue | Результат | Зависимости | Оценка |
|---|---|---|---|---|
| W1-1 | #2 | Каркас web/ + CI-джоба | — | 0,5 д |
| W1-2 | #3 | HTTP-клиент + problem+json + тосты | W1-1 | 0,5 д |
| W1-3 | #4 | Логин, JWT в памяти, guard | W1-2 | 1 д |
| W1-4 | #5 | Layout + меню по ролям + заглушки кабинетов | W1-3 | 1 д |
| W1-5 | #6 | nginx в compose, сквозной запуск | W1-4 | 0,5 д |
| W1-6 | #7 | Регресс-приёмка + документация | W1-5 | 0,5 д |

Шаги строго последовательные: следующий стартует после мерджа предыдущего.

## 5. Спецификации шагов

Полные спецификации (цель / состав работ / чек-лист верификации / вне границ) содержатся в issues #2–#7 и считаются эталоном; краткая выжимка:

- **W1-1 Каркас + CI.** Vite+React+TS+AntD scaffold, линт/формат/vitest, dev-прокси, структура каталогов, README, job `web` в GitHub Actions. Верификация: чистая установка → lint/typecheck/test/build зелёные; dev-сервер рендерит заглушку; CI зелёный.
- **W1-2 HTTP + RFC 7807.** axios-instance, парсер problem+json → `ApiError`, глобальный тост `showProblem`, типы из openapi. Верификация: юнит-тесты на фикстуре, снятой с живого бэка (401 на `/api/me` без токена); network-error ветка.
- **W1-3 Аутентификация.** `/login`, `AuthProvider`, токен в памяти, Bearer/401-интерцепторы, `RouteGuard` c returnTo. Верификация: логин/неверный пароль/пустой localStorage/F5/редиректы/logout — против живого стека.
- **W1-4 Layout + меню по ролям.** AntD Layout, конфиг «роль → кабинет» (union по ролям), заглушки 5 кабинетов, пустое состояние. Верификация: 7 сид-ролей → правильные меню (таблица в issue #5).
- **W1-5 nginx + compose.** multi-stage `web/Dockerfile` (node build → nginx), `deploy/nginx/default.conf` (proxy `/api`,`/auth`,`/photos` → core; SPA fallback; gzip; кэш assets), сервис `web` на `8081:80`. Верификация: compose up → логин через nginx, deep-link F5, `smoke.sh --quick` зелёный.
- **W1-6 Приёмка + доки.** Регресс всех чек-листов на финальном main, актуализация README/TASK-CONTEXT (и system-design — только при отклонениях), демо-сценарий в web/README.

## 6. Definition of Done W1 (по итогам W1-6)

1. Все issues #2–#7 закрыты мерджами, пайплайн main зелёный.
2. `docker compose -f deploy/docker-compose.yml up -d --build` поднимает web+core+postgres; на `http://localhost:8081` логин под любой сид-ролью, меню соответствует ролям, logout/ре-логин работают.
3. Бэкенд не изменён (джоба тестов CI на main зелёная, `smoke.sh --quick` проходит).
4. Документация актуализирована (README корня, web/README, TASK-CONTEXT §6).

## 7. Риски и заметки

- **Порт 8081** для web на dev-машине (8080 занят core; `smoke.sh` завязан на core:8080 и не меняется). На пилотной ВМ — `80:80` по 8.6.
- **React 19 vs 18:** брать актуальную stable на момент W1-1 и фиксировать в lock-файле; AntD 5 совместим с обеими.
- **GitLab CI** не трогаем до решения Q1; web-джоба только в GitHub Actions.
- **Принуждение флоу (состояние на 2026-11-09):**
  - ✅ Включено: метод мерджа — **только Squash and merge** (merge commit и rebase merge отключены в настройках репозитория); заголовок squash-коммита = заголовок PR (`squash_merge_commit_title=PR_TITLE`), тело — список сообщений коммитов.
  - ❌ Недоступно на GitHub Free (приватный репозиторий): branch protection — обязательные чеки на кнопке мерджа, linear history, запрет force-push, require PR. При переходе на GitHub Pro применить: required checks `Unit + integration + E2E tests` + `Verify Docker image builds` (+ `web` после W1-1), strict, linear history, enforce_admins, required PR (approval 0 — self-approve в GitHub невозможен; поднять до 1 при появлении второго аккаунта-ревьюера).
  - 🔧 Компенсация на Free: job **`pr-guard`** в CI — проверяет формат заголовка PR (`type(scope): …` + обязательный суффикс `(#N)` для **всех** PR, см. `docs/development-workflow.md`) и что ветка не отстаёт от main; красный чек = мерджать нельзя по плану (но кнопка технически не блокируется). После W1-1 добавить проверку job `web` в этот же guard при необходимости.
- `client_max_body_size 25m` в nginx — под фото работ (загрузка визитов); значение согласовать с лимитом бэка, если он меньше.

## 8. Журнал выполнения

| Шаг | Issue | Ветка | PR | Статус |
|---|---|---|---|---|
| W1-1 | #2 | `feat/w1-1-web-scaffold` | [#18](https://github.com/truebadoor/storeops/pull/18) | **выполнен** — squash `26c8be2`, CI 5/5 (вкл. job `web`) |
| W1-2 | #3 | `feat/w1-2-http-client` | [#21](https://github.com/truebadoor/storeops/pull/21) | **выполнен** — squash `76a6bf5`, CI 5/5 |
| W1-3 | #4 | `feat/w1-3-auth` | [#24](https://github.com/truebadoor/storeops/pull/24) | **выполнен** — squash `5352af6`, CI 5/5 |
| W1-4 | #5 | `feat/w1-4-layout` | [#27](https://github.com/truebadoor/storeops/pull/27) | **выполнен** — squash `2de048e`, CI 5/5 |
| W1-5 | #6 | `feat/w1-5-nginx-compose` | [#30](https://github.com/truebadoor/storeops/pull/30) | **выполнен** — squash `137fd62`, CI 5/5 |
| W1-6 | #7 | `feat/w1-6-acceptance` | [#33](https://github.com/truebadoor/storeops/pull/33) | **выполнен** — squash `0cf2a78`, CI 5/5. **Итерация W1 завершена** (issues #2–#7 закрыты) |

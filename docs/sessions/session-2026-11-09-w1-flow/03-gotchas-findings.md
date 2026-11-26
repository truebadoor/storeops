# 03. Грабли и находки сессии

## 1. gh CLI: отключение методов мерджа — не флагами, а REST PATCH

- В установленной версии `gh repo edit` **нет** флагов `--disable-merge-commit` / `--disable-rebase-merge` (только `--enable-*`).
- Правильный путь: `gh api -X PATCH /repos/{owner}/{repo}` с JSON-телом.
- **Ловушка имён:** поля называются `allow_merge_commit` / `allow_rebase_merge` / `allow_squash_merge` — попытка `merge_commit_allowed` молча игнорируется, ответ возвращает null/старые значения. Проверяйте после PATCH отдельным GET.
- Заодно через тот же PATCH выставляются `squash_merge_commit_title=PR_TITLE` и `squash_merge_commit_message=COMMIT_MESSAGES`.

## 2. GitHub Free: branch protection недоступен на приватных репозиториях

- `PUT /repos/.../branches/main/protection` и даже GET → `403 Upgrade to GitHub Pro or make this repository public`.
- Косвенная опасность: цепочка `cmd1 && cmd2` оборвалась на первой же ошибке, а `echo "--- applied"` стоял **отдельной командой** после heredoc — «успешный» вывод не означал выполнение PUT. Вывод: не разделять команду-применение и подтверждение; всегда верифицировать отдельным запросом.
- Компенсация — CI guard (см. 02-decisions D-С3).

## 3. Флейк-тест: SlaSchedulerProxyPathIntegrationTest (issue #9)

- Симптом: `expected: BREACHED but was: ACTIVE` в `schedulerProxyPath_breachAndEscalate_arePersisted`, ровно один раз на CI (13:49), при ветке = main + README-комментарий.
- Доказательство флейка: тот же код зелёный на main за 7 минут до (`42627797523`); `gh run rerun --failed` → pass.
- Контекст: параллельная сессия незадолго до этого чинила «CI time bomb» в JWT-валидации (`8a0d13a`, ClockPort) — похоже, в проекте есть ещё время-зависимые тесты.
- Направление фикса: детерминированное ожидание перехода (awaitility/poll) или управляемые часы в тесте. Не блокирует W1.

## 4. Параллельные сессии: коллизии пуша и общей памяти

- Пуш плана W1 был отклонён: remote main ушёл вперёд (параллельная сессия запушила JWT-фикс + диаграммы). Лечение — `fetch` + `rebase` (прошло без конфликтов, правки в разных местах TASK-CONTEXT).
- Общая память агентов: файл памяти редактировался параллельной сессией между Read и Edit → «File has been modified». Лечение — перечитать перед правкой, вносить правки в актуальную версию.
- Вывод: перед любым push — `git pull --rebase`; в busy-периоды ожидать конфликтов разделяемых файлов.

## 5. `deploy/.env` удалён — compose-команды падают, контейнеры живут

- После сессии реализации на диске остался только `.env.example`; `docker compose ps/up/down` в `deploy/` падают на интерполяции `JWT_SECRET` ещё до обращения к Docker.
- Уже запущенные контейнеры не затронуты; остановить без `.env`: `docker stop storeops-core-1 storeops-postgres-1`.
- Восстановление: `cp .env.example .env` + свежий `JWT_SECRET`. **W1-исполнителям**: стек нужен для ручных проверок — поднять `.env` до старта.

## 6. pr-guard: тонкости GitHub Actions

- `on.pull_request` без `types` не включает `edited` — правка заголовка не перезапускает проверку (обход guard переименованием). Исправлено: `types: [opened, synchronize, reopened, edited]`.
- Freshness-проверка работает через compare API (`/compare/main...{head_ref}` → `behind_by`) стандартным `GH_TOKEN: ${{ github.token }}` — отдельные права не нужны.
- Guard падает быстро (4с) — не мешает параллельным тяжёлым джобам.

## 7. Мелочи, которые сэкономят время исполнителям W1

- Порт 8080 на хосте занят core — web-контейнер в W1-5 сажаем на `8081:80` (на пилотной ВМ — `80:80` по 8.6).
- Контракт API идёт **от корня**: `/auth/login`, `/api/me` — без общего `/api`-префикса; vite-прокси и nginx должны проксировать `/api`, `/auth`, `/photos` по отдельности.
- Сквош-мердж переписывает хэши коммитов ветки — не пугаться расхождения хэшей PR ↔ main; тексты сообщений сохраняются.

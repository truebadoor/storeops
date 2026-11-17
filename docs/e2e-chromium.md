# Браузерная верификация: исследование и план e2e-smoke в Chromium

**Дата:** 2026-11-17
**Статус:** исследование выполнено, Chromium в окружении рабочий; e2e-smoke реализован (issue #161).
**Контекст:** W1–W3 проверялись DOM-прогоном в jsdom (браузера «не было»). Проверка показала, что браузер есть; документ фиксирует факты, варианты и решение.

---

## 1. Что проверено (факты, 2026-11-17)

| Компонент | Состояние |
|---|---|
| **Окружение актуальных прогонов** (агент W4-5, e2e-smoke 2026-11-17/18) | **Windows-хост** (не WSL): Git Bash `MINGW64_NT-10.0-18363`, Windows Node 24.21.0 (engines ≥22.12), Docker Desktop (контейнеры стенда), кеш playwright `%LOCALAPPDATA%\ms-playwright`; браузер запускается как Windows-процесс `chrome.exe`, стенд доступен по `127.0.0.1`. WSL-пути в строках ниже (`/home/dev/…`, `/mnt/c/…`) — контекст исторического исследования #161 |
| ОС (контекст исследования #161) | Ubuntu 20.04 (WSL2), ядро `5.10.16.3-microsoft-standard-WSL2` |
| Chromium | Windows-кеш: `%LOCALAPPDATA%\ms-playwright\chromium-1243\chrome-win64\chrome.exe` — **Chromium 153.0.8010.12** (`VersionInfo.ProductVersion`; проверено 2026-11-17, #184), есть `INSTALLATION_COMPLETE` |
| headless shell | `chromium_headless_shell-1243` рядом — установлен; на WSL2-ядре 5.10 падал SIGSEGV при старте (исторический факт #161 — обход `channel: 'chromium'`) |
| Версия кеша плавает | сборка/версия меняются при обновлениях playwright — `channel: 'chromium'` резолвит установленную динамически, путь в скриптах не хардкодится; сверять на месте (история: было `chromium-1194`/141.0.7390.37, стало `chromium-1243`/153.0.8010.12 — #184; прогон W4-5 использовал Windows-кеш через `executablePath`) |
| Playwright | `playwright-core@1.56.1` в npx-кеше (`/home/dev/.npm/_npx/d537ee5ee2a13f03/node_modules/playwright-core`) |
| ffmpeg | `~/.cache/ms-playwright/ffmpeg-1011` (для видео) |
| Windows-браузеры | `/mnt/c/Program Files/Google/Chrome/Application/chrome.exe`, `/mnt/c/Program Files (x86)/Microsoft/Edge/Application/msedge.exe` |
| Сеть | `registry.npmjs.org` 200; `cdn.playwright.dev` отвечает (307/400 на корень); `mcr.microsoft.com/playwright` доступен |

### 1.1 Единственная поломка и обход

`chromium.launch({ headless: true })` по умолчанию берёт `headless_shell` и падает:

```text
browserType.launch: Target page, context or browser has been closed
  <process did exit: exitCode=null, signal=SIGSEGV>
```

Полный бинарь (новый headless) работает:

```js
chromium.launch({ channel: 'chromium', headless: true, args: ['--no-sandbox'] });
```

Проверка: `data:`-страница → текст и UA `HeadlessChrome/141.0.0.0`, скриншот 1280×900. Диагностические строки `Failed to connect to the bus` (dbus) безвредны.

### 1.2 Проверка на живом стеке

Стенд `stand.sh up --fresh`, реальный Chromium:

- `goto http://127.0.0.1:<WEB>/dispatcher/networks` → редирект на `/login?returnTo=…`;
- логин через форму (`admin` / демо-пароль) → `/dispatcher/networks`;
- `waitForSelector('text=NET-ALPHA')` → таблица `NET-ALPHA / Бета Март / Гамма Маркет` (4 строки с учётом «измерительной» строки AntD);
- скриншот `1440×1016` сохранён.

Вывод: **браузерная (e2e) верификация возможна уже сейчас**, установка не требуется.

---

## 2. Варианты обеспечения браузера

### A. Минимум: закрепить существующее (рекомендуется)

- `web/package.json`: devDependency **`playwright-core@1.56.1`** (не `playwright` — браузеры уже стоят, `core` не тянет postinstall-загрузку);
- запуск всегда с `channel: 'chromium'` (обход `headless_shell`);
- `npm run e2e` + smoke-набор;
- CI: `npx playwright install --with-deps chromium` (на раннерах Ubuntu 22/24 свежее ядро; `channel: 'chromium'` безопаснее).

Плюсы: нулевая установка, воспроизводимо. Минусы: версия браузера привязана к кешу и меняется при обновлениях playwright (см. «Версия кеша плавает»).

### B. Восстановление/офлайн

- `npx playwright install chromium` — скачает актуальную сборку (на момент исследования — 1194; сеть до CDN открыта);
- зеркало: `PLAYWRIGHT_DOWNLOAD_HOST=https://cdn.npmmirror.com/binaries/playwright`;
- контейнер: `mcr.microsoft.com/playwright:v1.56.x-jammy` (mcr доступен) + `connectOverCDP`.

Плюсы: не зависит от хоста. Минусы: тяжелее, время на pull/build.

### C. MCP-вариант (агент с браузером)

```bash
claude mcp add playwright -- npx @playwright/mcp@latest
```

- указать полный бинарь: `--executable-path <путь к chrome из кеша ms-playwright>` (иначе драйвер может взять `headless_shell` и упасть; актуальный путь см. таблицу фактов выше);
- либо подключиться к запущенному браузеру: `--cdp-endpoint http://127.0.0.1:9222`;
- после добавления — перезапуск сессии.

Плюсы: интерактивная работа агента. Минусы: не для CI; внешние browser-сервисы = отправка данных наружу (для внутреннего контура — только свой контейнер).

### D. Fallback: Windows-браузер через WSL interop

`channel: 'msedge'` или `executablePath: '/mnt/c/Program Files/Google/Chrome/Application/chrome.exe'`.

Плюсы: уже установлен. Минусы: медленнее, не нативно headless, зависит от Windows-части.

---

## 3. Решение

1. **Основной регресс остаётся jsdom** (`web/src/test/liveDom`, раннер `bash scripts/dom-regression.sh`, issue #159): быстрее, детерминирован, не требует браузера.
2. **Chromium — ниша дымовых и визуальных проверок:** e2e-smoke (логин, 9 справочников, скриншоты), проверка адаптива/CSS, реальные клики.
3. **Конфигурация:** `playwright-core@1.56.1` + `channel: 'chromium'`.

---

## 4. План e2e-smoke

| Элемент | Содержание |
|---|---|
| Точка входа | `web/e2e/smoke.mjs` (`npm run e2e`), аргумент/переменная `STOREOPS_WEB_URL` (по умолчанию `http://127.0.0.1:8081`) |
| Данные | логин `admin` / демо-пароль; проверка меню и 9 списков (сети/зоны/магазины/оборудование/датчики/подрядчики/договоры/SLA/ППР) |
| Проверки | заголовок кабинета, пункты меню, непустые таблицы, отсутствие ошибок в консоли/навигации |
| Артефакты | скриншоты `web/artifacts/e2e/*.png` (каталог в `.gitignore`) |
| Раннер | `bash scripts/e2e-smoke.sh`: `stand.sh up --fresh` → `npm run e2e` → `stand.sh down` (trap) |
| CI | job `web-e2e` — **follow-up** (нужен стек в раннере: `docker compose` + `npx playwright install --with-deps chromium`); сейчас прогон локальный |
| Устойчивость | явные `waitForSelector` по тексту, `channel: 'chromium'`, `--no-sandbox`, таймауты 15–20 с |

**Definition of done:** `bash scripts/e2e-smoke.sh` с нуля зелёный (2 прогона подряд), скриншоты создаются, `npm test` не меняется, CI зелёный.

---

### 4.1 Реализовано (issue #161)

| Файл | Содержание |
|---|---|
| `web/e2e/smoke.mjs` | логин admin → меню → 9 справочников (ожидаемые строки), 0 ошибок консоли, скриншоты в `web/artifacts/e2e/` |
| `web/package.json` | devDependency **`playwright-core@1.56.1`** (exact, под сборку Chromium 1194) + скрипт `e2e` |
| `scripts/e2e-smoke.sh` | `stand.sh up --fresh` → `npm run e2e` → `stand.sh down` (trap) |
| `web/eslint.config.js` | override для `e2e/**/*.mjs`: node-глобали рантайма + browser-глобали колбэков |
| `web/.gitignore` | `artifacts/` |

Запуск:

```bash
bash scripts/e2e-smoke.sh     # чистый стенд + прогон + снятие
KEEP_STAND=1 bash scripts/e2e-smoke.sh
```

**CI-job `web-e2e` не добавлялся** (вне скоупа #161): требует полного стека в раннере; локальный раннер покрывает ту же проверку.

Фактический прогон (2026-11-17): `Сети 3 · Зоны 3 · Магазины 12 · Оборудование 20 (стр. 1 из 32) · Датчики 16 · Подрядчики 3 · Договоры 5 · SLA 4 · Планы ППР 2` — `E2E OK: 9 страниц`, 0 ошибок консоли.

## 5. Риски и ограничения

- **Флаки реального браузера** (анимации, шрифты, таймауты) — держать smoke минимальным, без мутаций.
- **Версии:** обновление Playwright меняет номер сборки Chromium; `playwright-core` и кеш должны совпадать (иначе `Executable doesn't exist` → `npx playwright install chromium`).
- **CI:** на раннерах нужен `--with-deps` (шрифты/библиотеки); без него Chromium не стартует.
- **Приватность:** внешние browser-сервисы (Browserless/Steel/Browserbase) получают содержимое страниц; для внутреннего контура не использовать.
- **WSL interop** (вариант D) — только как fallback: зависит от Windows-части и медленнее.

---

## 6. Ссылки

- Ранбук регресса W3: [`plans/web-w3-regression.md`](plans/web-w3-regression.md)
- Харнесс jsdom: `web/src/test/liveDom/README.md`
- Flow разработки: [`development-workflow.md`](development-workflow.md)
- Issue e2e-smoke: [#161](https://github.com/truebadoor/storeops/issues/161)

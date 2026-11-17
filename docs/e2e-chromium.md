# Браузерная верификация: исследование и план e2e-smoke в Chromium

**Дата:** 2026-11-17
**Статус:** исследование выполнено, Chromium в окружении рабочий; план e2e-smoke — к реализации (issue отдельно).
**Контекст:** W1–W3 проверялись DOM-прогоном в jsdom (браузера «не было»). Проверка показала, что браузер есть; документ фиксирует факты, варианты и решение.

---

## 1. Что проверено (факты, 2026-11-17)

| Компонент | Состояние |
|---|---|
| ОС | Ubuntu 20.04 (WSL2), ядро `5.10.16.3-microsoft-standard-WSL2` |
| Chromium | `~/.cache/ms-playwright/chromium-1194/chrome-linux/chrome` — **Chromium 141.0.7390.37**, есть `INSTALLATION_COMPLETE` |
| headless shell | `~/.cache/ms-playwright/chromium_headless_shell-1194/…/headless_shell` — установлен, но **падает SIGSEGV** при старте |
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

Плюсы: нулевая установка, воспроизводимо. Минусы: версия браузера привязана к кешу (1194 ↔ Playwright 1.56).

### B. Восстановление/офлайн

- `npx playwright install chromium` — соберёт 1194 (сеть до CDN открыта);
- зеркало: `PLAYWRIGHT_DOWNLOAD_HOST=https://cdn.npmmirror.com/binaries/playwright`;
- контейнер: `mcr.microsoft.com/playwright:v1.56.x-jammy` (mcr доступен) + `connectOverCDP`.

Плюсы: не зависит от хоста. Минусы: тяжелее, время на pull/build.

### C. MCP-вариант (агент с браузером)

```bash
claude mcp add playwright -- npx @playwright/mcp@latest
```

- указать полный бинарь: `--executable-path ~/.cache/ms-playwright/chromium-1194/chrome-linux/chrome` (иначе драйвер может взять `headless_shell` и упасть);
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
| CI | job `web-e2e` по path-фильтру: `npx playwright install --with-deps chromium` + прогон |
| Устойчивость | явные `waitForSelector` по тексту, `channel: 'chromium'`, `--no-sandbox`, таймауты 15–20 с |

**Definition of done:** `bash scripts/e2e-smoke.sh` с нуля зелёный (2 прогона подряд), скриншоты создаются, `npm test` не меняется, CI зелёный.

---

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

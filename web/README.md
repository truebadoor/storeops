# storeops web

SPA-кабинеты платформы storeops (инциденты, ППР, телеметрия, обслуживание подрядчиками).
Каркас — W1-1, HTTP-слой с разбором ошибок API — W1-2; план работ —
[`docs/plans/web-w1-plan.md`](../docs/plans/web-w1-plan.md), архитектура — [`docs/system-design.md`](../docs/system-design.md).

## Стек

Vite + React 19 + TypeScript (strict) + Ant Design 5 (locale ru-RU) + react-router + axios;
тесты — vitest, качество — ESLint + Prettier.

## Требования

- **Node 22 LTS** (зафиксирован в `.nvmrc` и `engines`). Проверить: `node -v`.
- Живой бэк для dev-режима: стек из `deploy/` на `http://localhost:8080`
  (`docker compose -f deploy/docker-compose.yml up -d`; сид-пользователи и пароль — в плане W1).

## Quickstart

```bash
cd web
npm ci
npm run dev
```

Открыть http://localhost:5173 — публичная страница-заглушка.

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
| `npm run lint` | ESLint |
| `npm run typecheck` | `tsc --noEmit` (app + node конфиги) |
| `npm run test` | vitest (single run) |
| `npm run format` | Prettier (запись) |

## Структура

| Каталог | Назначение |
|---|---|
| `src/api` | HTTP-слой (W1-2): `http.ts` — axios-instance (timeout 30с; точка настройки для Bearer-интерцептора W1-3), `problem.ts` — `ApiError` + разбор RFC 7807 (`toApiError`: problem+json / иной JSON / HTML / network), `types.ts` — типы из `docs/api/openapi.yaml` 1:1, `fixtures/` — фикстуры ошибок с живого бэка |
| `src/app` | Роуты, провайдеры, guards, конфиг меню |
| `src/pages` | Страницы-экраны |
| `src/components` | Переиспользуемые UI-компоненты (`notifications.ts` — `showProblem`, тост об ошибке API) |
| `src/lib` | Чистые утилиты без React и HTTP |

Любая ошибка из `catch` приводится `toApiError` к `ApiError` с готовым русским
`message`; показ — `showProblem(err)` (AntD notification: заголовок = `status · title`,
тело = `detail` + ошибки валидации списком).

Токен сессии хранится **только в памяти** (ADR-8: stateless JWT до конца TTL, reload = ре-логин) — W1-3.

## CI

Job `web` в [`.github/workflows/ci.yml`](../.github/workflows/ci.yml):
`npm ci → lint → typecheck → test → build` (Node 22 из `.nvmrc`, кэш npm).
Запускается при изменениях в `web/**` или самом workflow.
`.gitlab-ci.yml` не затрагивается до решения Q1.

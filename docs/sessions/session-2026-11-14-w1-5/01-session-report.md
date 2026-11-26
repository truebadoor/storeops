# 01. Отчёт сессии: W1-5 — nginx в compose

## Входное состояние

- main `4b705f4` (docs-актуализация W1-4, PR #29); issue #6 открыт; рабочее дерево чистое.
- Живой стек поднят (core healthy, postgres healthy); `deploy/.env` на месте.

## Хронология

| # | Действие | Артефакт / коммит |
|---|---|---|
| 1 | Чтение обязательного: AGENTS.md, план W1 (§2 + спецификация W1-5 + §7 про порт 8081 и лимит фото), issue #6, system-design §8.6 | — |
| 2 | Сверка лимитов: бэк `application.yml` — `max-file-size 20MB`, `max-request-size 25MB` → nginx `client_max_body_size 25m` (план §7: «согласовать с лимитом бэка») | — |
| 3 | Ветка `feat/w1-5-nginx-compose` от актуального main | — |
| 4 | `web/Dockerfile` multi-stage (node:22-alpine: манифесты → `npm ci` — кэшируемый слой → build; nginx:1.27-alpine + dist) + `web/.dockerignore` | — |
| 5 | `deploy/nginx/default.conf` — proxy `/api`,`/auth`,`/photos` → `http://core:8080` (без URI, X-Forwarded-*, 25m), `/assets` immutable, SPA fallback, gzip | — |
| 6 | `deploy/docker-compose.yml` — сервис `web`: build `../web`, порт `${WEB_EXPOSE:-0.0.0.0:8081}:80`, `depends_on: core healthy`, mount конфига `:ro`; core/postgres не тронуты (только шапка-комментарий) | — |
| 7 | README корня: deploy-строка в таблице + «Быстрый старт» (web :8081, `smoke.sh` бьёт `core:8080` напрямую) | — |
| 8 | `docker compose up -d --build` → web создан и стартовал, core пересоздан и healthy, postgres не тронут; образ `storeops/web:0.1.0-SNAPSHOT` — 49.1MB | — |
| 9 | Curl-верификация веток nginx: `/` → 200 html; `/dispatcher` → 200 (SPA fallback); `/assets/*.js` → `Cache-Control: public, max-age=31536000, immutable`; `POST /auth/login` → 200 токен; `GET /api/me` → 401 `application/problem+json;charset=UTF-8`; gzip на JS (`content-encoding: gzip`) | — |
| 10 | Браузер E2E через :8081: `/` → guard → `/login`; логин `dispatcher` — `performance.getEntriesByType('resource')` показывает запрос на `http://localhost:8081/auth/login` (не :8080); → `/dispatcher` с меню | — |
| 11 | F5 глубокой ссылки: `/dispatcher` → SPA fallback 200 → guard → `/login?returnTo=%2Fdispatcher` → ре-логин → возврат на `/dispatcher` | — |
| 12 | `./scripts/smoke.sh --quick` → **SMOKE OK** (health + login dispatcher; core не затронут) | — |
| 13 | Строка журнала §8 плана; push | — |
| 14 | PR #30 → CI: **5/5 зелёные** (pr-guard, changes, web 63с, тесты ядра 1м35с, docker-image) | run 43513370151 |
| 15 | Ревью владельца → **squash-мердж `137fd62`**, ветка удалена, **issue #6 закрыт автоматически** | PR #30 |
| 16 | Актуализация документации по итогам сессии | issue #31 → PR #32 |

## Верификация (итог по чек-листу issue #6)

| Пункт | Результат |
|---|---|
| `up -d --build` → web / core / postgres healthy | ✅ web Up (8081→80), core Up (healthy), postgres Up (healthy); `docker image ls`: `storeops/web:0.1.0-SNAPSHOT` 49.1MB |
| http://localhost:8081 → SPA; логин проходит через nginx | ✅ guard → `/login`; вход dispatcher → `/dispatcher`; performance entries: `http://localhost:8081/auth/login` |
| Глубокая ссылка `http://localhost:8081/dispatcher` + F5 → 200, страница открывается | ✅ curl 200 (fallback) + браузер: F5 → guard → ре-логин → возврат на `/dispatcher` |
| `./scripts/smoke.sh --quick` зелёный | ✅ SMOKE OK (health + login; core не затронут) |
| Образ web собрался; пайплайн PR зелёный | ✅ 49.1MB; CI 5/5 |

## Состояние на конец сессии

| Объект | Состояние |
|---|---|
| main | `137fd62` (squash PR #30), CI на main зелёный |
| Стек | Одна команда `docker compose -f deploy/docker-compose.yml up -d --build` поднимает web (:8081) + core (:8080) + postgres |
| Issues | #6 closed (W1-5); #7 open (W1-6 — финальный шаг W1); #31 closed (docs-актуализация) |
| Следующий шаг | **W1-6 (issue #7)** — регресс всех чек-листов W1 на финальном main, актуализация README/TASK-CONTEXT, демо-сценарий в web/README |

## Что осталось за границами (как и задумано)

TLS/certbot, кэш-инвалидация сверх хэшей Vite, прод-выкатка на ВМ (Блок 2), healthcheck сервиса web (в issue не входил), сборка web-образа в CI (вне скоупа; кандидат в отдельный issue).

# Сессия 2026-11-14: W1-5 — nginx в compose: статика web + reverse-proxy

Индекс документов сессии. Входное состояние: main `4b705f4` (docs-актуализация W1-4, PR #29), issue #6 открыт, живой стек поднят (core + postgres). В этой сессии — **исполнение шага W1-5** (issue #6): пилотная раздача SPA — nginx-сервис в docker-compose (статика web + reverse-proxy контрактных путей на core), одна команда поднимает фронт + бэк + БД.

## Сводка одним экраном

| | |
|---|---|
| **Скоуп** | `web/Dockerfile` (multi-stage: node:22-alpine `npm ci`+build → `nginx:1.27-alpine` + dist) + `web/.dockerignore`; `deploy/nginx/default.conf` (proxy `/api`,`/auth`,`/photos` → `core:8080` с X-Forwarded-* и `client_max_body_size 25m`; `/assets` immutable; SPA fallback; gzip); `deploy/docker-compose.yml` — сервис `web` (`${WEB_EXPOSE:-0.0.0.0:8081}:80`, `depends_on core healthy`, конфиг nginx монтируется `:ro`); README (deploy-строка, Быстрый старт, smoke-note). **core/postgres не менялись** |
| **Ключевое решение** | конфиг nginx **монтируется из deploy/**, не запечён в образ — правки прокси без пересборки; `proxy_pass` **без URI** — оригинальный путь передаётся как есть (пути контракта идут от корня) — [02-decisions.md](02-decisions.md) |
| **Верификация** | `up -d --build` → web/core/postgres Up (core/postgres healthy), образ `storeops/web:0.1.0-SNAPSHOT` 49.1MB; curl-ветки: `/` 200, `/dispatcher` 200 (fallback), `/assets` immutable, login 200, `/api/me` 401 problem+json; браузер E2E через :8081 — логин dispatcher (performance entries доказывают запрос на `:8081/auth/login`), F5 deep-link → guard → ре-логин → возврат; `smoke.sh --quick` SMOKE OK |
| **Flow** | issue #6 → ветка `feat/w1-5-nginx-compose` → PR #30 (`feat(deploy): W1-5 … (#6)`) → ревью владельца + зелёный CI → **squash-мердж `137fd62`**; issue #6 закрыт автоматически |
| **Грабли** | proxy_pass с/без URI — тонкость nginx; core пересоздан при `up --build` (наблюдение); gzip не виден на index < 1024B (by design) — [03-gotchas-findings.md](03-gotchas-findings.md) |
| **Репозиторий** | main `137fd62`, CI зелёный; issues: #6 closed, #7 open (W1-6), #31 closed (эта актуализация) |

## Файлы каталога

| Файл | Что внутри |
|---|---|
| [01-session-report.md](01-session-report.md) | Хронология: согласование лимитов, Dockerfile, nginx-conf, compose, верификация веток curl/браузер/smoke |
| [02-decisions.md](02-decisions.md) | Решения: mount конфига, proxy без URI, лимит 25m, WEB_EXPOSE, depends_on, gzip_min_length, CI не тронут |
| [03-gotchas-findings.md](03-gotchas-findings.md) | Грабли: URI в proxy_pass, recreate core, проверка gzip, origin в браузерной E2E |

## Ссылки на постоянные артефакты (не в этом каталоге)

- [`deploy/nginx/default.conf`](../../../../deploy/nginx/default.conf) — конфиг прокси (прокомментирован)
- [`docs/plans/web-w1-plan.md`](../../plans/web-w1-plan.md) — мастер-план W1 (§7 — риски/порты, §8 — журнал)
- [`docs/system-design.md`](../../system-design.md) — раздел 8.6 (single-VM compose)
- [TASK-CONTEXT.md](../../TASK-CONTEXT.md) — контекст задачи, backlog

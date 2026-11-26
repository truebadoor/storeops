# Сессия 2026-11-11: W1-2 — HTTP-клиент axios + разбор RFC 7807 + глобальные уведомления об ошибках

Индекс документов сессии. Входное состояние: main `b5f90ab` (docs-актуализация W1-1 через PR #20), issue #3 открыт, `deploy/.env` отсутствует (удалён после сессии 2026-11-09). В этой сессии — **исполнение шага W1-2** (issue #3): единый HTTP-клиент, типизированные ошибки API по RFC 7807 и тосты `showProblem`, с фикстурами, снятыми с живого бэка.

## Сводка одним экраном

| | |
|---|---|
| **Скоуп** | `web/src/api/`: `http.ts` (axios-instance, timeout 30с), `problem.ts` (`ApiError` + `toApiError` — ветки problem+json / иной JSON / HTML / network / timeout / не-axios), `types.ts` (`RoleName`, `CurrentUserView` из openapi 1:1); `web/src/components/notifications.ts` (`showProblem` на AntD notification); фикстуры 401/400 с живого бэка + 24 юнит-теста |
| **Ключевой факт контракта** | `errors` в problem+json — **массив строк** `"поле: сообщение"` (как в openapi `ProblemDetail`), а не `Record<string,string>` из текста issue #3; отклонение задокументировано в PR Notes |
| **Верификация** | test 24/24, lint, typecheck, build — зелёные; фикстура 401 распарсена тестом с сверкой полей с реальным curl; тосты проверены в браузере (DOM): problem 401, proxy-502 при остановленном бэке, network на мёртвом порту |
| **Flow** | issue #3 → ветка `feat/w1-2-http-client` → PR #21 (`feat(web): W1-2 … (#3)`) → ревью владельца + зелёный CI → **squash-мердж `76a6bf5`**; issue #3 закрыт автоматически |
| **Решения** | `errors: string[]` по фактическому контракту; JSON Content-Type только на методах с телом; адаптер-мок в тестах сам применяет validateStatus; `showProblem` в `src/components` — [02-decisions.md](02-decisions.md) |
| **Грабли** | Vite-прокси на упавший бэк отвечает 502 (не network-ветка); `dom_cua`-клик не доходит до React-обработчиков; том pgdata хранит старый пароль после пересоздания `.env` — [03-gotchas-findings.md](03-gotchas-findings.md) |
| **Репозиторий** | main `76a6bf5`, CI зелёный; issues: #3 closed, #4–#7 open (W1-3…W1-6), #22 closed (эта актуализация) |

## Файлы каталога

| Файл | Что внутри |
|---|---|
| [01-session-report.md](01-session-report.md) | Хронология: восстановление `.env`, снятие фикстур, реализация, верификация тостов в браузере, мердж |
| [02-decisions.md](02-decisions.md) | Решения: shape `errors`, раскладка тоста, место `showProblem`, тестовый адаптер axios, JSON-заголовки |
| [03-gotchas-findings.md](03-gotchas-findings.md) | Грабли: 502 от Vite-прокси, вариативный Content-Type, пароль в существующем томе postgres, клики по React в IAB, prettier-чекс на файлах W1-1 |

## Ссылки на постоянные артефакты (не в этом каталоге)

- [`web/src/api/fixtures/README.md`](../../../../web/src/api/fixtures/README.md) — provenance фикстур 401/400 (curl-команды, наблюдения по контракту)
- [`docs/plans/web-w1-plan.md`](../../plans/web-w1-plan.md) — мастер-план W1 (§3 — соглашения стека, §8 — журнал выполнения)
- [`docs/api/openapi.yaml`](../../api/openapi.yaml) — контракт (ProblemDetail — шапка и components)
- [`docs/development-workflow.md`](../../development-workflow.md) — канонический flow разработки
- [TASK-CONTEXT.md](../../TASK-CONTEXT.md) — контекст задачи, backlog

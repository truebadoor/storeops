# Сессия 2026-11-11→13: W1-3 — аутентификация: логин, JWT в памяти, 401-интерцептор, route guard

Индекс документов сессии. Входное состояние: main `5546629` (docs-актуализация W1-2, PR #23), issue #4 открыт, `deploy/.env` на месте, живой стек поднят. Сессия с паузами (2026-11-11 → 2026-11-13) — **исполнение шага W1-3** (issue #4): полный цикл аутентификации — страница логина, токен только в памяти, Bearer/401-интерцепторы, RouteGuard с returnTo, временный защищённый экран.

## Сводка одним экраном

| | |
|---|---|
| **Скоуп** | `web/src/api/`: `token.ts` (module-scope-хранилище токена + подписка на принудительный logout), `auth.ts` (`login`/`fetchMe`), `http.ts` (+Bearer-интерцептор; 401 защищённого запроса → сброс сессии); `web/src/app/`: `authContext.ts` + `AuthProvider.tsx` (статусы anonymous/authenticating/authenticated), `RouteGuard.tsx` (редирект на /login с returnTo); `web/src/pages/`: `LoginPage.tsx`, `HomePage.tsx` (временный привет-экран); фикстура login-401 с живого бэка; тесты 37/37 (+13) |
| **Ключевые решения** | токен — module-scope store отдельно от React-контекста; редирект по 401 делает RouteGuard (через статус anonymous), а не провайдер; returnTo — только внутренние пути; LoginPage покидается только по `authenticated` — [02-decisions.md](02-decisions.md) |
| **Верификация** | test 37/37, lint, typecheck, build — зелёные; весь чек-лист issue #4 против живого стека (DOM-верификация в браузере): логин dispatcher → «Ирина Смирнова» + DISPATCHER; неверный пароль → тост с detail problem+json, форма заполнена; storage пуст; F5 → /login; deep-link с query → возврат после логина; logout → /login |
| **Найдено живой проверкой** | LoginPage редиректил уже в `authenticating` — форма уезжала посреди запроса и возвращалась пустой; исправлено (редирект только по `authenticated`) |
| **Flow** | issue #4 → ветка `feat/w1-3-auth` → PR #24 (`feat(web): W1-3 … (#4)`) → ревью владельца + зелёный CI → **squash-мердж `5352af6`**; issue #4 закрыт автоматически |
| **Грабли** | stale dev-сервер от прошлой сессии обслуживал БЕЗ прокси (SPA-fallback ел `/api/*`); fresh dev-server делает full-reload при re-optimization deps; IAB-скриншоты: 2 успеха в начале сессии, затем surface timeout (прецедент W1-1 — чёрные кадры) — [03-gotchas-findings.md](03-gotchas-findings.md) |
| **Репозиторий** | main `5352af6`, CI зелёный; issues: #4 closed, #5–#7 open (W1-4…W1-6), #25 closed (эта актуализация) |

## Файлы каталога

| Файл | Что внутри |
|---|---|
| [01-session-report.md](01-session-report.md) | Хронология: фикстура login-401, api-слой, auth-UI, живая верификация с пойманным багом LoginPage, мердж |
| [02-decisions.md](02-decisions.md) | Решения: место хранения токена, механизм logout-по-401, returnTo-политика, статус-машина логина, тестовое окружение |
| [03-gotchas-findings.md](03-gotchas-findings.md) | Грабли: dev-сервер без прокси, full-reload посреди сценария, скриншоты/клики IAB, instance в login-401, rules-of-hooks на renderHook |

## Ссылки на постоянные артефакты (не в этом каталоге)

- [`web/src/api/fixtures/README.md`](../../../../web/src/api/fixtures/README.md) — provenance фикстур (добавлена login-401: 401 контроллерного `@ExceptionHandler`, с `instance`)
- [`docs/plans/web-w1-plan.md`](../../plans/web-w1-plan.md) — мастер-план W1 (§3 — соглашения стека, §8 — журнал выполнения)
- [`docs/api/openapi.yaml`](../../api/openapi.yaml) — контракт (`/auth/login`, `/api/me`, `CurrentUserView`)
- [`docs/development-workflow.md`](../../development-workflow.md) — канонический flow разработки
- [TASK-CONTEXT.md](../../TASK-CONTEXT.md) — контекст задачи, backlog

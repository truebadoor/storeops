# Сессия 2026-11-09 (вечер): план W1 и проектный flow разработки

Индекс документов сессии. Входное состояние: бэк MVP-пилота готов и на GitHub (main `f03edc4`, CI зелёный), стек поднят локально. В этой сессии — **планирование итерации W1 (web/) и введение обязательного flow разработки для всего проекта**; код web/ не писался.

## Сводка одним экраном

| | |
|---|---|
| **Скоуп** | Организационный: план W1 + issues, flow разработки, принуждение на уровне GitHub/CI. Без изменений бэка |
| **План W1** | `docs/plans/web-w1-plan.md`: 6 шагов W1-1…W1-6 = issues [#2–#7](https://github.com/truebadoor/storeops/issues/2), строго последовательно, каждый — отдельной сессией с полным чек-листом верификации и PR |
| **Flow** | `docs/development-workflow.md` (канон) + AGENTS.md: любая задача = issue → ветка → PR (`type(scope): <суть> (#N)`) → ревью + зелёный CI → **Squash and merge** (1 коммит на задачу в main) |
| **Принуждение** | Squash-only — настройки репо (платформенно); job `pr-guard` — формат заголовка + свежесть ветки; branch protection — ❌ недоступен на GitHub Free (payload готов, см. план W1 §7) |
| **Валидация** | pr-guard проверен вживую (PR #8: плохой заголовок → fail 4с; исправленный → pass); PR #11 — первый полный цикл flow: issue → PR → зелёный CI → squash → issue закрыт автоматически |
| **Находки** | Флейк-тест SLA-планировщика → issue [#9](https://github.com/truebadoor/storeops/issues/9); грабли gh API и GitHub Free — [03-gotchas-findings.md](03-gotchas-findings.md) |
| **Репозиторий** | main `3549032` (через PR #11 — первый squash-мердж по flow), дерево чистое; issues: #2–#7 (W1, open), #9 (флейк, open), #10 (flow, closed) |

## Файлы каталога

| Файл | Что внутри |
|---|---|
| [01-session-report.md](01-session-report.md) | Хронология сессии: что сделано, артефакты/коммиты/issues, состояние на конец |
| [02-decisions.md](02-decisions.md) | Решения с обоснованиями: squash-only vs rebase, суффикс `(#N)`, pr-guard, лимиты Free, генерализация flow |
| [03-gotchas-findings.md](03-gotchas-findings.md) | Грабли и находки: gh API имена полей, Free-лимиты, флейк #9, коллизии параллельных сессий, `.env` |

## Ссылки на постоянные артефакты (не в этом каталоге)

- [`docs/plans/web-w1-plan.md`](../../plans/web-w1-plan.md) — мастер-план W1 (шаги, верификация, журнал выполнения)
- [`docs/development-workflow.md`](../../development-workflow.md) — канонический flow разработки
- [`docs/sessions/session-2026-11-09/05-next-plan.md`](../session-2026-11-09/05-next-plan.md) — общая дорожная карта (W1 — её первый блок)
- [TASK-CONTEXT.md](../../TASK-CONTEXT.md) — общий контекст задачи, backlog

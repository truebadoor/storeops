# Отчёт регресс-приёмки W8 «Админ + аудит»

**Дата:** 2026-11-22
**Прогон:** по рансбуку [`docs/plans/web-w8-regression.md`](../plans/web-w8-regression.md) на финальном main `19a6b67` (после мерджа W8-3), **без правок кода**; стенд `stand-07833` (`scripts/stand.sh up --fresh`), UI :34802 / API :23805.
**Вердикт: приёмка пройдена, дефектов нет.**

## Ф0 — локальные чеки

| Чек | Результат |
|---|---|
| web `vitest run` | **490 passed** / 21 skipped (488→511 с W8: +10 W8-1, +15 W8-2, +8 W8-3) |
| web lint / typecheck / build | зелёные (lint после hotfix #260) |
| core `mvnw test` | **508/508**, failures 0, errors 0 (EXIT 0) — счётчик не изменился: core W8 не тронут (`git diff 371b403..main -- core/ docs/api/` пуст) |
| `validate-openapi.py` | OK: 63 paths / 61 schemas |
| `scripts/tests/stand.test.sh` | PASS=12 FAIL=0 |

## Ф1 — ролевые проверки

curl-негативы (Bearer токены живого стенда):

| Кто | Запрос | Результат |
|---|---|---|
| tech-servis-1 | GET `/api/users` | **403** |
| tech-servis-1 | POST `/api/users` | **403** |
| tech-servis-1 | PATCH `/api/users/{id}` | **403** |
| tech-servis-1 | GET `/api/audit` | **403** |
| dispatcher | GET `/api/users` | **200** (чтение разрешено) |
| dispatcher | PATCH `/api/users/{id}` | **403** (правка — только ADMIN) |
| dispatcher | POST `/api/users` | **403** |
| dispatcher | GET `/api/audit` | **200** (чтение разрешено) |

UI-гвард: у `dispatcher` пункта «Администрирование» в меню **нет**; полный `goto /admin/users` → ре-логин по returnTo-политике → после логина **CabinetRouteGate редиректит на `/dispatcher`** («Наряды») — чужой кабинет недостижим.

## Ф2 — сквозной сценарий (один свежий том)

1. admin → меню «Пользователи» → `/admin/users`: **20 сид-пользователей**, роли русскими тегами, скоуп названиями («Подрядчик: ООО «СервисПро»», «Магазин: Альфа Ритейл — Химки»); строка admin — **без кнопки блокировки** (своё) ✓
2. фильтр «Техник» → URL `?role=TECHNICIAN`, 4 строки ✓
3. «+ Пользователь» → `tech-w8-live` / `LivePass123` / «Пётр Приёмка» / Техник + ООО «СервисПро» → создан (строка в отфильтрованном списке) ✓
4. вход `tech-w8-live` → `/technician` «Мои наряды» ✓
5. admin: «Заблокировать» (Popconfirm) → тег **«Заблокирован»**, кнопка «Разблокировать» ✓
6. повторный вход `tech-w8-live`/`LivePass123` → **401 «Учётная запись отключена»** ✓
7. admin: returnTo вернул на `/admin/users?role=TECHNICIAN`; «Изменить» → «Новый пароль» `ResetPass456` → сохранено ✓
8. «Разблокировать» → тег «Активен» ✓
9. вход `tech-w8-live`/`ResetPass456` → `/technician` ✓
10. «Журнал аудита»: **17 записей** — `user.created`, `user.updated`, `login_success`, `login_failure`, payload с `tech-w8-live` ✓
11. фильтр `action=user.created` → URL `?action=user.created`, список сужен ✓
12. (из Ф2-W8-3 на этом же классе стенда) deep-link периода через returnTo — см. W8-3 PR #263 ✓

Примечание: заблокированный пользователь с активным JWT продолжает сессию (revocation — backlog P2); проверяется именно повторный вход — по рансбуку.

## Ф3 — полный smoke

`BASE_URL=http://127.0.0.1:23805 bash scripts/smoke.sh` → **SMOKE OK: все шаги пройдены** (визит с чек-ином/чек-листом/фото/запчастью, приёмка ACCEPTED → акт DRAFT → CLOSED, `wo.assigned` доставлен технику).

## Ф4 — полный dom-regression (обязательная фаза)

`bash scripts/dom-regression.sh` → **21/21 зелёный** (EXIT 0; раннер сам поднял чистые стенды и снял их).

## Находки

- **Дефектов web/core в W8 нет.** Единственная находка итерации — lint red на main (`unused actionCall` в NotificationBell.test.tsx, регресс #252, незамеченный CI из-за квоты) — обнаружена на W8-1, устранена hotfix PR #260 (issue #259) до мерджа W8-1.
- Подтверждены известные ограничения (план §7): PATCH аддитивный (очистка email/телефона/скоупа через API невозможна), блокировка не отзывает активные JWT, аудит отстаёт от мутаций на ~2 c (outbox-poller).

## Итог итерации W8

- Счётчики: core **508/508** (не изменился), web **490/490** (+33 с W8), smoke OK, dom-regression 21/21.
- Кабинет `/admin` полностью реальный: «Пользователи» + «Журнал аудита»; **Блок 1 (web W1–W8) выполнен полностью** — все 5 кабинетов W1-конфига являются рабочими экранами, заглушек кабинетов больше нет.
- Открытые вопросы: #249 (доставка сетевых событий сид-пользователям с NULL network_id — решение владельца), бэклог #179–#183.

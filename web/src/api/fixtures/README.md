# Фикстуры problem+json и живых ответов (сняты с живого бэка)

Реальные тела ответов стека из `deploy/docker-compose.yml` (демо-сид V200):
`me-…`/`users-…` — 2026-11-10 (W1-2), `login-…` — 2026-11-11 (W1-3),
`work-order*…` — 2026-11-14 (W2-1), `work-order-200-details`/`work-order-200-accepted`
— 2026-11-14 (W2-3, агрегаты карточки).
Используются юнит-тестами `../problem.test.ts`, `../../app/*.test.tsx`,
`../workOrders.test.ts`, `../directories.test.ts`, `../../pages/WorkOrdersPage.test.tsx`,
`../../pages/WorkOrderDetailsPage.test.tsx` — поля тестов сверены с этими ответами.

| Файл | Сценарий | Как получен |
|---|---|---|
| `me-401-unauthorized.json` | `GET /api/me` без Authorization → 401 | `curl -i http://localhost:8080/api/me` |
| `users-400-validation.json` | `POST /api/users` с пустым телом (под админ-токеном) → 400 | `curl -i -X POST http://localhost:8080/api/users -H "Authorization: Bearer <token>" -H "Content-Type: application/json" -d '{"username":"","password":"short","roles":[]}'` |
| `login-401-invalid-credentials.json` | `POST /auth/login` с неверным паролем → 401 | `curl -i -X POST http://localhost:8080/auth/login -H "Content-Type: application/json" -d '{"username":"dispatcher","password":"wrong-pass"}'` |
| `work-orders-200.json` | `GET /api/work-orders?page=4&size=2` (под диспетчером) → 200, конверт с сид-нарядами WO-2/WO-1 | `curl -s "http://localhost:8080/api/work-orders?page=4&size=2" -H "Authorization: Bearer <dispatcher-token>"` |
| `work-order-200-details.json` | `GET /api/work-orders/a0000000-…-0003` (диспетчер) → 200, агрегат WO-3 SUBMITTED: визит (гео OK 12 м, чек-лист 3 пункта), запчасть, SLA MET, история 6 переходов | `curl -s http://localhost:8081/api/work-orders/a0000000-0000-0000-0000-000000000003 -H "Authorization: Bearer <dispatcher-token>"` |
| `work-order-200-accepted.json` | `GET /api/work-orders/a0000000-…-0004` (диспетчер) → 200, агрегат WO-4 ACCEPTED: приёмка, акт DRAFT, визит | `curl -s http://localhost:8081/api/work-orders/a0000000-0000-0000-0000-000000000004 -H "Authorization: Bearer <dispatcher-token>"` |
| `work-order-404.json` | `GET /api/work-orders/00000000-…-dead` → 404 | `curl -s http://localhost:8080/api/work-orders/00000000-0000-0000-0000-00000000dead -H "Authorization: Bearer <dispatcher-token>"` |
| `work-order-409-invalid-transition.json` | `POST /api/work-orders/{NEW-id}/close` → 409 (невалидный переход, мутации нет) | `curl -s -X POST http://localhost:8080/api/work-orders/a0000000-0000-0000-0000-000000000001/close -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{}'` |
| `incident-400-validation.json` | `POST /api/incidents` с пустым телом (диспетчер) → 400, `errors` «поле: сообщение» по 4 полям | `curl -s -X POST http://localhost:8081/api/incidents -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{}'` |

Про `work-orders-200.json`: стек на момент съёма жил с 2026-11-09, в БД 13 нарядов
(5 сид + остатки smoke-прогонов W1). Страница `page=4&size=2` выбрана как последняя
страница сида (`createdAt DESC`): WO-2026-000002 (PM, ASSIGNED, все три SLA-breach)
и WO-2026-000001 (INCIDENT, NEW, HIGH) — максимум разнообразия для тестов списка.

Наблюдения по контракту (важно для парсера `../problem.ts` и модулей W2):

- Поля `type` и `instance` присутствуют не всегда (Spring опускает `type=about:blank`;
  `instance` есть у ошибок контроллеров, но нет у ответов security-фильтров).
- `errors` — **массив строк** `"поле: сообщение"` (см. `GlobalExceptionHandler`,
  `ProblemDetail.setProperty("errors", List<String>)`), соответствует
  `components.schemas.ProblemDetail` в `docs/api/openapi.yaml`.
- `Content-Type` варьируется: `application/problem+json;charset=UTF-8` (security-фильтры)
  и `application/problem+json` (контроллеры) — парсер проверяет подстрокой.
- `title` — английская reason phrase HTTP (Unauthorized, Bad Request), человекочитаемый
  текст — в `detail`; тост показывает `detail` телом, `title`/`status` заголовком.
- 409 невалидного перехода — человекочитаемый `detail` («Закрытие недоступно: наряд
  в статусе NEW (ожидается ACCEPTED)»), `type` отсутствует.
- **Агрегаты `WorkOrderView` в списке не отдаются** (ключей `statusHistory`/`slaTimers`/
  `visits`/`parts`/`acceptances`/`act`/`attachments` нет вовсе, не `null`) — типы
  `src/api/types.ts` помечают их опциональными; карточка (`GET /{id}`) — отдельный ответ.
- Бэк кладёт в наряд `checklistTemplate` (массив), которого **нет** в схеме
  `WorkOrderView` openapi.yaml; и не заполняет `contractorName` (ключ отсутствует даже
  у назначенных нарядов). Типы — 1:1 по контракту, расхождение зафиксировано отдельным
  issue (см. TASK-CONTEXT).

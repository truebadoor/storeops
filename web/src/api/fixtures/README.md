# Фикстуры problem+json и живых ответов (сняты с живого бэка)

Реальные тела ответов стека из `deploy/docker-compose.yml` (демо-сид V200):
`me-…`/`users-…` — 2026-11-10 (W1-2), `login-…` — 2026-11-11 (W1-3),
`work-order*…` — 2026-11-14 (W2-1), `work-order-200-details`/`work-order-200-accepted`
— 2026-11-14 (W2-3, агрегаты карточки), `*…-200.json` справочников и `*…-4xx/409…`
— 2026-11-15 (W3-2, изолированный стенд `stand.sh up --fresh`, сид V200 без мутаций),
`stores-4xx/409…` — 2026-11-16 (W3-4, изолированный стенд `stand.sh up --fresh`),
`equipment-4xx/409…`/`sensors-4xx/409…` — 2026-11-17 (W3-5, изолированный стенд `stand.sh up --fresh`),
`contractors-4xx…`/`contracts-4xx/409…` — 2026-11-17 (W3-6, изолированный стенд `stand.sh up --fresh`),
`sla-policies-4xx…` — 2026-11-17 (W3-7, изолированный стенд `stand.sh up --fresh`),
`pm-plans-400…`/`pm-plan-generate-200…` — 2026-11-17 (W3-8, изолированный стенд `stand.sh up --fresh`),
`visit-*…`/`work-order-200-submitted…`/`work-order-409-submit-gate…`/`work-order-403-foreign-technician…`
— 2026-11-17 (W4-1, изолированный стенд `stand.sh up --fresh`, сид V200; сценарий: диспетчер
назначает WO-1 технику tech-servis-1, дальше исполнительская цепочка acknowledge → en-route →
чек-ин → чек-лист → фото → запчасть → submit; второй инцидентный наряд (assign) — для 409
чек-ина на ASSIGNED и чек-ина вне геозоны),
`acceptance-…` — 2026-11-20 (W5-2, изолированный стенд `stand.sh up --fresh`, сид V200;
сценарий: сид-наряд WO-3 SUBMITTED (ALFA-002) — 403 директора чужого магазина (BETA-001),
400 отклонения без причины, 200 REJECTED → REOPENED, 409 приёмки REOPENED; наряд WO-1
(ALFA-001) подготовлен полным ЖЦ до SUBMITTED (assign → … → submit) — 200 ACCEPTED с актом DRAFT.
Грабля съёма: кириллические тела — только через `--data-binary @file` (argv curl.exe на
MINGW64 ломает UTF-8 → бэк 400 на битом JSON; первый прогон испортил WO-3, стенд пересоздан).
Используются юнит-тестами `../problem.test.ts`, `../../app/*.test.tsx`,
`../workOrders.test.ts`, `../visits.test.ts`, `../acceptance.test.ts`, `../directories.test.ts`, `../contracting.test.ts`,
`../pmPlans.test.ts`, `../../pages/WorkOrdersPage.test.tsx`,
`../../pages/WorkOrderDetailsPage.test.tsx`, `../../pages/StoresPage.test.tsx`,
`../../pages/EquipmentPage.test.tsx`, `../../pages/SensorsPage.test.tsx`,
`../../pages/ContractorsPage.test.tsx`, `../../pages/ContractsPage.test.tsx`,
`../../pages/SlaPoliciesPage.test.tsx`, `../../pages/PmPlansPage.test.tsx`,
`../acts.test.ts` —
поля тестов сверены с этими ответами.

Наблюдения по контракту W6 — акты и права подрядчика (съём 2026-11-21, W6-2):

- `GET /api/acts` под cm-servis возвращает **только акты своего подрядчика** (скоуп
  форсится бэком — фильтр contractorId подменяется); первый акт smoke-прогона — DRAFT
  с суммой 0 (акт создаётся приёмкой директора, W5-5).
- `POST /api/acts/{id}/confirm` подрядчиком (W6-1, решение владельца 2026-11-21):
  свой DRAFT → 200 CONFIRMED (amount 12500.5 фиксирует финальную сумму, confirmedAt/
  confirmedBy заполняются); повтор на CONFIRMED → 409 «Подтверждение акта недоступно:
  текущий статус CONFIRMED, подтверждение возможно только из DRAFT» (текст домена
  поправлен в #236 — «Акт подтверждён недоступен» → грамматически корректный;
  фикстура act-confirm-409 переснята с живого бэка после фикса); чужой акт
  (cm-teplo на акт СервисПро) → **404** «Акт … не найден» — существование не раскрывается.
- assign подрядчиком (W6-1): на REOPENED-наряд своего подрядчика → 200 ASSIGNED
  (дедлайны SLA пересчитаны); чужой contractorId в теле → 403 «Подрядчик назначает
  только своих техников». NEW-наряды подрядчику не видны (404) — «забрать» нельзя.
- Каскад техников W6: `GET /api/users?role=TECHNICIAN` под cm-servis возвращает
  только пользователей своего подрядчика (фильтр подменяется своим — «contractor
  scope wins»); чужой contractorId в фильтре дал бы тоже своих.
- Сценарий съёма: полный smoke (акт DRAFT СервисПро) + цепочка до REOPENED
  (инцидент → assign СервисПро+tech-servis-1 → acknowledge → en-route → чек-ин →
  чек-лист → 2 фото → submit → reject директора) → assign подрядчиком. Тела с
  кириллицей — через `--data-binary @file` (урок W5-2).

Наблюдения по контракту W7 — уведомления (съём 2026-11-22, W7-1):

- **Расхождение openapi ↔ бэк — снято (#245, 2026-11-22):** контракт заявлял
  `NotificationView.isRead` (boolean, required), бэк фактически отдаёт **`readAt`**
  (timestamp; у непрочитанных ключ отсутствует). Непрочитанность = `readAt == null`.
  Контракт-слой web описывает фактический ответ; openapi приведён к факту PR #245.
- Список «свои» (скоуп = текущий пользователь); порядок ответа **не специфицирован**
  (в фикс. см.: wo.assigned READ раньше wo.rejected UNREAD при более позднем createdAt
  у rejected) — UI не должен полагаться на порядок.
- `POST /api/notifications/{id}/read` — 204 No Content (повтор идемпотентен);
  чужое уведомление → **403** «Отмечать прочитанным можно только свои уведомления»
  (фикстура notifications-read-403.json); `POST …/read-all` — 204, после него
  unread-count → 0.
- Сценарий съёма: инцидент → assign СервисПро+tech1 → cm-servis помечает
  wo.assigned прочитанным → техник полный ЖЦ до submit → reject директора
  (~2 c poller'а на доставку) → у cm-servis смешанный список (rejected unread +
  assigned read); empty — под cm-climat (без событий). Тела — `--data-binary @file`.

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
| `networks-200.json` | `GET /api/networks?page=0&size=50` (админ) → 200, 3 сид-сети | `curl -s "$API/api/networks?page=0&size=50" -H "Authorization: Bearer <admin-token>"` |
| `service-zones-200.json` | `GET /api/service-zones?page=0&size=50` (админ) → 200, 3 сид-зоны (у зоны нет `createdAt`) | `curl -s "$API/api/service-zones?page=0&size=50" -H "Authorization: Bearer <admin-token>"` |
| `stores-200.json` | `GET /api/stores?page=0&size=20&status=ACTIVE` (админ) → 200, 12 сид-магазинов | `curl -s "$API/api/stores?page=0&size=20&status=ACTIVE" -H "Authorization: Bearer <admin-token>"` |
| `stores-400-validation.json` | `POST /api/stores` с `{}` (админ) → 400, `errors` по 3 обязательным полям | `curl -s -X POST "$API/api/stores" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `stores-403-forbidden.json` | `POST /api/stores` под диспетчером → 403 «Требуется одна из ролей: ADMIN, NETWORK_MANAGER» | `curl -s -X POST "$API/api/stores" -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{"networkId":"10000000-…-0001","code":"NET-NEW","name":"Новый"}'` |
| `stores-409-duplicate-code.json` | `POST /api/stores` с существующим `ALFA-001` → 409 (дубликат кода в сети) | `curl -s -X POST "$API/api/stores" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{"networkId":"10000000-…-0001","code":"ALFA-001","name":"Дубль"}'` |
| `equipment-200.json` | `GET /api/equipment?page=0&size=20` (админ) → 200, оборудование (гарантия истекла у части сид-позиций) | `curl -s "$API/api/equipment?page=0&size=20" -H "Authorization: Bearer <admin-token>"` |
| `sensors-200.json` | `GET /api/sensors?page=0&size=20` (админ) → 200, 16 сид-датчиков (`kind` — свободная строка) | `curl -s "$API/api/sensors?page=0&size=20" -H "Authorization: Bearer <admin-token>"` |
| `equipment-400-validation.json` | `POST /api/equipment` с `{}` (админ) → 400, `errors` по 4 обязательным полям | `curl -s -X POST "$API/api/equipment" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `equipment-403-forbidden.json` | `POST /api/equipment` под диспетчером → 403 «Требуется одна из ролей: ADMIN, NETWORK_MANAGER» | `curl -s -X POST "$API/api/equipment" -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{"storeId":"30000000-…-0001","code":"EQ-NEW","name":"Новое","kind":"OTHER"}'` |
| `equipment-409-duplicate-code.json` | `POST /api/equipment` с существующим `ALFA-001-RF-01` → 409 (дубликат кода в магазине) | `curl -s -X POST "$API/api/equipment" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{"storeId":"30000000-…-0001","code":"ALFA-001-RF-01","name":"Дубль","kind":"REFRIGERATION"}'` |
| `sensors-400-validation.json` | `POST /api/sensors` с `{}` (админ) → 400, `errors` по 4 обязательным полям | `curl -s -X POST "$API/api/sensors" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `sensors-403-forbidden.json` | `POST /api/sensors` под диспетчером → 403 «Требуется одна из ролей: ADMIN, NETWORK_MANAGER» | `curl -s -X POST "$API/api/sensors" -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{"equipmentId":"40000000-…-0001","storeId":"30000000-…-0001","code":"S-NEW","kind":"TEMPERATURE"}'` |
| `sensors-409-duplicate-code.json` | `POST /api/sensors` с существующим `ALFA-001-RF-01-T1` → 409 (дубликат кода на оборудовании) | `curl -s -X POST "$API/api/sensors" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{"equipmentId":"40000000-…-0001","storeId":"30000000-…-0001","code":"ALFA-001-RF-01-T1","kind":"TEMPERATURE"}'` |
| `contractors-200.json` | `GET /api/contractors?page=0&size=20` (админ) → 200, 3 сид-подрядчика | `curl -s "$API/api/contractors?page=0&size=20" -H "Authorization: Bearer <admin-token>"` |
| `contracts-200.json` | `GET /api/contracts?page=0&size=20` (админ) → 200, 5 сид-договоров (все ACTIVE, с `zoneIds`) | `curl -s "$API/api/contracts?page=0&size=20" -H "Authorization: Bearer <admin-token>"` |
| `contractors-400-validation.json` | `POST /api/contractors` с `{}` (админ) → 400, `errors` по name | `curl -s -X POST "$API/api/contractors" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `contractors-403-forbidden.json` | `POST /api/contractors` под диспетчером → 403 «Требуется одна из ролей: ADMIN» | `curl -s -X POST "$API/api/contractors" -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{"name":"ООО «Тест»","inn":"7700000000"}'` |
| `contracts-400-validation.json` | `POST /api/contracts` с `{}` (админ) → 400, `errors` по 5 обязательным полям | `curl -s -X POST "$API/api/contracts" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `contracts-403-forbidden.json` | `POST /api/contracts` под диспетчером → 403 «Требуется одна из ролей: ADMIN» | `curl -s -X POST "$API/api/contracts" -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{"contractorId":"60000000-…-0001","networkId":"10000000-…-0001","number":"X-1","validFrom":"2026-11-01","validUntil":"2027-11-01"}'` |
| `contracts-409-duplicate-number.json` | `POST /api/contracts` с существующим (networkId, number) → 409 (дубликат) | `curl -s -X POST "$API/api/contracts" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{"contractorId":"60000000-…-0001","networkId":"10000000-…-0001","number":"AL-2026/001","validFrom":"2026-11-01","validUntil":"2027-11-01"}'` |
| `contracts-409-activate-no-zones.json` | `POST /api/contracts/{DRAFT}/activate` без зон → 409 | `curl -s -X POST "$API/api/contracts/<draft-id>/activate" -H "Authorization: Bearer <admin-token>"` (DRAFT создан без `zoneIds`) |
| `sla-policies-200.json` | `GET /api/sla-policies?page=0&size=50` (админ) → 200, 4 сид-политики (по приоритетам) | `curl -s "$API/api/sla-policies?page=0&size=50" -H "Authorization: Bearer <admin-token>"` |
| `sla-policies-400-validation.json` | `POST /api/sla-policies` с `{}` (админ) → 400, `errors` по 6 обязательным полям | `curl -s -X POST "$API/api/sla-policies" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `sla-policies-403-forbidden.json` | `POST /api/sla-policies` под диспетчером → 403 «Требуется одна из ролей: ADMIN» | `curl -s -X POST "$API/api/sla-policies" -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{"code":"SLA-NEW","name":"Новая","priority":"LOW","reactionMinutes":1,"arrivalMinutes":1,"resolutionMinutes":1}'` |
| `pm-plans-200.json` | `GET /api/pm-plans?page=0&size=20` (админ) → 200, 2 сид-плана ППР (MONTHLY/QUARTERLY, с чек-листами) | `curl -s "$API/api/pm-plans?page=0&size=20" -H "Authorization: Bearer <admin-token>"` |
| `pm-plans-400-validation.json` | `POST /api/pm-plans` с `{}` (админ) → 400, `errors` по 3 обязательным полям | `curl -s -X POST "$API/api/pm-plans" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `pm-plan-generate-200.json` | `POST /api/pm-plans/{MONTHLY-Alpha}/generate` (админ) → 200, массив нарядов origin=PM (4 — по активным магазинам сети) | `curl -s -X POST "$API/api/pm-plans/75000000-…-0001/generate" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `visit-checkin-201.json` | `POST /api/work-orders/{WO-1}/check-in` (tech-servis-1, EN_ROUTE → IN_PROGRESS, координаты магазина ALFA-001 со сдвигом ~6 м, `source=GPS` #180) → 201 VisitView, `geofenceOk=true`; переснята 2026-11-24 на изолированном стенде | `curl -s -X POST "$API/api/work-orders/a0000000-…-0001/check-in" -H "Authorization: Bearer <tech-servis-1-token>" -H "Content-Type: application/json" -d '{"latitude":55.897045,"longitude":37.429038,"accuracyM":5,"source":"GPS","clientOperationId":"w4-1-checkin-demo"}'` |
| `visit-checkin-201-geofence-false.json` | тот же GPS-чек-ин с координатами центра Москвы (~19,6 км от магазина) → 201 VisitView, `geofenceOk=false` (визит создаётся, попадает в отчёт); переснята 2026-11-24 с `source=GPS` (#180) | `curl -s -X POST "$API/api/work-orders/{id}/check-in" -H "Authorization: Bearer <tech-servis-1-token>" -H "Content-Type: application/json" -d '{"latitude":55.7558,"longitude":37.6173,"accuracyM":30,"source":"GPS","clientOperationId":"w4-1-checkin-far-demo"}'` |
| `visit-checkin-409-invalid-status.json` | чек-ин на наряде в статусе ASSIGNED → 409 (невалидный статус, мутации нет); тело с `source` — без него #180 даёт 400 раньше статуса | `curl -s -X POST "$API/api/work-orders/{assigned-id}/check-in" -H "Authorization: Bearer <tech-servis-1-token>" -H "Content-Type: application/json" -d '{"latitude":55.897045,"longitude":37.429038,"source":"GPS","clientOperationId":"w4-1-checkin-invalid-status"}'` |
| `visit-checklist-200.json` | `PUT /api/visits/{visitId}/checklist` (свой визит, инцидентный наряд WO-1 без шаблона — свободные пункты текстом, #183) → 200 VisitView с `checklistResult` (2 пункта `{label, answer, comment?}`, без id); переснята 2026-11-24 на изолированном стенде `stand.sh up --fresh` | `curl -s -X PUT "$API/api/visits/{visit-id}/checklist" -H "Authorization: Bearer <tech-servis-1-token>" -H "Content-Type: application/json" --data-binary @body.json (`{"items":[{"label":"Внешний осмотр","answer":"OK","comment":"внешних повреждений нет"},{"label":"Контроль температуры","answer":"OK"}]}`) |
| `visit-photo-201.json` | `POST /api/visits/{visitId}/photos` multipart (PNG 480×320 сплошной заливки, 1209 байт, как `make_png` в smoke.sh) → 201 AttachmentView | `curl -s -X POST "$API/api/visits/{visit-id}/photos" -H "Authorization: Bearer <tech-servis-1-token>" -F "file=@photo-before.png;type=image/png" -F "kind=PHOTO_BEFORE" -F "clientOperationId=w4-1-photo-before-demo"` |
| `visit-part-201.json` | `POST /api/visits/{visitId}/parts` → 201 PartConsumptionView (unit «шт», price 3400) | `curl -s -X POST "$API/api/visits/{visit-id}/parts" -H "Authorization: Bearer <tech-servis-1-token>" -H "Content-Type: application/json" -d '{"name":"Фильтр-осушитель 12 мм","partCode":"FD-12","quantity":1,"unit":"шт","unitPrice":3400,"comment":"замена при дозаправке"}'` |
| `visit-part-delete-409-after-submit.json` | `DELETE /api/parts/{id}` по запчасти уже SUBMITTED-наряда → 409 (удаление только до submit) | `curl -s -X DELETE "$API/api/parts/0ba9a6a3-…-6732" -H "Authorization: Bearer <tech-servis-1-token>"` (204 — та же операция до submit, тело пустое; зафиксирован 409-ветка) |
| `work-order-200-submitted.json` | `POST /api/work-orders/{WO-1}/submit` (после фото ДО/ПОСЛЕ и чек-листа) → 200, статус SUBMITTED | `curl -s -X POST "$API/api/work-orders/a0000000-…-0001/submit" -H "Authorization: Bearer <tech-servis-1-token>" -H "Content-Type: application/json" -d '{"comment":"W4-1: работы выполнены"}'` |
| `work-order-409-submit-gate.json` | submit сразу после чек-ина (без фото и чек-листа) → 409, `detail` — перечень недостающего | `curl -s -X POST "$API/api/work-orders/a0000000-…-0001/submit" -H "Authorization: Bearer <tech-servis-1-token>" -H "Content-Type: application/json" -d '{"comment":""}'` |
| `work-order-403-foreign-technician.json` | `POST /api/work-orders/{WO-1}/acknowledge` под tech-servis-2 (наряд назначен tech-servis-1) → 403 | `curl -s -X POST "$API/api/work-orders/a0000000-…-0001/acknowledge" -H "Authorization: Bearer <tech-servis-2-token>"` |
| `acceptance-403-foreign-store.json` | `POST /api/work-orders/{WO-3}/acceptance` под director-beta-001 (наряд ALFA-002, чужой магазин) → 403 | `curl -s -X POST "$API/api/work-orders/a0000000-…-0003/acceptance" -H "Authorization: Bearer <director-beta-001-token>" -H "Content-Type: application/json" --data-binary @body.json` (`{"decision":"REJECTED","comment":"чужой магазин"}`) |
| `acceptance-400-no-reason.json` | `POST /api/work-orders/{WO-3}/acceptance` под director-alfa-002 без comment → 400 «При отклонении наряда обязательно укажите причину» (правило W5-1) | `curl -s -X POST "$API/api/work-orders/a0000000-…-0003/acceptance" -H "Authorization: Bearer <director-alfa-002-token>" -H "Content-Type: application/json" -d '{"decision":"REJECTED"}'` |
| `acceptance-200-rejected.json` | `POST /api/work-orders/{WO-3}/acceptance` с причиной → 200, статус REOPENED (SLA-resolution перезапуск на бэке) | `curl -s -X POST "$API/api/work-orders/a0000000-…-0003/acceptance" -H "Authorization: Bearer <director-alfa-002-token>" -H "Content-Type: application/json" --data-binary @body.json` (`{"decision":"REJECTED","comment":"W5-2: недостаточная укомплектованность, выполнить повторно"}`) |
| `acceptance-409-invalid-status.json` | повторная приёмка нарядa в REOPENED → 409 (ожидается SUBMITTED) | `curl -s -X POST "$API/api/work-orders/a0000000-…-0003/acceptance" -H "Authorization: Bearer <director-alfa-002-token>" -H "Content-Type: application/json" -d '{"decision":"ACCEPTED"}'` |
| `acceptance-200-accepted.json` | `POST /api/work-orders/{WO-1}/acceptance` (WO-1 подготовлен полным ЖЦ до SUBMITTED) → 200, статус ACCEPTED (акт DRAFT создаётся на бэке, в ответе-подмножестве его нет) | `curl -s -X POST "$API/api/work-orders/a0000000-…-0001/acceptance" -H "Authorization: Bearer <director-alfa-001-token>" -H "Content-Type: application/json" --data-binary @body.json` (`{"decision":"ACCEPTED","comment":"W5-2: работы приняты"}`) |
| `networks-400-validation.json` | `POST /api/networks` с `{}` (админ) → 400, `errors` по 2 обязательным полям | `curl -s -X POST "$API/api/networks" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{}'` |
| `networks-403-forbidden.json` | `POST /api/networks` под диспетчером → 403 «Требуется одна из ролей: ADMIN» | `curl -s -X POST "$API/api/networks" -H "Authorization: Bearer <dispatcher-token>" -H "Content-Type: application/json" -d '{"code":"NET-NEW","name":"Новая сеть"}'` |
| `networks-409-duplicate-code.json` | `POST /api/networks` с существующим `NET-ALPHA` → 409 (дубликат code) | `curl -s -X POST "$API/api/networks" -H "Authorization: Bearer <admin-token>" -H "Content-Type: application/json" -d '{"code":"NET-ALPHA","name":"Дубль"}'` |
| `networks-409-active-stores.json` | `POST /api/networks/{alpha}/archive` → 409 (4 активных магазина, мутации нет) | `curl -s -X POST "$API/api/networks/10000000-…-0001/archive" -H "Authorization: Bearer <admin-token>"` |
| `service-zones-409-active-stores.json` | `POST /api/service-zones/{север}/archive` → 409 (активные магазины, мутации нет) | `curl -s -X POST "$API/api/service-zones/20000000-…-0001/archive" -H "Authorization: Bearer <admin-token>"` |
| `contractors-409-active-contracts.json` | `POST /api/contractors/{servispro}/archive` → 409 (незавершённые договоры) | `curl -s -X POST "$API/api/contractors/60000000-…-0001/archive" -H "Authorization: Bearer <admin-token>"` (переснят 2026-11-15, #134) |
| `sla-policies-409-active-plans.json` | `POST /api/sla-policies/{SLA-MEDIUM}/archive` → 409 (2 активных ППР-плана) | `curl -s -X POST "$API/api/sla-policies/70000000-…-0003/archive" -H "Authorization: Bearer <admin-token>"` |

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
- `checklistTemplate` и `contractorName` — в схеме `WorkOrderView` openapi.yaml есть,
  бэк заполняет (`ContractorLookupAdapter` + батч-обогащение имён); историческое
  расхождение «полей нет в схеме» снято (реализация приведена в core, контракт
  дополнен). Типы `src/api/types.ts` — 1:1 по контракту.

Наблюдения по контракту W3 (съём 2026-11-15, W3-2):

- `PmPlanView` отдаёт `createdBy`/`createdAt`; изначально их не было в схеме
  `PmPlanView` openapi.yaml — расхождение устранено issue #132 (вариант 1: поля
  добавлены в контракт и в тип `PmPlanView` `../types.ts`, фикстура им соответствует).
- `SlaPolicyView` без `workingHours` не содержит ключа вовсе (не `null`) — поле
  опциональное; `ServiceZoneView` не содержит `createdAt` (в схеме его нет).
- `GET /api/networks` изначально **не принимал `q`** (в контракте были только
  `status`/`page`/`size`) — фильтр `q` по `code`/`name` добавлен (#133), W3-3 использует
  серверный поиск.
- 409 архивации подрядчика: `detail` «У подрядчика 1 незавершённых договоров…» —
  счётчик договоров стоит в слоте, который читается как идентификатор подрядчика,
  и не согласован при 1 (дефект формулировки core, issue #134). Исправлено
  в #134: фикстура `contractors-409-active-contracts.json` переснята 2026-11-15
  с живого бэка (стенд `stand.sh up --fresh`, сид V200): `detail` теперь
  «ООО «СервисПро»: 1 незавершённый договор — архивация невозможна»
  (имя подрядчика + согласованный счётчик).
- `POST /api/pm-plans/{id}/generate`: openapi объявляет `requestBody: required: true`,
  а бэк принимает запрос **без тела** (`@RequestBody(required = false)` в
  `PmPlanController.generate`, пусто = все активные магазины сети плана). Клиент
  соответствует бэку (`generatePmPlanWorkOrders(id)` без тела) — расхождение
  контракта и реализации, не фронта.
- Ошибки 403 security-фильтра и 409 контроллеров одинаково `application/problem+json`
  без поля `type`; `errors[]` (валидация) есть только у 400.

Наблюдения по контракту W4 — visits (съём 2026-11-17, W4-1):

- `POST /api/work-orders/{id}/submit` возвращает **подмножество** `WorkOrderView`
  (бэковский `WorkOrderStateView`: без `history`/`timers`/`visits`/`parts`/`attachments`,
  ключей нет вовсе; `storeName`/`contractorName`/`description` тоже отсутствуют,
  `checklistTemplate` у инцидента — пустой массив `[]`). OpenAPI декларирует полный
  `WorkOrderView` — известное отклонение бэка (см. javadoc `WorkOrderStateView`);
  фронт обязан перечитывать карточку GET'ом (урок W2-4).
- Идемпотентность чек-ина: повтор с тем же `clientOperationId` → 200 с существующим
  визитом; **без** него повторный чек-ин по наряду с активным визитом → 409
  «Повторный чек-ин по наряду уже выполнен» (не снимали — снята 409-ветка
  невалидного статуса ASSIGNED).
- `CheckInRequest.source` — обязательный `GPS | MANUAL` (#180, решение владельца
  2026-11-24; съём 2026-11-24): каждый чек-ин честно помечает источник координат;
  `MANUAL` с `accuracyM` → 400 «accuracyM допустим только для GPS-координат»;
  неизвестный `source` → 400 «Недопустимый источник координат»; `geofenceOk`/
  `distanceM` считаются от введённых координат одинаково (MANUAL с координатами
  магазина даёт `geofenceOk=true`, но визит помечен MANUAL — «Координаты введены
  вручную» в карточке). `VisitView.coordinateSource` обязателен; `wo.checkin`-
  событие несёт `coordinateSource`.
- `geofenceOk`/`distanceM` считаются бэком по координатам магазина (ALFA-001:
  сдвиг ~6 м → `distanceM=6`; центр Москвы → `false`, `distanceM=19617`); визит
  создаётся в обоих случаях (201).
- Свежий чек-ин возвращает `attachments: []` (пустой массив, не null);
  `checklistResult` до сохранения чек-листа — ключа нет.
- `DELETE /api/parts/{id}`: 204 до submit, 409 «Наряд уже сдан — …» после.
- Фото: multipart принимает ровно `file` + `kind` + `clientOperationId`;
  `AttachmentView.downloadUrl` — относительный путь `/api/attachments/{id}`.
- `PUT /api/visits/{visitId}/checklist` (#183, решение владельца 2026-11-24; съём
  2026-11-24): пункт — либо `{id, answer, comment?}` (наряд с шаблоном, подпись из
  `checklistTemplate`), либо `{label, answer, comment?}` (наряд без шаблона, без id);
  ровно одно из двух, иначе 400 (`detail` — правило домена; `label` длиннее 200 —
  400 с `errors: ["items[0].label: …"]`). Запись вида `{id, answer}` без шаблона не
  проходит submit-гейт (409 «Свободный пункт чек-листа должен иметь текст»); в
  агрегате карточки свободный пункт читается как `{label, answer, comment?}`.

Наблюдения по контракту W5 — acceptance (съём 2026-11-20, W5-2):

- Обе ветки 200 возвращают **подмножество** `WorkOrderView` (WorkOrderStateView: без
  `acceptances`/`act`/`visits`/`history`/`timers`/`attachments`) — как submit (W4);
  акт DRAFT создаётся на бэке, но в ответе его нет — карточка перечитывается GET'ом
  (урок W2-4).
- Правило W5-1 на живом бэке: `REJECTED` без comment → 400 «При отклонении наряда
  обязательно укажите причину»; 409 приёмки не-SUBMITTED — «Приёмка недоступна: наряд
  в статусе REOPENED (ожидается SUBMITTED)»; 403 чужой магазин — «Приёмка доступна
  только директору магазина, к которому относится наряд».
- 409-ветка снята повторным ACCEPTED на REOPENED (сид-наряд WO-3 после отклонения);
  403 — директором соседнего магазина (BETA-001) на наряд ALFA-002.
- Порядок валидаций бэка: malformed-JSON тела → 400 раньше ролевых проверок
  (первый прогон съёма с кириллицей через argv получил 400 вместо ожидаемого 403).

Наблюдения по контракту W8 — пользователи и аудит (съём 2026-11-22, W8-1):

- `users-…`/`user-patch-…`/`audit-…` — 2026-11-22 (W8-1, изолированный стенд
  `stand.sh up --fresh`, сид V200; логин admin, сценарий: список сид-пользователей,
  POST-дубликат username «admin» → 409, POST TECHNICIAN без contractorId → 409
  (инвариант агрегата), PATCH isActive=false директора director-gamma-004 → 200
  (user.updated), вход с неверным паролем → 401 (login_failure), создание техника
  tech-servis-w8 подрядчика СервисПро → 201 (user.created), затем GET /api/audit;
  GET /api/audit под tech-servis-1 → 403 «Требуется одна из ролей: ADMIN,
  DISPATCHER, OPERATIONS_HEAD»).
- **PATCH `/api/users/{id}` аддитивный** (план W8 §3): отсутствующее поле = «не
  менять»; `roles` заменяется набором целиком; `password` (≥8) = сброс пароля;
  `isActive` = блокировка/разблокировка. Очистить email/phone/скоуп через API нельзя.
- Дубликаты username/email и инварианты ролей (CM/TECHNICIAN→contractorId,
  STORE_DIRECTOR→storeId, NETWORK_MANAGER→networkId) — **409** (DomainRuleViolation),
  не 400.
- `GET /api/users` — ADMIN/DISPATCHER; CONTRACTOR_MANAGER — только свои (скоуп
  форсится бэком, «contractor scope wins», W6-1).
- Аудит: `AuditWriter` пишет ВСЕ outbox-события (action = тип события, entityType =
  агрегат) + `login_success`/`login_failure` (entityType=auth, payload
  {username, outcome}); user-события несут payload {username, roles, isActive,
  actor*}. На свежом томе журнал уже непуст (логины + сид). Отставание записей от
  мутаций — норма (outbox-poller ~2 c).
- Грабли съёма — кириллические тела только `--data-binary @file` (урок W5-2).

Используются юнит-тестами `../users.test.ts`, `../audit.test.ts`.

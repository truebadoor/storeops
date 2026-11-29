# Покрытие тестами кейсов и инвариантов `roles.md` — аудит 2026-11-29

**Дата:** 2026-11-29
**База аудита:** main `4d52f25`. Тесты не запускались — разбор статический.
**Предмет:** [roles.md](../../roles.md) — источник истины по ролям и правам — против фактических тестов: core (JUnit, ~14 000 строк в `core/src/test`), web (vitest, 47 файлов) и `scripts/smoke.sh`.
**Метод:** каждый `requireRole` / скоуп-проверка в сервисах ядра сопоставлена с тестами, которые её закрепляют. Три среза тестов (наряды и исполнитель; инциденты, ППР, identity; справочники и договоры) разобраны субагентами — файлы читались целиком, «теста нет» сверялось grep'ом по всему `core/src/test`. Механизм проверок (§1), веб-часть (§2) и тестовая инфраструктура разобраны ведущим агентом.
**Достоверность:** код всех пяти дыр (раздел 2.1) и всех расхождений «дока ≠ код» (нахождение 13) прочитан лично. Отсутствие ролей OPERATIONS_HEAD / NETWORK_MANAGER в тестах команд, отсутствие PATCH-тестов справочников — проверено grep'ом. Остальные ссылки на строки тестов взяты из разборов субагентов; существование файла и номера строки, а также код ответа рядом с каждой негативной ссылкой проверены скриптом (приложение I). Ссылки на строки — на дату аудита, могут дрейфовать; пути файлов стабильны.
**Назначение:** отправная точка для задач по покрытию: находки, варианты и подробные матрицы «что уже проверено / чего не хватает» по каждой строке `roles.md`. Новых разборов не требуется — брать отсюда.
**Статус:** отчёт. Код не менялся, issues не заведены, вариант покрытия не выбран (решение владельца).

---

## 1. Итог в цифрах

| Что посчитано | Всего | Покрыто |
|---|---|---|
| Атомарные утверждения `roles.md` (приложения D–F) | 289 | 103 — полностью; 98 — частично; 77 — без теста; 11 — «дока ≠ код» |
| Клетки «эндпоинт × роль» (приложения A–C) | 609 | 145 (24%) — есть любой тест |
| Клетки «запрещённая роль × команда» | ~270 | ~27 (10%) — есть тест с точным 403 |

Доменные правила (статусы наряда, SLA-флаги, гейты submit) покрыты хорошо. Неточных ассертов вида `is4xx()` нет: где тест есть, он проверяет точный код. Слабое место одно — тесты проверяют «кому можно» и почти не проверяют «кому нельзя».

- **OPERATIONS_HEAD** не встречается ни в одном тесте нарядов, инцидентов, ППР и пользователей; он проверен только на аудите и в правиле уведомлений.
- **ADMIN** и **NETWORK_MANAGER** на командах над нарядом проверены в 3 клетках из 23 каждый.
- **10 из 42 эндпоинтов справочников** не вызываются ни в одном тесте, в том числе все `PATCH` магазинов, оборудования, датчиков, договоров, зон и SLA-политик.
- Негативные тесты с точным кодом есть почти только для роли TECHNICIAN.

Числа приблизительные: разбивка утверждений на атомы и подсчёт клеток — оценка по матрицам приложений, а не измерение инструментом.

## 2. Находки

Нумерация в этом документе — каноническая; она отличается от чат-отчёта: добавлена дыра №5 и разделены находки по пользователям и справочникам.

### 2.1. Must fix

1. **Датчик можно «перевесить» в чужую сеть** ([SensorService.java](../../../core/src/main/java/ru/storeops/core/directory/application/SensorService.java), `:68-81`)
   - **Что это:** `PATCH /api/sensors/{id}` — менеджер сети меняет датчик.
   - **Проблема:** Скоуп проверяется только по старому магазину датчика (`:71`). Новое оборудование из тела запроса скоупом не проверяется (`:72-74`), и менеджер сети A ставит свой датчик на оборудование сети B. `roles.md` §5.2 (стр. 106) это запрещает. Теста нет.
   - **Исправление:** Одна строка после загрузки нового оборудования — `assertNetworkScope(storeNetworkId(item.storeId()))`, как в `EquipmentService.update`. Тест: чужая сеть → 403.
   - **Если пропустить:** Объект уезжает в чужую сеть, и его показания попадают в чужие отчёты.

2. **Запчасть удаляется без проверки скоупа** ([VisitService.java](../../../core/src/main/java/ru/storeops/core/fulfillment/application/VisitService.java), `:213-226`)
   - **Что это:** `DELETE /api/parts/{id}` — удалить расход запчасти из визита.
   - **Проблема:** Проверяется только «автор или DISPATCHER» (`:217-220`). Сеть и магазин наряда со скоупом не сверяются: `snapshot()` порта ([WorkOrderService.java](../../../core/src/main/java/ru/storeops/core/ops/application/WorkOrderService.java), `:341-349`) грузит наряд без проверки. Диспетчер своей сети удаляет запчасть наряда чужой сети — против §1 «вне скоупа → 404» (стр. 12). Заодно ADMIN и OPERATIONS_HEAD получают 403, хотя §8 обещает ADMIN весь набор диспетчерской (в §3.1 при этом сказано «DISPATCHER или автор» — дока противоречит сама себе).
   - **Исправление:** Перед удалением пройти ту же проверку скоупа, что у команд над нарядом (404). Про ADMIN и OPERATIONS_HEAD нужно решение: добавить их в код или описать ограничение в доке.
   - **Если пропустить:** Чужие данные меняются из другой сети; при споре с подрядчиком расход бесследно исчезает.

3. **ППР-план создаётся в чужой сети** ([PmPlanService.java](../../../core/src/main/java/ru/storeops/core/ops/application/PmPlanService.java), `:76-87`)
   - **Что это:** `POST /api/pm-plans` — диспетчер заводит план обслуживания.
   - **Проблема:** `create` не сверяет `networkId` из тела со скоупом инициатора; `update` сверяет (`:93-96`, 404 по решению #296). Диспетчер с сетевым скоупом создаёт план чужой сети, а прочитать его потом не может.
   - **Исправление:** Та же проверка, что в `update`.
   - **Если пропустить:** Чужая сеть получает невидимый своему менеджеру план, и ночная генерация нарядов (сейчас выключена) по нему сработает.

4. **ППР-планы всех сетей читают подрядчики и директора магазинов** ([PmPlanService.java](../../../core/src/main/java/ru/storeops/core/ops/application/PmPlanService.java), `:152-167`, `:226-232`)
   - **Что это:** `GET /api/pm-plans` и `GET /api/pm-plans/{id}`.
   - **Проблема:** Скоуп чтения считается только по `networkId`. У подрядчиков и директоров он пустой, и они видят планы всех сетей. Дока §3.2 (стр. 58) говорит «любой внутренний», §6 (стр. 135) — «директору ППР недоступно».
   - **Исправление:** Решение владельца: подрядчикам — 403, как в инцидентах; директорам — 403 или только своя сеть. Затем тест.
   - **Если пропустить:** Чужие подрядчики видят состав работ и шаблоны чек-листов другой сети.

5. **Генерация ППР принимает магазины чужой сети** ([PmPlanService.java](../../../core/src/main/java/ru/storeops/core/ops/application/PmPlanService.java), `:119-131`, `:187-189`)
   - **Что это:** `POST /api/pm-plans/{id}/generate` — создать наряды по плану для списка магазинов.
   - **Проблема:** `storeIds` из запроса не проверяются на принадлежность сети плана. Наряд создаётся с сетью плана и магазином чужой сети. Ручное создание такую проверку делает ([WorkOrderService.java](../../../core/src/main/java/ru/storeops/core/ops/application/WorkOrderService.java), `:180`, 409), генерация — нет. Теста нет.
   - **Исправление:** Отклонять магазины вне сети плана (409) — то же правило, что в ручном создании. Тест: чужой `storeId` → 409, наряд не создан.
   - **Если пропустить:** Наряд числится в одной сети, а магазин — в другой; скоуп-проверки такого наряда дают 404 тем, кто должен с ним работать.
   - **Примечание:** Этой дыры не было в чат-отчёте; добавлена при сохранении документа.

### 2.2. Should fix

6. **OPERATIONS_HEAD — ноль тестов на команды.** Дока даёт ему права диспетчера примерно на 60 командах.
   - **Проблема:** Если роль выпадет из `OPS_MANAGEMENT_ROLES` ([WorkOrderService.java](../../../core/src/main/java/ru/storeops/core/ops/application/WorkOrderService.java), `:71-72`) или из списков ролей в инцидентах, ППР и актах, ни один тест не упадёт. Обратное тоже не закреплено: что он не может заводить и отменять инциденты и видеть список пользователей.
   - **Исправление:** Прогнать роль по всей матрице (вариант A, раздел 3).
   - **Если пропустить:** Целый кабинет может молча перестать работать.

7. **Запрещённые роли на командах над нарядом не проверены.**
   - **Проблема:** Для `create`, `reassign`, `close` нет ни одного теста на 403; для `assign`, `cancel` и приёмки проверен только TECHNICIAN (`WorkOrderService.java`, `:134`, `:226-228`, `:251`, `:290`).
   - **Исправление:** Матрица из варианта A.
   - **Если пропустить:** Одно слово в `requireRole` открывает директорам и менеджерам сетей управление нарядами.

8. **Запись пользователей — только ADMIN: негатив есть лишь для DISPATCHER** ([UserService.java](../../../core/src/main/java/ru/storeops/core/identity/application/UserService.java), `:46`, `:92`).
   - **Проблема:** Для остальных пяти ролей теста на 403 нет (`UserManagementE2eTest`, `:192`, `:195`). Не закреплено и отсутствие защиты от self-edit (`:101-114`): ADMIN может снять себе роли и деактивировать себя — поведение из §10.6 ничем не зафиксировано.
   - **Исправление:** Шесть негативов на `POST` и `PATCH` плюс характеризующий тест на self-edit.
   - **Если пропустить:** Лишняя роль получает возможность создать учётку ADMIN.

9. **Системные справочники — только ADMIN: 10 запрещённых клеток из 102.**
   - **Проблема:** Для сетей, зон, договоров, подрядчиков и SLA-политик негатив проверен лишь для отдельных ролей на отдельных командах. Шесть `PATCH` (магазины, оборудование, датчики, зоны, договоры, SLA) и архивация оборудования не вызываются ни в одном тесте ни под одной ролью.
   - **Исправление:** Матрица из варианта A.
   - **Если пропустить:** Менеджер сети получит право менять договоры и SLA-политики — и всё останется зелёным.

10. **Правило «перевесить нельзя» для магазина и оборудования без тестов.** Код верный ([StoreService.java](../../../core/src/main/java/ru/storeops/core/directory/application/StoreService.java), `:75-76`; [EquipmentService.java](../../../core/src/main/java/ru/storeops/core/directory/application/EquipmentService.java), `:68`, `:70`), но оба `PATCH` не вызываются ни в одном тесте.
    - **Исправление:** Два теста: смена сети или магазина на чужой → 403.
    - **Если пропустить:** Дыра из находки 1 тихо появится и здесь.

11. **Скоуп чтения нарядов не проверен для директора и менеджера сети.**
    - **Проблема:** У STORE_DIRECTOR и NETWORK_MANAGER нет ни карточки, ни истории, ни списка в JUnit-тестах; директор встречается только в `smoke.sh` (`:436-437`). Ветку `storeId` в [WorkOrderService.java](../../../core/src/main/java/ru/storeops/core/ops/application/WorkOrderService.java), `:549-551` не проверяет никто.
    - **Исправление:** Свой объект → 200, чужой → 404 для get, history и list.
    - **Если пропустить:** Директор начнёт видеть чужие магазины, и всё останется зелёным.

12. **Инциденты: регистрация менеджером сети не проверена вообще** — ни свой магазин, ни чужой. Не проверен и 403 для внутреннего пользователя с чужой сетью ([IncidentService.java](../../../core/src/main/java/ru/storeops/core/ops/application/IncidentService.java), `:172-174`).
    - **Исправление:** Три теста в `OpsIncidentE2ETest`.
    - **Если пропустить:** Утечка между сетями при регистрации инцидента ничем не обнаружится.

13. **Дока расходится с кодом — нужно решение.** Тесты это не поймают, пока не решено, где правда.
    - `submit` от не назначенного техника даёт 409, дока — 403 ([VisitService.java](../../../core/src/main/java/ru/storeops/core/fulfillment/application/VisitService.java), `:239-241`).
    - Чек-ин по наряду в работе от чужого техника даёт 409, дока — 403 ([WorkOrder.java](../../../core/src/main/java/ru/storeops/core/ops/domain/WorkOrder.java), `:197-199`; `VisitService.java`, `:119-121`).
    - Приёмка чужого магазина даёт 403, общее правило §1 — 404 ([AcceptanceService.java](../../../core/src/main/java/ru/storeops/core/fulfillment/application/AcceptanceService.java), `:67-70`).
    - История приёмок вне скоупа даёт 403 (`AcceptanceService.java`, `:98-100`).
    - Карточка акта вне скоупа даёт 403 ([ActService.java](../../../core/src/main/java/ru/storeops/core/fulfillment/application/ActService.java), `:60-62`). Три предыдущих места отступают от решения #288 «404 — не раскрываем существование».
    - Фильтр сети в договорах для менеджера подрядчика применяется, дока — «игнорируется» ([ContractService.java](../../../core/src/main/java/ru/storeops/core/contracting/application/ContractService.java), `:108-109`).
    - Чтение справочника по id идёт без скоупа: менеджер сети читает чужие магазин, оборудование и датчик по id (`StoreService.java`, `:87-91`; `EquipmentService.java`, `:80-84`; `SensorService.java`, `:83-87`), а дока — «видит только свою сеть» (стр. 107). Риск низкий: id — UUID.
    - **Исправление:** Одно решение на каждое место, затем тест, который его закрепляет. Про ADMIN и удаление запчасти — см. находку 2; про подрядчиков и ППР — находку 4.
    - **Если пропустить:** «Источник истины» описывает систему, которой нет; новые тесты закрепят произвольный вариант.

14. **Веб: два ролевых места без честного теста.**
    - Менеджер сети видит на карточке наряда диспетчерскую панель ([WorkOrderDetailsPage.tsx](../../../web/src/pages/WorkOrderDetailsPage.tsx), `:526-530`): все кнопки дают 403. Теста на эту роль нет. Нужно решить: гейтить панель или закрепить как есть.
    - Тест «колокольчик для всех ролей» проверяет только диспетчера ([AppLayout.test.tsx](../../../web/src/app/AppLayout.test.tsx), `:88-92`); код при этом верный — колокольчик рендерится без условия ([AppLayout.tsx](../../../web/src/app/AppLayout.tsx), `:119`).

### 2.3. Nice to have

15. **Эффекты без тестов.** Отмена SLA-таймеров при `close` ([WorkOrderService.java](../../../core/src/main/java/ru/storeops/core/ops/application/WorkOrderService.java), `:297`) и при отмене инцидента ([IncidentService.java](../../../core/src/main/java/ru/storeops/core/ops/application/IncidentService.java), `:135`). Ответ 400 при пустой причине отмены и при комментарии submit длиннее 2000. Ответ 404 по несуществующей SLA-политике (`PmPlanService.java`, `:210-217`). Пустые `storeIds` = вся сеть (`:126-128`).
16. **Списки ППР-планов и инцидентов молча подменяют фильтр.** Чужой `networkId` в запросе заменяется своим (`PmPlanService.java`, `:160-162`; `IncidentService.java`, `:196-197`), а не даёт пустой список, как у нарядов и магазинов (#80). Дока это не оговаривает.
17. **Хелперы выпуска токенов продублированы в пяти тестовых классах** (приложение H). Матричному тесту нужен один общий.

Около 60 более мелких частичных пробелов (нет позитива для ADMIN, нет 409 через API, правило проверено только на домене) построчно перечислены в приложениях D–F. Их закрывает матричный тест.

## 3. Варианты покрытия

| | A. Матрица «роль × эндпоинт» | B. Точечно в существующих классах | C. Дока как контракт |
|---|---|---|---|
| Что | Один E2E-класс с таблицей «эндпоинт × роль × свой/чужой → код» | ~80 тестов рядом с существующими, в ~15 классах | Машинно-читаемая таблица рядом с `roles.md`, тест строится из неё |
| Закрывает | Все ~270 запрещённых клеток, позитивы OPERATIONS_HEAD / ADMIN / NETWORK_MANAGER, 404 вне скоупа | Любые пробелы, включая эффекты из находки 15 | То же, что A, и не даёт доке отстать от тестов |
| Цена | 1 класс ~400–500 строк и сид ~150 строк, прогон за секунды | Большой diff, дорого на ревью | Парсер и ограничения на формат доки — для пилота лишнее |
| Слабость | Проверяет только код ответа, не эффекты | Запрещённые клетки закрываются неравномерно, новый эндпоинт снова голый | — |

**Рекомендация: A плюс короткий хвост B для эффектов. C не советую.**

- **A.** Токены выпускаются напрямую через `JwtTokenAdapter.issue`, без логина. Данные для матрицы создаёт ADMIN через API один раз на класс.
- **Страховка от забытых эндпоинтов.** Тест снимает список всех маршрутов приложения и падает, если эндпоинта нет в таблице.
- **Доказательство, что тесты живые.** Убрать OPERATIONS_HEAD из `OPS_MANAGEMENT_ROLES` — матрица должна стать красной.
- **Ограничения матрицы** (см. приложение G): тело запроса должно быть валидным, иначе 400 придёт раньше 403; id — существующими, иначе 404 придёт раньше 403; пользователь для пишущих команд должен быть в `app_user`.

## 4. Предлагаемая разбивка на задачи

По правилу «одна задача = один PR» ([development-workflow](../../development-workflow.md) §2.3).

| № | Тип | Содержание | Зависимость |
|---|---|---|---|
| 1 | bug | Датчик: перевес в чужую сеть (нахождение 1) — фикс и тест | — |
| 2 | bug | Удаление запчасти: скоуп (нахождение 2) — фикс и тест | Решение про ADMIN / OPERATIONS_HEAD |
| 3 | bug | `POST /api/pm-plans`: скоуп сети при создании (нахождение 3) | — |
| 4 | bug + решение | Чтение ППР-планов подрядчиками и директорами (нахождение 4) | Решение владельца |
| 5 | bug | `generate`: магазины вне сети плана (нахождение 5) | — |
| 6 | решение | `roles.md` ↔ код: 7 расхождений (нахождение 13) | Решение владельца; правки кода или доки |
| 7 | test | Матрица «роль × эндпоинт» (вариант A) | Спорные клетки — после задачи 6 |
| 8 | test | Эффекты без тестов (нахождение 15) | — |
| 9 | test (web) | Карточка наряда и колокольчик по 7 ролям (нахождение 14) | Решение про панель менеджера сети |

Порядок: задачи 1, 3, 5 (код однозначно неверен) → задача 7 (матрица станет страховкой для остальных фиксов) → задачи 2, 4, 6 (нужны решения) → задачи 8, 9.

## 5. Не проверено

- Браузерные сценарии `web/e2e`, `mobile/`, `scripts/dom-regression.sh`.
- `junit-jupiter-params` на тестовом класспасе (в локальном репозитории Maven есть); обычный цикл по ролям внутри `@Test` снимает вопрос.
- Содержательная сторона каждой ссылки на строки тестов: скрипт проверил, что файл и строка существуют и что код ответа стоит рядом, но не перечитывал ассерт.
- Поведение на живой системе: тесты не запускались.

---

## Приложение A. Матрица «команда × роль»: наряды, приёмка, визиты, акты, вложения

Заполнено 52 клетки из 161 (одна — только `smoke.sh`). По ролям: DISPATCHER 16/23, OPERATIONS_HEAD 0/23, NETWORK_MANAGER 3/23, STORE_DIRECTOR 5/23 (одна — только `smoke.sh`), CONTRACTOR_MANAGER 10/23, TECHNICIAN 15/23, ADMIN 3/23. Обозначения — в приложении I.

| № | Команда | Код (main) | D | OH | NM | SD | CM | T | A |
|---|---|---|---|---|---|---|---|---|---|
| 1 | create — `POST /api/work-orders` | `WorkOrderService:134` → `requireRole(OPS_MANAGEMENT_ROLES)` (`:71-72`: DISPATCHER, ADMIN, OPERATIONS_HEAD); NM/SD/CM/T → 403. `:161`, `:189` → `requireWorkOrderScope` (`:538-552`): вне своей сети/магазина → 404 | ✓ WorkOrderScopeE2ETest:258, :291; PmWorkOrderUniquenessE2ETest:120; ✗404 WorkOrderScopeE2ETest:242, :275; ✗409 OpsWorkOrderE2ETest:617; PmWorkOrderUniquenessE2ETest:48 | - | - | - | - | - | - |
| 2 | assign — `POST /api/work-orders/{id}/assign` | `WorkOrderService:200-203`: не-CM → `requireRole(OPS_MANAGEMENT_ROLES)`, то есть NM/SD/T → 403. CM (`:447-457`): чужой `contractorId` в теле → 403; чужой наряд или NEW без подрядчика → 404. `:206` скоуп сети/магазина → 404. `:207` договор не покрывает магазин → 403. `:208` техник не того подрядчика → 409. `:211` → `WorkOrder:115-118`: статус не NEW/REOPENED → 409 | ✓ OpsWorkOrderE2ETest:82; WorkOrderScopeE2ETest:68, :83; LifecycleE2eTest:187; ✗404 WorkOrderScopeE2ETest:55; ✗403 OpsWorkOrderE2ETest:129 (договор); ✗409 OpsWorkOrderE2ETest:116 (повтор) | - | - | - | ✓ OpsWorkOrderE2ETest:176; LifecycleE2eTest:337; ✗403 OpsWorkOrderE2ETest:145; ✗404 OpsWorkOrderE2ETest:159 (NEW); ✗409 OpsWorkOrderE2ETest:200 (техник) | ✗403 OpsWorkOrderE2ETest:103 | - |
| 3 | reassign — `POST /api/work-orders/{id}/reassign` | `WorkOrderService:226-231` — те же гейты, что assign. `:236` → `WorkOrder:141-145`: статус не ASSIGNED…IN_PROGRESS → 409. `:243` — визит → INTERRUPTED | ✓ OpsWorkOrderE2ETest:260, :287, :297; WorkOrderScopeE2ETest:112; VisitInterruptionE2ETest:86; ✗404 WorkOrderScopeE2ETest:98 | - | - | - | ✓ OpsWorkOrderE2ETest:222; ✗404 OpsWorkOrderE2ETest:246 | - | - |
| 4 | cancel — `POST /api/work-orders/{id}/cancel` | `WorkOrderService:251`: роль, NM/SD/CM/T → 403. `:253` скоуп → 404. `:255` → `WorkOrder:267-272`: статус → 409. Пустая причина → 400 на DTO (`CancelRequest:6`). `:259` визит прерывается, `:260` таймеры отменяются | ✓ OpsWorkOrderE2ETest:380; WorkOrderScopeE2ETest:135; VisitInterruptionE2ETest:143; ✗404 WorkOrderScopeE2ETest:124; ✗409 OpsWorkOrderE2ETest:389 | - | - | - | - | ✗403 OpsWorkOrderE2ETest:398 | - |
| 5 | close — `POST /api/work-orders/{id}/close` | `WorkOrderService:290`: роль, NM/SD/CM/T → 403. `:292` скоуп → 404. `:294` → `WorkOrder:254-257`: не ACCEPTED → 409. `:297` таймеры. `:298-303` инцидент → RESOLVED | ✓ LifecycleE2eTest:295; VisitInterruptionE2ETest:121; ✗404 WorkOrderScopeE2ETest:149; ✗409 WorkOrderScopeE2ETest:162; OpsWorkOrderE2ETest:371 | - | - | - | - | - | - |
| 6 | get — `GET /api/work-orders/{id}` | `WorkOrderService:310-314` — `require()`, любая роль. `:311` нет наряда → 404. `:312` → `:538-552`: чужой подрядчик, сеть или магазин → 404 | ✓ OpsWorkOrderE2ETest:407, :456; ✗404 OpsWorkOrderE2ETest:448 (нет наряда) | - | - | ✓ smoke.sh:436-437 (JUnit-теста нет) | ✗404 OpsWorkOrderE2ETest:578 | - | - |
| 7 | list — `GET /api/work-orders` | `WorkOrderService:317-328` + `applyReadScope` (`:558-575`). Любая роль. Подрядчику `contractorId` подменяется своим (`:560-565`). У внутреннего пользователя пустое пересечение скоупа с фильтром → пустой список (`:566-569`) | ✓ OpsWorkOrderE2ETest:68, :533; SecurityIntegrationTest:53 | - | ✓ OpsWorkOrderE2ETest:52 (своя сеть); чужой фильтр → пусто OpsWorkOrderE2ETest:59 | - | ✓ OpsWorkOrderE2ETest:563; фильтр перекрыт OpsWorkOrderE2ETest:571 | - | - |
| 8 | history — `GET /api/work-orders/{id}/history` | `WorkOrderService:331-335` — `require()`, нет наряда → 404, вне скоупа → 404 | ✓ OpsWorkOrderE2ETest:416; WorkOrderScopeE2ETest:182; SubmitCommentE2ETest:80; ✗404 WorkOrderScopeE2ETest:173 | - | - | - | ✓ WorkOrderScopeE2ETest:224; ✗404 WorkOrderScopeE2ETest:214 | ✓ WorkOrderScopeE2ETest:203; ✗404 WorkOrderScopeE2ETest:193 | - |
| 9 | acceptance, ACCEPTED — `POST /api/work-orders/{id}/acceptance` | `AcceptanceService:58` → `requireRole(STORE_DIRECTOR)`, остальные → 403. `:66` нет наряда → 404. `:67-70` чужой магазин → 403. `:76` → `WorkOrderService:383` `requireStoreDirector` (по БД) → 403. `:385` → `WorkOrder:226-229`: не SUBMITTED → 409. `:77` — акт DRAFT | - | - | - | ✓ AcceptanceActE2ETest:43 (мок порта); LifecycleE2eTest:275; VisitInterruptionE2ETest:114 (реальный); ✗403 AcceptanceActE2ETest:97 (чужой магазин) | - | ✗403 AcceptanceActE2ETest:110 | - |
| 10 | acceptance, REJECTED — тот же эндпоинт | То же (`AcceptanceService:81-84` → `WorkOrderService:392-404`). Пустой комментарий → 400 (`:62-65`) | - | - | - | ✓ AcceptanceActE2ETest:162 (мок порта); LifecycleE2eTest:326 (реальный); ✗400 AcceptanceActE2ETest:132 | - | - | - |
| 11 | acceptances history — `GET /api/work-orders/{id}/acceptances` | `AcceptanceService:95-102` — `require()`, нет наряда → 404. `:98-100` → `!WorkOrderAccess.canRead` даёт **403**: D/OH/A видят всё, NM — свою сеть, T — назначенные наряды, подрядчикские — своего подрядчика, SD — свой магазин | ✓ AcceptanceActE2ETest:199 | - | - | - | ✗403 AcceptanceActE2ETest:203 (чужой подрядчик) | ✓ AcceptanceActE2ETest:192 (назначенный) | - |
| 12 | acknowledge — `POST /api/work-orders/{id}/acknowledge` | `WorkOrderService:267` → `requireRole(TECHNICIAN)`, остальные → 403. `:268` нет наряда → 404. `:269` → `WorkOrder:168`: не назначенный техник → 403, скоуп наряда не проверяется. `:169-172` не ASSIGNED → 409. `:272` REACTION → MET | ✗403 OpsWorkOrderE2ETest:334 | - | - | - | - | ✓ OpsWorkOrderE2ETest:312; LifecycleE2eTest:194; VisitInterruptionE2ETest:282; ✗403 OpsWorkOrderE2ETest:324 (другой техник); ✗403 OpsWorkOrderE2ETest:341 (не назначен) | - |
| 13 | en-route — `POST /api/work-orders/{id}/en-route` | `WorkOrderService:279`: роль, остальные → 403. `:281` → `WorkOrder:181`: не назначенный техник → 403. `:182-185` не ACKNOWLEDGED → 409 | - | - | - | - | - | ✓ OpsWorkOrderE2ETest:352; LifecycleE2eTest:198; VisitInterruptionE2ETest:286; ✗403 OpsWorkOrderE2ETest:360 (NEW, не назначен) | - |
| 14 | check-in — `POST /api/work-orders/{id}/check-in` | `VisitService:94`: роль, остальные → 403. `:105-114` чужой `clientOperationId` → 403. `:117` → `WorkOrder:196-209`: в IN_PROGRESS выход **до** проверки актёра (`:197-199`); иначе не назначенный техник → 403, статус не EN_ROUTE/REOPENED → 409. `:119-121` есть активный визит → 409 | ✗403 CheckInE2ETest:168 | - | - | - | - | ✓ CheckInE2ETest:40; LifecycleE2eTest:207; VisitInterruptionE2ETest:295; ✗403 CheckInE2ETest:154 (стаб); ✗403 CheckInE2ETest:214 (чужой clientOperationId); ✗404 CheckInE2ETest:196 (стаб) | - |
| 15 | photos — `POST /api/visits/{visitId}/photos` | `VisitService:153`: роль, остальные → 403. `:154` нет визита → 404. `:155` → `:301-305`: не техник визита → 403. `:156` INTERRUPTED → 409. `:157-159` не IN_PROGRESS → 409 | - | - | - | - | - | ✓ VisitWorkE2ETest:40; LifecycleE2eTest:219; ✗403 VisitWorkE2ETest:114; ✗409 VisitWorkE2ETest:128 (завершён); ✗409 VisitInterruptionE2ETest:155 (прерван); ✗404 VisitWorkE2ETest:399 | - |
| 16 | checklist — `PUT /api/visits/{visitId}/checklist` | `VisitService:181`: роль → 403. `:182` → 404. `:183` → 403. `:184` INTERRUPTED → 409. `Visit:95` не IN_PROGRESS → 409 | - | - | - | - | - | ✓ VisitWorkE2ETest:170; ✗403 VisitWorkE2ETest:299; ✗409 VisitInterruptionE2ETest:163 (прерван); VisitTest:206 (домен) | - |
| 17 | add part — `POST /api/visits/{visitId}/parts` | `VisitService:197`: роль → 403. `:198` → 404. `:199` → 403. `:200` прерван → 409. `:201-203` не IN_PROGRESS → 409 | - | - | - | - | - | ✓ VisitWorkE2ETest:311; LifecycleE2eTest:238; ✗409 VisitInterruptionE2ETest:171 (прерван) | - |
| 18 | delete part — `DELETE /api/parts/{id}` | `VisitService:214` — `require()`. `:215-216` → 404. `:217-220`: не автор и не DISPATCHER → 403 (ADMIN и OH тоже). `:221-224`: наряд не в NEW…IN_PROGRESS → 409. Скоуп сети/магазина для DISPATCHER **не проверяется** (нахождение 2) | ✓ VisitWorkE2ETest:372; ✗404 VisitWorkE2ETest:390 | - | - | - | - | ✓ VisitWorkE2ETest:350 (автор); ✗403 VisitWorkE2ETest:363 (чужой); ✗409 VisitWorkE2ETest:382 (после submit) | - |
| 19 | submit — `POST /api/work-orders/{id}/submit` | `VisitService:238`: роль, остальные → 403. `:239-241`: нет активного визита этого техника → **409**. `:244-255`: гейт фото и чек-листа → 409. `:258` → `WorkOrder:212-222`. Комментарий длиннее 2000 → 400 на DTO (`SubmitRequest:7`) | ✗403 SubmitE2ETest:203 | - | - | - | - | ✓ SubmitE2ETest:100; LifecycleE2eTest:258; VisitInterruptionE2ETest:107; SubmitCommentE2ETest:75; ✗409 SubmitE2ETest:191 (другой техник); ✗409 SubmitE2ETest:56, SubmitE2ETest:77 (гейт) | - |
| 20 | act get — `GET /api/acts/{id}` | `ActService:57-64` — `require()`, нет акта → 404. `:60-62` `!canSee` (`:111-125`) даёт **403**: D/OH/A видят всё, подрядчикские — своего подрядчика, NM — свою сеть, SD — свой магазин | - | - | - | - | ✓ AcceptanceActE2ETest:265; ✗403 AcceptanceActE2ETest:271 (чужой) | - | ✗404 AcceptanceActE2ETest:275 (нет акта) |
| 21 | act list — `GET /api/acts` | `ActService:51-54` + `effectiveScope` (`:96-109`): D/OH/A — фильтр как есть, подрядчикские — свой подрядчик, NM — своя сеть, SD — свой магазин | ✓ AcceptanceActE2ETest:236 | - | ✓ AcceptanceActE2ETest:242 (не различает «своя сеть» и «все») | ✓ AcceptanceActE2ETest:253 | ✓ AcceptanceActE2ETest:218, AcceptanceActE2ETest:227 | - | - |
| 22 | act confirm — `POST /api/acts/{id}/confirm` | `ActService:71-72`: роль (ADMIN, DISPATCHER, OPERATIONS_HEAD, CONTRACTOR_MANAGER); NM/SD/T → 403. `:73` → 404. `:78-80`: CM с чужим актом → 404. `Act:79-82`: не DRAFT → 409 | ✓ AcceptanceActE2ETest:287; LifecycleE2eTest:288 | - | - | - | ✓ AcceptanceActE2ETest:351; ✗404 AcceptanceActE2ETest:377 | ✗403 AcceptanceActE2ETest:338 | ✓ AcceptanceActE2ETest:310; ✗409 AcceptanceActE2ETest:326 |
| 23 | attachment download — `GET /api/attachments/{id}` | `AttachmentService:43` — `require()`. `:44-45` → 404. `:53-56` → `WorkOrderAccess.canAccessAttachment` (`:49-64`) даёт 403. D/OH/A — любые, без скоупа сети. Подрядчикские — свой подрядчик, T — назначенный, SD — свой магазин, NM — всегда | ✓ VisitWorkE2ETest:142 | - | ✗403 VisitWorkE2ETest:149 | ✓ VisitWorkE2ETest:142 | ✓ VisitWorkE2ETest:138; ✗403 VisitWorkE2ETest:149 (чужой) | ✓ VisitWorkE2ETest:70; ✗403 VisitWorkE2ETest:149 (чужой подрядчик) | ✓ VisitWorkE2ETest:142; ✗404 VisitWorkE2ETest:157 |

## Приложение B. Матрица «команда × роль»: инциденты, ППР, аудит, пользователи, уведомления, вход

Заполнено 38 клеток из 154.

| № | Команда | Код (main) | D | OH | NM | SD | CM | T | A |
|---|---|---|---|---|---|---|---|---|---|
| 1 | `POST /api/incidents` | `IncidentService:87-113`. Роли `:88-89` (D/A/NM/SD), остальным 403. Магазин не найден → 404 `:93-94` — раньше проверки скоупа. SD чужой магазин → 403 `:169-171`. Сеть ≠ скоупу инициатора → 403 `:172-174` | ✓ OpsIncidentE2ETest:67; LifecycleE2eTest:174 | - | - | ✓ OpsIncidentE2ETest:77; ✗403 OpsIncidentE2ETest:64 | - | - | - |
| 2 | `POST /api/incidents/{id}/cancel` | `IncidentService:116-141`. Роли `:118` (D/A). Скоуп `:125` → `:177-189`: подрядчик 403, чужая сеть или магазин 404. Наряд не NEW/ASSIGNED → 409 `:126-129`. Статус инцидента → 409 (`Incident:59-66`) | ✓ OpsIncidentE2ETest:99, OpsIncidentE2ETest:116; ✗409 OpsIncidentE2ETest:136; скоуп: ✓ WorkOrderScopeE2ETest:346; ✗404 WorkOrderScopeE2ETest:334 | - | - | ✗403 OpsIncidentE2ETest:147 | - | - | - |
| 3 | `GET /api/incidents/{id}` | `IncidentService:143-151` → `requireReadScope` (`:177-189`). Роли не проверяются | ✓ OpsIncidentE2ETest:87 | - | - | - | - | - | - |
| 4 | `GET /api/incidents` | `IncidentService:153-164` → `applyReadScope` (`:191-199`). Подрядчик 403. `networkId`/`storeId` пользователя подменяют фильтр запроса | ✓ OpsPersistenceIntegrationTest:469 (сервис, без HTTP) | - | - | - | ✗403 OpsIncidentE2ETest:153 | - | - |
| 5 | `POST /api/pm-plans` | `PmPlanService:76-87`. Роли `:78` (D/A/OH). Сеть в теле против скоупа не проверяется (нахождение 3). Несуществующая SLA-политика → 404 `:210-217` | ✓ OpsPmPlanE2ETest:152 | - | - | - | - | ✗403 OpsPmPlanE2ETest:58 | ✓ ContractingApiTest:572, ContractingApiTest:72 |
| 6 | `PATCH /api/pm-plans/{id}` | `PmPlanService:89-104`. Роли `:91`. Чужая сеть → 404 (`loadInScope`, `:226-232`). Сеть в теле ≠ скоуп → 404 `:93-96` | ✓ OpsPmPlanE2ETest:71; скоуп: ✓ PmPlanScopeE2ETest:96; ✗404 PmPlanScopeE2ETest:85; ✗404 PmPlanScopeE2ETest:109 (сеть в теле) | - | - | - | - | - | - |
| 7 | `POST /api/pm-plans/{id}/archive` | `PmPlanService:106-113`. Роли `:108`; 404 через `loadInScope` | ✓ OpsPmPlanE2ETest:79; скоуп: ✓ PmPlanScopeE2ETest:142; ✗404 PmPlanScopeE2ETest:133 | - | - | - | - | - | - |
| 8 | `GET /api/pm-plans/{id}` | `PmPlanService:152-155`. Любой аутентифицированный, включая подрядчиков и SD (нахождение 4); 404 только при несовпадении `networkId` | ✓ OpsPmPlanE2ETest:44; скоуп: ✓ PmPlanScopeE2ETest:59; ✗404 PmPlanScopeE2ETest:50 | - | - | - | - | - | - |
| 9 | `GET /api/pm-plans` | `PmPlanService:157-167`. Любой аутентифицированный; фильтр подменяется сетью пользователя (нахождение 16) | - | - | - | - | - | - | - |
| 10 | `POST /api/pm-plans/{id}/generate` | `PmPlanService:119-131`. Роли `:121`; 404 через `loadInScope`; план не активен → 409 `:123-125`. Пустые `storeIds` → вся сеть `:126-128`. `storeIds` не проверяются на принадлежность сети (нахождение 5) | ✓ OpsPmPlanE2ETest:169, PmWorkOrderUniquenessE2ETest:144; ✗409 OpsPmPlanE2ETest:128; скоуп: ✓ WorkOrderScopeE2ETest:318; ✗404 WorkOrderScopeE2ETest:306 | - | - | - | - | - | - |
| 11 | `GET /api/audit` | `AuditQueryService:27-32`. Роли `:30` (A/D/OH), остальным 403. Критерии передаются как есть, скоупа нет; `networkId` — опциональный фильтр (`AuditSpecifications:27-29`) | ✓ AuditE2eTest:151 | ✓ AuditE2eTest:153 | - | - | - | ✗403 AuditE2eTest:155 | ✓ AuditE2eTest:150 |
| 12 | `GET /api/users` | `UserService:74-88`. CM с `contractorId` видит только своего подрядчика (фильтр подменяется `:82-84`). CM без `contractorId` → 403 `:78-80`. Остальные — `requireRole(A, D)` `:86` | ✓ UserManagementE2eTest:170 | - | - | - | ✓ UserManagementE2eTest:360, UserManagementE2eTest:367 | ✗403 UserManagementE2eTest:204 | ✓ UserManagementE2eTest:317, UserManagementE2eTest:375 |
| 13 | `GET /api/users/{id}` | `UserService:67-72`. Только A/D, остальным 403 (включая CM); нет пользователя → 404 | ✓ UserManagementE2eTest:185 | - | - | - | - | - | ✗404 UserManagementE2eTest:219 (позитива нет) |
| 14 | `POST /api/users` | `UserService:44-65`. Только ADMIN `:46`. Дубли username/email → 409 `:47-48`, `:121-133`. Инварианты → 409 (`User:227-244`). Пустые роли → **400** по bean-validation (`UserUpsert:32`), до домена | ✗403 UserManagementE2eTest:192 | - | - | - | - | - | ✓ UserManagementE2eTest:59, UserManagementE2eTest:78; ✗409 UserManagementE2eTest:65, UserManagementE2eTest:86, UserManagementE2eTest:124, UserManagementE2eTest:138; ✗400 UserManagementE2eTest:99, UserManagementE2eTest:111, UserManagementE2eTest:151 |
| 15 | `PATCH /api/users/{id}` | `UserService:90-119`. Только ADMIN `:92`. Self-edit не защищён `:101-114` | ✗403 UserManagementE2eTest:195 | - | - | - | - | - | ✓ UserManagementE2eTest:259, UserManagementE2eTest:280; ✓ UserManagementE2eTest:235 (статус не ассертится); ✗409 UserManagementE2eTest:297 |
| 16 | `POST /api/acts/{id}/confirm` | `ActService:69-93`. Роли `:71-72` (A/D/OH/CM). CM чужой акт → 404 `:78-80`. Не DRAFT → 409 `:81` | ✓ AcceptanceActE2ETest:287, LifecycleE2eTest:288; ✗400 AcceptanceActE2ETest:389 | - | - | - | ✓ AcceptanceActE2ETest:351; ✗404 AcceptanceActE2ETest:377 | ✗403 AcceptanceActE2ETest:338 | ✓ AcceptanceActE2ETest:310; ✗409 AcceptanceActE2ETest:326 |
| 17 | `GET /api/notifications` | `NotificationService:79-110`. Роли не проверяются; всё строго по `userId` | ✓ NotificationsApiE2ETest:77, NotificationsApiE2ETest:88 | - | - | - | - | ✓ LifecycleE2eTest:265; smoke.sh:473 | - |
| 18 | `GET /api/notifications/unread-count` | то же | ✓ NotificationsApiE2ETest:99 | - | - | - | - | - | - |
| 19 | `POST /api/notifications/{id}/read` | Чужое → 403 `:98-100`; нет такого → 404 `:96-97` | ✓ NotificationsApiE2ETest:112; ✗403 NotificationsApiE2ETest:123; ✗404 NotificationsApiE2ETest:134 | - | - | - | - | - | - |
| 20 | `POST /api/notifications/read-all` | то же | ✓ NotificationsApiE2ETest:141 | - | - | - | - | - | - |
| 21 | `GET /api/me` | `AuthController:41-44` → `SecurityContextCurrentUserPort:15-21`. Из JWT, без БД | - | - | ✓ AuthE2eTest:116 | - | - | - | ✓ AuthE2eTest:102 |
| 22 | `POST /auth/login` | `AuthService:33-54`. 401 в `:40`, `:44`, `:48` | Роль не нужна: ✓ AuthE2eTest:37; ✗401 AuthE2eTest:58, AuthE2eTest:70, AuthE2eTest:90, AuthE2eTest:123 | (роль не нужна) | (роль не нужна) | (роль не нужна) | (роль не нужна) | (роль не нужна) | (роль не нужна) |

## Приложение C. Матрица «эндпоинт × роль»: справочники и договоры

42 эндпоинта, заполнено 55 клеток из 294. Десять эндпоинтов без единого теста: S2, S4, E2, E3, X2, X4, Z2, C2, L2, L4. Из 102 клеток «запрещённая роль × команда только для ADMIN» покрыто 10; из 45 клеток «запрещённая роль × команда для NM и ADMIN» покрыта 1. Роли OH, SD и T не проверены ни разу. Без токена проверен только `POST /api/networks` → 401 (`DirectoryApiTest:160`).

| № | Эндпоинт | Код (main) | D | OH | NM | SD | CM | T | A |
|---|---|---|---|---|---|---|---|---|---|
| N1 | `POST /api/networks` | `NetworkService:47-54`: только ADMIN (`:48`), остальные 403; дубль code → 409 (`:49-51`) | - | - | ✗403 DirectoryApiTest:153 | - | - | - | ✓ DirectoryApiTest:131; ✗409 DirectoryApiTest:146 |
| N2 | `PATCH /api/networks/{id}` | `NetworkService:56-65`: только ADMIN (`:58`); 404; дубль code → 409 | - | - | - | - | - | - | ✓ DirectoryApiTest:184 |
| N3 | `POST /api/networks/{id}/archive` | `NetworkService:85-99`: только ADMIN (`:87`); 404; 409 при активных магазинах (`:89-94`); идемпотентно | - | - | - | - | - | - | ✓ DirectoryApiTest:298; ✗409 DirectoryApiTest:305 |
| N4 | `GET /api/networks/{id}` | `NetworkService:67-71`: любой аутентифицированный, без скоупа (NM по чужому id получает 200) | ✓ DirectoryApiTest:166 | - | - | - | - | - | ✗404 DirectoryApiTest:177 |
| N5 | `GET /api/networks` | `NetworkService:73-82`: любой; скоуп по claim `network_id` (`:78`), не по роли NM | ✓ DirectoryApiTest:204, DirectoryApiTest:284 | - | ✓ DirectoryApiTest:274 (только своя) | - | - | - | ✓ DirectoryApiTest:233 |
| S1 | `POST /api/stores` | `StoreService:57-69`: `assertNetworkScope` (`:59`, `:132-139`) допускает ADMIN и NM; остальные 403; NM с чужой сетью → 403 (`:134-137`); сеть или зона не найдены → 404 (`:60-61`); дубль code в сети → 409 (`:62-64`) | - | - | ✓ DirectoryApiTest:326; ✗403 DirectoryApiTest:340 | - | - | - | ✓ DirectoryApiTest:98 (хелпер); ✗409 DirectoryApiTest:360; ✗404 DirectoryApiTest:368 |
| S2 | `PATCH /api/stores/{id}` | `StoreService:71-85`: `load` → 404 (`:73`) раньше проверки роли; скоуп по старой (`:75`) и новой (`:76`) сети; NM с любой чужой → 403; остальные 403; дубль → 409 | - | - | - | - | - | - | - |
| S3 | `POST /api/stores/{id}/archive` | `StoreService:118-130`: `load`, затем скоуп (`:121`); каскадная архивация оборудования ACTIVE/UNDER_REPAIR (`:126-127`, `EquipmentRepositoryAdapter:87-96`) | - | - | - | - | - | - | ✓ DirectoryApiTest:579 |
| S4 | `GET /api/stores/{id}` | `StoreService:87-91`: любой, без скоупа | - | - | - | - | - | - | - |
| S5 | `GET /api/stores` | `StoreService:93-111`: любой; скоуп по claim; чужой `networkId` → пустая страница (`:102-105`) | ✓ DirectoryApiTest:388, DirectoryApiTest:449 | - | ✓ DirectoryApiTest:423; чужой фильтр → пусто DirectoryApiTest:441 | - | - | - | - |
| E1 | `POST /api/equipment` | `EquipmentService:51-62`: `loadStore` → 404 (`:53`) раньше роли; скоуп сети магазина (`:54`, `:108-115`); магазин архивирован → 409 (`:55`); дубль code в магазине → 409 (`:56`); дубль QR → 409 (`:57`). QR уникален глобально (`V1:55`), code — в магазине (`V1:62`) | - | - | ✗403 DirectoryApiTest:576 (чужой магазин) | - | - | - | ✓ DirectoryApiTest:107 (хелпер); ✗409 DirectoryApiTest:549, DirectoryApiTest:557 |
| E2 | `PATCH /api/equipment/{id}` | `EquipmentService:64-78`: скоуп старого магазина (`:68`) и нового (`:70`); прочие 403; 409 на дубликаты | - | - | - | - | - | - | - |
| E3 | `POST /api/equipment/{id}/archive` | `EquipmentService:99-106`: скоуп (`:103`); идемпотентно | - | - | - | - | - | - | - (косвенно каскад `DirectoryApiTest:593`) |
| E4 | `GET /api/equipment/{id}` | `EquipmentService:80-84`: любой, без скоупа | - | - | - | - | - | - | ✓ DirectoryApiTest:593 |
| E5 | `GET /api/equipment` | `EquipmentService:86-96`: любой; скоуп по claim через подзапрос (`StoreScopes:22-29`) | ✓ DirectoryApiTest:494 | - | ✓ DirectoryApiTest:469; чужой фильтр → пусто DirectoryApiTest:486 | - | - | - | - |
| X1 | `POST /api/sensors` | `SensorService:53-66`: 404 (`:55`) и оба 409 (`:56-57`) срабатывают раньше проверки роли; затем скоуп (`:58`, `:134-141`); дубль code на оборудовании → 409 (`:59-61`, `V1:79`) | - | - | - | - | - | - | ✓ DirectoryApiTest:638, DirectoryApiTest:658; ✗409 DirectoryApiTest:621, DirectoryApiTest:644 |
| X2 | `PATCH /api/sensors/{id}` | `SensorService:68-81`: скоуп только старого магазина (`:71`); новое оборудование и магазин скоупом не проверяются (`:72-74`) — нахождение 1 | - | - | - | - | - | - | - |
| X3 | `POST /api/sensors/{id}/archive` | `SensorService:105-114`: скоуп (`:108`) | ✗403 DirectoryApiTest:811 | - | ✓ DirectoryApiTest:790; ✗403 DirectoryApiTest:787 | - | - | - | ✓ DirectoryApiTest:765; ✗404 DirectoryApiTest:796 |
| X4 | `GET /api/sensors/{id}` | `SensorService:83-87`: любой, без скоупа | - | - | - | - | - | - | - |
| X5 | `GET /api/sensors` | `SensorService:89-98`: скоуп по claim | ✓ DirectoryApiTest:532, DirectoryApiTest:666 | - | ✓ DirectoryApiTest:515; чужой фильтр → пусто DirectoryApiTest:524 | - | - | - | - |
| Z1 | `POST /api/service-zones` | `ServiceZoneService:38-43`: только ADMIN (`:40`) | - | - | ✗403 DirectoryApiTest:694 | - | - | - | ✓ DirectoryApiTest:687 |
| Z2 | `PATCH /api/service-zones/{id}` | `ServiceZoneService:45-51`: только ADMIN (`:47`) | - | - | - | - | - | - | - |
| Z3 | `POST /api/service-zones/{id}/archive` | `ServiceZoneService:70-85`: только ADMIN (`:72`); 404; 409 при активных магазинах (`:74-80`) | ✗403 DirectoryApiTest:753 | - | ✗403 DirectoryApiTest:754 | - | - | - | ✓ DirectoryApiTest:719; ✗404 DirectoryApiTest:743 |
| Z4 | `GET /api/service-zones/{id}` | `ServiceZoneService:53-57`: любой, без скоупа | - | - | - | - | - | - | ✓ DirectoryApiTest:731 |
| Z5 | `GET /api/service-zones` | `ServiceZoneService:59-64`: любой, без скоупа | - | - | - | - | ✓ DirectoryApiTest:678 | - | - |
| K1 | `POST /api/contractors` | `ContractorService:45-54`: только ADMIN (`:47`); дубль ИНН → 409 (`:48-50`, `V1:88`) | - | - | ✗403 ContractingApiTest:180 | - | - | - | ✓ ContractingApiTest:166; ✗409 ContractingApiTest:173 |
| K2 | `PATCH /api/contractors/{id}` | `ContractorService:56-66`: только ADMIN (`:58`); дубль ИНН → 409 | - | - | - | - | - | - | ✓ ContractingApiTest:229 |
| K3 | `POST /api/contractors/{id}/archive` | `ContractorService:93-109`: только ADMIN (`:95`); 409 при договорах DRAFT/ACTIVE (`:97-104`, `ContractJpaRepository:13-17`) | - | - | - | - | - | - | ✓ ContractingApiTest:248; ✗409 ContractingApiTest:248 |
| K4 | `GET /api/contractors/{id}` | `ContractorService:68-76`: любой; пользователь подрядчика по чужому id → 404 (`:72-74`) | - | - | - | - | ✓ ContractingApiTest:206; ✗404 ContractingApiTest:212 | - | - |
| K5 | `GET /api/contractors` | `ContractorService:78-90`: любой; пользователь подрядчика получает только своего, фильтры `zoneId`, `networkId`, `status` не применяются (`:82-87`) | ✓ ContractingApiTest:472 | - | - | - | ✓ ContractingApiTest:217 (без фильтров) | - | - |
| C1 | `POST /api/contracts` | `ContractService:56-67`: только ADMIN (`:58`); подрядчик не найден → 404, архивирован → 409 (`:143-149`); дубль (сеть, номер) → 409 (`:60-62`, `V1:121`) | ✗403 ContractingApiTest:445 | - | - | - | - | - | ✓ ContractingApiTest:362, ContractingApiTest:72; ✗409 ContractingApiTest:299, ContractingApiTest:312 |
| C2 | `PATCH /api/contracts/{id}` | `ContractService:69-88`: только ADMIN (`:71`); смена подрядчика или сети вне DRAFT → 409 (`:73-78`) | - | - | - | - | - | - | - |
| C3 | `PUT /api/contracts/{id}/zones` | `ContractService:113-120`: только ADMIN (`:116`) | - | - | - | - | - | - | ✓ ContractingApiTest:336 |
| C4 | `POST /api/contracts/{id}/activate` | `ContractService:123-132`: только ADMIN (`:125`) до `load`; истёкший срок → 409; не DRAFT или без зон → 409 (`Contract:79-89`) | - | - | ✗403 ContractingApiTest:452 | - | - | - | ✓ ContractingApiTest:344; ✗409 ContractingApiTest:329, ContractingApiTest:350, ContractingApiTest:374 |
| C5 | `POST /api/contracts/{id}/terminate` | `ContractService:135-141`: только ADMIN (`:137`) | - | - | - | - | - | - | ✓ ContractingApiTest:386, ContractingApiTest:256 |
| C6 | `GET /api/contracts/{id}` | `ContractService:90-98`: любой; пользователь подрядчика по чужому → 404 (`:94-96`) | - | - | - | - | ✗404 ContractingApiTest:434 | - | - |
| C7 | `GET /api/contracts` | `ContractService:100-111`: любой; у пользователя подрядчика `contractorId` подменяется своим (`:105-107`), а `networkId` и `status` применяются как есть (`:109`, `ContractRepositoryAdapter:80-88`) | ✓ ContractingApiTest:408 | - | - | - | ✓ ContractingApiTest:425 | - | ✓ ContractingApiTest:280 (хелпер) |
| L1 | `POST /api/sla-policies` | `SlaPolicyService:43-54`: только ADMIN (`:45`); дубль code → 409 (`:46-49`, `V1:99`) | - | - | - | - | ✗403 ContractingApiTest:526 | - | ✓ ContractingApiTest:495; ✗409 ContractingApiTest:504 |
| L2 | `PATCH /api/sla-policies/{id}` | `SlaPolicyService:56-67`: только ADMIN (`:58`); дубль code → 409 | - | - | - | - | - | - | - |
| L3 | `POST /api/sla-policies/{id}/archive` | `SlaPolicyService:86-101`: только ADMIN (`:88`); 409 при активных ППР-планах (`:90-96`, `PmPlanRepositoryAdapter:58-62`) | - | - | ✗403 ContractingApiTest:604 | - | ✗403 ContractingApiTest:603 | - | ✓ ContractingApiTest:574; ✗404 ContractingApiTest:592 |
| L4 | `GET /api/sla-policies/{id}` | `SlaPolicyService:69-73`: любой, без скоупа | - | - | - | - | - | - | - |
| L5 | `GET /api/sla-policies` | `SlaPolicyService:75-80`: любой, без скоупа | ✓ ContractingApiTest:546, ContractingApiTest:559 | - | - | - | - | - | - |

## Приложение D. Неролевые инварианты: наряды и исполнитель

113 утверждений: 44 COVERED, 44 PARTIAL, 21 GAP, 4 «дока ≠ код».

| ID | Утверждение `roles.md` (стр.) | Код (main) | Тест — что проверяется | Вердикт | Чего не хватает |
|---|---|---|---|---|---|
| **Создание, стр. 42** | | | | | |
| C1 | Разрешены D/OH/A | `WorkOrderService:71-72`, `:134` | позитив только D: `WorkOrderScopeE2ETest:258, :291` | PARTIAL | нет тестов с OH и A |
| C2 | NM/SD/CM/T → 403 | `:134` | — | GAP | ни одного теста на 403 (стр. 96 «NM не создаёт вручную» тоже не проверена) |
| C3 | INCIDENT требует incidentId | `:142-144` → 409 | ✗409 `OpsWorkOrderE2ETest:617` | COVERED | — |
| C4 | Инцидент без наряда | `:148-150` → 409 | — | GAP | — |
| C5 | Тот же магазин | `:151-153` → 409 | — | GAP | — |
| C6 | Инцидент не найден → 404 | `:145-146` | — | GAP | — |
| C7 | PM: магазин в сети плана | `:180`, `:520-526` → 409 | — | GAP | — |
| C8 | PM: нет активного наряда на пару, иначе 409 | `:181-184` | ✗409 `PmWorkOrderUniquenessE2ETest:41-55` и счётчик строк | COVERED | — |
| C9 | Результат в скоупе инициатора, иначе 404 | `:161`, `:189`, `:538-552` | ✗404 `WorkOrderScopeE2ETest:242, :275`; позитив `:258, :291` | PARTIAL | только DISPATCHER с `networkId`; нет скоупа магазина, OH, A |
| **Assign, стр. 43** | | | | | |
| A1 | Разрешены D/OH/A | `:200-203` | ✓ D `OpsWorkOrderE2ETest:82` | PARTIAL | OH, A |
| A2 | NM/SD/T → 403 | `:201-203` | ✗403 T `OpsWorkOrderE2ETest:103` | PARTIAL | NM, SD |
| A3 | Статус NEW/REOPENED | `WorkOrder:115-118` | ✗409 `OpsWorkOrderE2ETest:116`; `WorkOrderDomainTest:169-195`; REOPENED → ASSIGNED `:160-166`, `OpsWorkOrderE2ETest:176`, `LifecycleE2eTest:337` | COVERED | — |
| A4 | Повторный assign → 409 «через reassign» | `:115-118` | `OpsWorkOrderE2ETest:107-119` с текстом | COVERED | — |
| A5 | Договор не покрывает магазин → 403 | `:207`, `:438-443` | ✗403 `OpsWorkOrderE2ETest:129-131`; `OpsPersistenceIntegrationTest:325-328` | COVERED | отдельного теста для CM нет (общий код) |
| A6a | Техник другого подрядчика отклоняется | `:208`, `:459-473` → 409 | ✗409 `OpsWorkOrderE2ETest:200-202`; `OpsPersistenceIntegrationTest:338-340` | COVERED | — |
| A6b | Техник неактивный или несуществующий | `:463-472` → 409 | — | GAP | не проверено; `technicianId=null` допускается — только косвенно (`OpsWorkOrderE2ETest:209-214`) |
| A7 | Заводятся SLA-дедлайны | `:210-213` | `OpsPersistenceIntegrationTest:170-181` точные значения и 3 таймера; `OpsWorkOrderE2ETest:87-91` | COVERED | — |
| A8 | Все SLA-флаги сбрасываются | `WorkOrder:128-130` | домен `WorkOrderSlaFlagsDomainTest:107-121` | PARTIAL | через сервис или API для assign не проверено (только reassign) |
| **Reassign, стр. 44** | | | | | |
| R1 | Разрешены D/OH/A (+CM) | `:226-228` | ✓ D `OpsWorkOrderE2ETest:260`; ✓ CM `:222` | PARTIAL | нет ни одного ✗403 (NM, SD, T); нет OH и A |
| R2 | Статус ASSIGNED…IN_PROGRESS | `WorkOrder:141-145` | `WorkOrderDomainTest:200-208`, `:225-238` | PARTIAL | нет ✗409 через API |
| R3 | Наряд → ASSIGNED | `:236` | `OpsWorkOrderE2ETest:260-261` | COVERED | — |
| R4 | SLA-дедлайны от now | `:235-239` | — | GAP | значения дедлайнов после reassign не ассертятся |
| R5 | Флаги сбрасываются | `WorkOrder:158-160` | `SlaFlagsResetIntegrationTest:187-190` реальный порт и БД; домен `:73-87` | COVERED | — |
| R6 | Окно перезаписывается только парой from+to | `WorkOrder:150-153` | `OpsWorkOrderE2ETest:266-304`; `WorkOrderDomainTest:211-222` | PARTIAL | только from без to — нет |
| R7 | Активный визит → INTERRUPTED | `:243` | `VisitInterruptionE2ETest:91-93` | COVERED | только для DISPATCHER; в ops-тестах порт заглушен (`OpsFakePortsConfig:227-232`) |
| **Cancel, стр. 45** | | | | | |
| X1 | Разрешены D/OH/A | `:251` | ✓ D `OpsWorkOrderE2ETest:380` | PARTIAL | OH, A |
| X2 | NM/SD/CM/T → 403 | `:251` | ✗403 T `:398` | PARTIAL | NM, SD, CM |
| X3 | Статус NEW…IN_PROGRESS | `WorkOrder:267-272` | API `:380-382`; домен `WorkOrderDomainTest:456-463` | COVERED | — |
| X4 | SUBMITTED и позже → 409 | `:267-272` | домен `:466-472`; API `OpsWorkOrderE2ETest:389` (повторная отмена) | COVERED | через API только CANCELLED |
| X5 | Причина обязательна, иначе 400 | `CancelRequest:6` | домен `WorkOrderDomainTest:475-477` (DRV, через API недостижимо) | GAP | нет HTTP-теста с пустой reason → 400 |
| X6 | SLA-таймеры отменяются | `:260` | `OpsPersistenceIntegrationTest:247-248` | COVERED | — |
| X7 | Активный визит прерывается | `:259` | `VisitInterruptionE2ETest:146-148` | COVERED | — |
| **Close, стр. 46** | | | | | |
| L1 | Разрешены D/OH/A | `:290` | `LifecycleE2eTest:295`; `VisitInterruptionE2ETest:121` | PARTIAL | OH, A |
| L2 | NM/SD/CM/T → 403 | `:290` | — | GAP | ни одного теста |
| L3 | Статус ACCEPTED | `WorkOrder:254-257` | ✗409 `OpsWorkOrderE2ETest:371`, `WorkOrderScopeE2ETest:162`; домен `:445-451` | COVERED | — |
| L4 | Подтверждение акта не требуется | — | `VisitInterruptionE2ETest:110-122` accept → close без confirm | COVERED | косвенно |
| L5 | SLA-таймеры отменяются | `:297` | — | GAP | cancelAll после close не ассертится (`OpsPersistenceIntegrationTest:198-200` проверяет только markMet) |
| L6 | Инцидент → RESOLVED | `:298-303` | `LifecycleE2eTest:299-303`; `OpsPersistenceIntegrationTest:205-207` | COVERED | — |
| **Чтение, стр. 47, 146, 168** | | | | | |
| RD1 | Любой аутентифицированный | `:310`, `:317`, `:331` | D, CM, T; NM только list | PARTIAL | нет карточки для NM, SD, T, OH, A |
| RD2 | Чужая сеть/магазин → 404 | `:538-552` | history: D-скоуп ✗404 `WorkOrderScopeE2ETest:173`, CM `:214`, T `:193`; get: CM `OpsWorkOrderE2ETest:578` | PARTIAL | ветка `storeId` (`:549-551`) не покрыта вовсе; get для SD и NM, get-скоуп для D |
| RD3 | Чужой фильтр → пустой список | `:566-569` | NM + чужая сеть `OpsWorkOrderE2ETest:56-61` | PARTIAL | фильтр магазина не проверен |
| RD4 | Список CM принудительно фильтруется | `:560-565` | `OpsWorkOrderE2ETest:562-573` | COVERED | — |
| RD5 | Список T = подрядчик + назначенные | `:560-565` | — | GAP | нет ни одного теста списка техника |
| **Запчасть, стр. 48, 166** | | | | | |
| P1 | DISPATCHER или автор; остальные 403 | `VisitService:217-220` | ✓ `VisitWorkE2ETest:350`, `:372`; ✗403 `:363` | PARTIAL | нет ✗403 для A, OH, NM, SD, CM |
| P2 | Только до submit | `:221-224` | ✗409 `VisitWorkE2ETest:376-383` | PARTIAL | только SUBMITTED |
| P3 | Скоуп инициатора (§1, стр. 12) | `VisitService:213-226` — скоупа нет | — | DOC≠CODE | скоуп-диспетчер может удалить запчасть в чужой сети (нахождение 2) |
| **Акты и вложения, стр. 66, 67, 109, 114, 115, 133, 147, 149, 169** | | | | | |
| F1 | Подтверждают D/OH/A | `ActService:71-72` | ✓ `AcceptanceActE2ETest:287`, `:310` | PARTIAL | OH |
| F2 | CM подтверждает свой акт | `:74-81` | ✓ `:351` | COVERED | — |
| F3 | NM, SD, T → 403 | `:71-72` | ✗403 T `:338` | PARTIAL | NM (стр. 115), SD (стр. 133) |
| F4 | Чужой акт CM → 404 | `:78-80` | ✗404 `:377` | COVERED | — |
| F5 | Строго DRAFT | `Act:79-82` | ✗409 `:326`; `ActTest:90-97` | COVERED | — |
| AT1 | Вложения: D/OH/A любые | `WorkOrderAccess:50-52` | ✓ `VisitWorkE2ETest:138-142` | PARTIAL | OH |
| AT2 | NM всегда 403 | `:49-64` | ✗403 `VisitWorkE2ETest:146-149` (NM той же сети) | COVERED | — |
| AT3 | SD: свой магазин ✓, чужие 403 | `:59-62` | ✓ `VisitWorkE2ETest:138-142` | PARTIAL | нет ✗403 для чужого магазина |
| AT4 | CM: свой подрядчик | `:53-55` | ✓ `VisitWorkE2ETest:138-142`; ✗403 `:146-149` | COVERED | — |
| AT5 | T: назначенный или свой подрядчик | `:53-58` | ✓ `VisitWorkE2ETest:68-72`; ✗403 `:146-149` | PARTIAL | «свой подрядчик, но не назначенный» не проверен |
| N1 | NM читает акты своей сети | `ActService:102-103`, `:118-120` | list `AcceptanceActE2ETest:240-243` | PARTIAL | ассерт не различает скоуп и «все»; get для NM не проверен |
| **OPERATIONS_HEAD, стр. 77, 80** | | | | | |
| OH1 | Весь флоу наряда идентичен D | `WorkOrderService:71-72` | — | GAP | роль отсутствует в ops, fulfillment и e2e-тестах |
| OH2 | Подтверждает акты | `ActService:71-72` | — | GAP | — |
| **NETWORK_MANAGER, стр. 97, 99, 100** | | | | | |
| N2 | Читает наряды своей сети | `:558-575` | list `OpsWorkOrderE2ETest:50-53` | PARTIAL | get и history не проверены |
| N3 | Чужая сеть → 404 | `:546-548` | — | GAP | — |
| N4 | Нет assign/reassign/cancel/close | `:201-203`, `:226-228`, `:251`, `:290` | — | GAP | — |
| N5 | Нет приёмки | `AcceptanceService:58` | — | GAP | — |
| **STORE_DIRECTOR, стр. 127–135** | | | | | |
| S1 | Инцидент только свой `storeId`, иначе 403 | `IncidentService:169-171` | ✗403 `OpsIncidentE2ETest:64`; ✓ `:77` | COVERED | — |
| S2 | Приёмка: роль SD, остальные 403 | `AcceptanceService:58` | ✗403 T `AcceptanceActE2ETest:110` | PARTIAL | D, OH, A, NM, CM |
| S3 | Двойная проверка по БД | `WorkOrderService:508-518` | `OpsPersistenceIntegrationTest:311-315` тип исключения | PARTIAL | сервисный уровень, не HTTP-код |
| S4 | Только свой магазин | `AcceptanceService:67-70` → 403 | ✗403 `AcceptanceActE2ETest:97` | COVERED | код 403 докой не оговорён (нахождение 13) |
| S5 | Только после submit, иначе 409 | `WorkOrder:226-229` | API ✗409 только со стабом `AcceptanceActE2ETest:76-83`; домен `WorkOrderDomainTest:400-406` | PARTIAL | нет сквозного теста с реальным портом |
| S6 | Акт DRAFT, номер ACT-YYYY-NNNNNN | `AcceptanceService:105-113` | `AcceptanceActE2ETest:55-63`; `LifecycleE2eTest:278-282`; `RealWorkOrderPortIntegrationTest:137-141` | COVERED | — |
| S7 | REJECTED требует комментарий, иначе 400 | `:62-65` | ✗400 `AcceptanceActE2ETest:125-152` | COVERED | — |
| S8 | REJECTED → REOPENED, акта нет | `WorkOrder:238-250` | `LifecycleE2eTest:326-330` | COVERED | — |
| S9 | RESOLUTION-дедлайн от now | `WorkOrderService:396-403` | `OpsPersistenceIntegrationTest:228-235` | COVERED | — |
| S10 | `resolutionBreached` сбрасывается | `WorkOrder:246` | `SlaFlagsResetIntegrationTest:218-220`; домен `:126-137` | COVERED | — |
| S11 | История приёмок через `canRead` | `AcceptanceService:95-102` | T ✓, D ✓, чужой CM ✗403 `AcceptanceActE2ETest:192-203` | PARTIAL | SD не проверен |
| S12 | SD читает свой магазин, чужой → 404 | `:538-552` | get ✓ только `smoke.sh:436-437` | GAP | в JUnit-тестах ни одного; list и 404 не проверены |
| S13 | SD не подтверждает акты | `ActService:71-72` | — | GAP | — |
| S14 | SD читает акты своего магазина | `:104-105`, `:121-123` | list `AcceptanceActE2ETest:252-255` | PARTIAL | get не проверен |
| S15 | SD нет флоу наряда | `:134`, `:201-203`, `:251`, `:290`, `VisitService:94` | — | GAP | ни одного ✗403 для SD |
| S16 | Уведомление «Наряд закрыт» | `NotificationRule` | `NotificationFlowIntegrationTest:113-119` | COVERED | детально — приложение E, 197e |
| **CONTRACTOR_MANAGER, стр. 145–153** | | | | | |
| M1 | assign: чужой `contractorId` → 403 | `WorkOrderService:451-453` | ✗403 `OpsWorkOrderE2ETest:145`; `smoke.sh:306-310` | PARTIAL | для reassign ✗403 не проверен |
| M2 | Чужой наряд или NEW без подрядчика → 404 | `:454-456` | assign NEW `:159`; reassign чужой `:246` | PARTIAL | ✗404 на reassign может проходить через `:231`, а не через подрядный скоуп |
| M3 | Те же инварианты: договор | `:207`, `:232` | только для D | PARTIAL | — |
| M4 | SLA-дедлайны и сброс флагов | `:210`, `:235` | `:180` только `isNotEmpty` | PARTIAL | — |
| M5 | INTERRUPTED при reassign | `:243` | — | PARTIAL | — |
| M6 | Список принудительно по своему `contractorId` | `:560-565` | `OpsWorkOrderE2ETest:562-573` | COVERED | — |
| M7 | Чужое → 404 | `:538-545` | get `OpsWorkOrderE2ETest:578`, history `WorkOrderScopeE2ETest:214`; свой history ✓ `:224` | PARTIAL | get своего наряда не проверен |
| M8 | Подтверждает свой акт, чужой → 404 | `ActService:74-80` | ✓ `AcceptanceActE2ETest:351`; ✗404 `:377` | COVERED | — |
| M9 | Вложения своего подрядчика | `WorkOrderAccess:53-55` | `VisitWorkE2ETest:138-142` | COVERED | — |
| M10 | Нет создания, cancel, close, приёмки | `:134`, `:251`, `:290`; `AcceptanceService:58` | — | GAP | ни одного ✗403 для CM |
| **TECHNICIAN, стр. 157–171** | | | | | |
| T1 | Все команды только назначенному, иначе 403 | `WorkOrder:328-332`; `VisitService:301-305` | acknowledge, en-route, photos, checklist ✗403 | PARTIAL | исключения — T5, T11 |
| T2 | acknowledge: статус ASSIGNED | `WorkOrder:169-172` | домен `WorkOrderDomainTest:268-277` | PARTIAL | нет ✗409 через API |
| T3 | REACTION → MET | `WorkOrderService:272` | `OpsWorkOrderE2ETest:315` | COVERED | — |
| T4 | check-in: статус EN_ROUTE/REOPENED | `WorkOrder:201-204` | домен `:311-354` | PARTIAL | API только со стабом `CheckInE2ETest:145-158`, `:186-197`; реальный порт — только позитив |
| T5 | check-in: не назначенный техник → 403 | `WorkOrder:197-200`; `VisitService:119-121` | домен `:342-344` только EN_ROUTE | DOC≠CODE + GAP | в IN_PROGRESS проверка актёра пропускается → 409 (нахождение 13); теста нет |
| T6 | source GPS / MANUAL; `accuracyM` только с GPS | `VisitService:99-102` | ✗400 `CheckInE2ETest:262-288`; ✓ `:222-259` | COVERED | — |
| T7 | Нет активного визита иначе 409 | `VisitService:119-121` | ✗409 `CheckInE2ETest:125-142` (мок порта) | PARTIAL | с реальным портом только косвенно (`VisitInterruptionE2ETest:95-98`) |
| T8 | Повтор без `clientOperationId` → 409; с тем же → 200 | `:104-114` | ✗409 `CheckInE2ETest:125-142`; ✓ `:98-122` | COVERED | — |
| T9 | Геозона считается, не блокирует | `Visit.checkIn` | `CheckInE2ETest:63-95`; `VisitTest:23-54`; `GeoCheckTest` | COVERED | — |
| T10 | ARRIVAL → MET | `WorkOrderService:359` | `OpsPersistenceIntegrationTest:199` | COVERED | — |
| T11 | submit: не назначенный техник → 403 | `VisitService:239-241` → 409 | ✗409 `SubmitE2ETest:187-192` | DOC≠CODE | 409 вместо 403 (нахождение 13) |
| T12 | submit: статус IN_PROGRESS и активный визит | `WorkOrder:214-217` | домен `:375-384` | PARTIAL | через API с реальным портом только позитив |
| T13 | Гейт: ≥1 PHOTO_BEFORE и ≥1 PHOTO_AFTER | `VisitService:246-251` | ✗409 `SubmitE2ETest:49-65` | COVERED | — |
| T14 | Гейт: чек-лист по шаблону | `:252` | ✗409 `SubmitE2ETest:68-81`, `:157-176` | COVERED | — |
| T15 | Комментарий ≤ 2000 | `SubmitRequest:7` | — | GAP | нет теста на 2001 символ → 400 |
| T16 | Комментарий в истории (#286) | `WorkOrder:220` | `SubmitCommentE2ETest:66-90` реальный порт | COVERED | — |
| T17 | RESOLUTION → MET; визит → COMPLETED | `WorkOrderService:376`; `VisitService:260` | `OpsPersistenceIntegrationTest:200`; `SubmitE2ETest:131-133` | COVERED | — |
| T18 | Фото: техник визита, IN_PROGRESS, не INTERRUPTED | `VisitService:153-159` | ✗403 `VisitWorkE2ETest:109-115`; ✗409 `:118-129`, `VisitInterruptionE2ETest:151-156` | PARTIAL | нет ✗403 для ролей не-техник |
| T19 | Чек-лист: техник визита, не INTERRUPTED | `:181-184` | ✗403 `VisitWorkE2ETest:294-300`; ✗409 `VisitInterruptionE2ETest:159-164`; `VisitTest:199-207` | PARTIAL | нет ✗403 для ролей не-техник |
| T20 | Запчасти: техник визита, IN_PROGRESS, не INTERRUPTED | `:197-203` | ✗409 `VisitInterruptionE2ETest:167-172` | PARTIAL | нет ✗403 и ✗409 для завершённого визита |
| T21 | Чтение своих нарядов, карточки, истории | `:538-552` | history ✓ `WorkOrderScopeE2ETest:201-204`; ✗404 `:191-193` | PARTIAL | карточка и список |
| T22 | Мутации прерванного визита запрещены | `VisitService:295-299` | ✗409 `VisitInterruptionE2ETest:151-172` | PARTIAL | submit и удаление запчасти не проверены |
| T23 | Визит → INTERRUPTED при reassign/cancel (#285) | `WorkOrderService:243`, `:259` | `VisitInterruptionE2ETest:91-93`, `:146-148` | COVERED | — |
| **Общее правило кодов, стр. 12** | | | | | |
| G1 | Объект вне скоупа → 404 | `AcceptanceService:98-100`, `:67-70`; `ActService:60-62` — дают 403 | тесты закрепляют 403: `AcceptanceActE2ETest:203`, `:97`, `:271` | DOC≠CODE | оракул существования: чужой наряд даёт 403, несуществующий — 404 (нахождение 13) |

## Приложение E. Неролевые инварианты: инциденты, ППР, аудит, пользователи, вход, уведомления

89 утверждений: 29 COVERED, 33 PARTIAL, 25 GAP, 2 «дока ≠ код».

| ID | Утверждение `roles.md` (стр.) | Код (main) | Тест — что проверяется | Вердикт | Чего не хватает |
|---|---|---|---|---|---|
| **Регистрация инцидента, стр. 54** | | | | | |
| 54a | Роли D/A/NM/SD; OH нельзя | `IncidentService:88-89` | ✓ D `OpsIncidentE2ETest:167`; ✓ SD `:77`, ✗403 `:64` | PARTIAL | негатива для OH нет вообще; позитивов A и NM нет |
| 54b | Одна транзакция, наряд origin=INCIDENT | `IncidentService:86`, `:100-109` | `OpsIncidentE2ETest:44-51` — наряд NEW, события в outbox; `OpsPersistenceIntegrationTest:157-164` | PARTIAL | атомарность (откат инцидента при сбое наряда) не проверена |
| 54c | SLA-политика по приоритету | `IncidentService:97-98` (нет политики → null) | `OpsIncidentE2ETest:48`; `OpsPersistenceIntegrationTest:164` — только MEDIUM | PARTIAL | другие приоритеты и ветка «политики нет» не ассертятся |
| 54d | SD — только свой магазин (403) | `IncidentService:169-171` | ✗403 `OpsIncidentE2ETest:64`; ✓ `:77` | COVERED | — |
| 54e | Внутренние — только своя сеть (403) | `IncidentService:172-174` | нет | GAP | скоупнутый D или NM создаёт инцидент на магазин чужой сети → 403 |
| **Отмена инцидента, стр. 55** | | | | | |
| 55a | Роли D/A; OH нельзя | `IncidentService:118` | ✓ D `OpsIncidentE2ETest:99`, `:116`; ✗403 SD `:147` | PARTIAL | OH, NM, CM, T → 403; позитив A |
| 55b | Статус REGISTERED/IN_PROGRESS | `Incident:59-66` | `IncidentDomainTest:38-60` — только домен | PARTIAL | через API ветка не проверена; `inProgress` в `IncidentDomainTest:44-46` на деле снова REGISTERED |
| 55c | Каскад отменяет наряд в NEW/ASSIGNED, иначе 409 | `IncidentService:126-136` | NEW `OpsIncidentE2ETest:102-105`; ASSIGNED `:118-119`; IN_PROGRESS → ✗409 и detail `:136-138` | COVERED | — |
| 55d | Отмена SLA-таймеров | `IncidentService:135` | нет (таймеры ассертятся только для отмены наряда: `OpsPersistenceIntegrationTest:247-248`) | GAP | ассерт `slaTimer.cancelAll(woId)` при отмене инцидента |
| **ППР-планы и чтение, стр. 56–58** | | | | | |
| 56a | create/update/archive: D/OH/A | `PmPlanService:78`, `:91`, `:108` | ✓ D; ✓ A create `ContractingApiTest:572`; ✗403 T create `OpsPmPlanE2ETest:58` | PARTIAL | позитив OH; ✗403 для NM, SD, CM на update/archive и для NM, SD, CM на create |
| 56b | Чужая сеть → 404 (#296) | `PmPlanService:226-232`; `:93-96` | `PmPlanScopeE2ETest:44-155` — get/update/archive скоупнутым D, точные 404 | PARTIAL | механизм закреплён только на DISPATCHER; OH с сетью не проверен |
| 56c | SLA-политика должна существовать | `PmPlanService:210-217` | нет | GAP | create/update с несуществующим `slaPolicyId` → 404 |
| 56x | (дока неявна) create в чужой сети | `PmPlanService:76-87` | нет | DOC≠CODE | create не сверяет `networkId` тела со скоупом инициатора (нахождение 3) |
| 57a | generate: D/OH/A; план активен | `PmPlanService:121-125` | ✓ D; ✗409 `OpsPmPlanE2ETest:128` | PARTIAL | OH, A позитивы; ✗403 для остальных |
| 57b | Идемпотентно (#294) | `PmPlanService:179-186` | `OpsPmPlanE2ETest:105-116`; `PmWorkOrderUniquenessE2ETest:58-85`; `OpsPersistenceIntegrationTest:388-406` | COVERED | — |
| 57c | Пустые `storeIds` = вся сеть | `PmPlanService:126-128` | нет для `generate` | GAP | HTTP-вызов без `storeIds` / с пустым списком. `generateDue` идёт мимо `generate` (`OpsPersistenceIntegrationTest:414-427`) |
| 58a | Списки читает любой внутренний | `IncidentService:143-164`; `PmPlanService:152-167` | incident get ✓ D `:87`; incident list — только сервис (`OpsPersistenceIntegrationTest:469`); PM get ✓ D | PARTIAL | HTTP-список инцидентов; весь `GET /api/pm-plans` — тестов нет ни у одной роли |
| 58b | Подрядчики на инциденты — 403 | `IncidentService:179-182`, `:193-195` | ✗403 CM list `OpsIncidentE2ETest:153` | PARTIAL | T → 403; `GET /api/incidents/{id}` подрядчиком → 403 |
| 58c | Планы читает «любой внутренний» | `PmPlanService:152-167`, `:226-232` | нет | DOC≠CODE | проверяется только `networkId`: CM, T и SD читают все ППР-планы с 200 (нахождение 4) |
| 58d | Скоуп чтения инцидентов | `IncidentService:183-188`, `:196-197` | нет | GAP | чужая сеть/магазин → 404; подмена фильтра для скоупнутых |
| **Аудит, пользователи, акты, OPERATIONS_HEAD, стр. 64–66, 78–84** | | | | | |
| 64a | Аудит: D/OH/A | `AuditQueryService:30` | ✓ A/D/OH `AuditE2eTest:150-154`; ✗403 T `:155`; аноним 401 `:157` | PARTIAL | ✗403 для NM, SD, CM |
| 64b | Без сетевого скоупа | `AuditQueryService:28-32` | `AuditE2eTest:143-154` — D и OH с сетью получают 200 без фильтра | PARTIAL | не ассертится, что видны записи чужих сетей |
| 64c | `networkId` — опциональный фильтр | `AuditController:37` | `AuditE2eTest:84-90`; `AuditPersistenceIntegrationTest:176-181` | COVERED | — |
| 65a | Пользователи: список/карточка D/A | `UserService:69`, `:86` | ✓ D list `UserManagementE2eTest:170-181`, get `:185`; ✓ A list; ✗403 T list `:204` | PARTIAL | ✗403 для OH, NM, SD; CM get → 403; позитив A get |
| 66a | Акт: D/OH/A/CM | `ActService:71-72` | ✓ D `AcceptanceActE2ETest:287`; ✓ A `:310`; ✓ CM `:351`; ✗403 T `:338` | PARTIAL | ✓ OH; ✗403 для NM, SD |
| 66b | CM — только свой акт | `ActService:78-80` | ✗404 `AcceptanceActE2ETest:377` | COVERED | — |
| 78 | OH: ППР как D | `PmPlanService:78`, `:91`, `:108`, `:121` | нет | GAP | любая команда ППР под OH |
| 79 | OH: аудит | `AuditQueryService:30` | `AuditE2eTest:153-154` | COVERED | — |
| 80 | OH: акты | `ActService:71` | нет | GAP | позитив OH |
| 81 | OH не регистрирует инцидент | `IncidentService:88-89` | нет | GAP | OH → 403 |
| 82 | OH не отменяет инцидент | `IncidentService:118` | нет | GAP | OH → 403 |
| 83 | OH не видит список пользователей | `UserService:86` | нет | GAP | OH → 403 |
| 84 | OH получает «SLA нарушен» по всем сетям | `NotificationRule:51`, `:98-101` | `NotificationRuleTest:89-95`; `NotificationFlowIntegrationTest:123-139` | PARTIAL | OH с непустым чужим `networkId` не проверен |
| **NETWORK_MANAGER, стр. 96, 98, 116, 117** | | | | | |
| 96 | NM регистрирует инцидент своего магазина; чужой → 403 | `IncidentService:88-89`, `:172-174` | нет | GAP | и позитив, и негатив |
| 98r | NM читает планы своей сети; чужие → 404 | `PmPlanService:226-232` | нет | GAP | — |
| 98w | NM не создаёт/обновляет/архивирует/генерирует | `PmPlanService:78`, `:91`, `:108`, `:121` | нет | GAP | 4 негатива по 403 |
| 116 | NM не входит ни в одно правило | `NotificationRule:42-63` | нет (NM нет ни в фейке `NotificationRuleTest:162-175`, ни в `FlowTestDataSeeder:47-52`) | GAP | явный негатив |
| 117 | NM: нет аудита и пользователей | `AuditQueryService:30`; `UserService:86` | нет | GAP | два негатива по 403 |
| **Подрядчик, стр. 150–153, 168, 170** | | | | | |
| 150a | CM: список своего подрядчика | `UserService:82-84` | `UserManagementE2eTest:360-364` | COVERED | — |
| 150b | Чужой фильтр подменяется своим | `UserService:82` | `UserManagementE2eTest:367-368` | COVERED | — |
| 150c | Без привязки → 403 | `UserService:78-80` | нет | GAP | через API недостижимо (инвариант), нужен прямой INSERT |
| 150d | CM не создаёт и не меняет пользователей | `UserService:46`, `:92` | нет | GAP | POST и PATCH под CM → 403 |
| 151 | CM: «Наряд назначен» и «Наряд отклонён» | `NotificationRule:43-45`, `:53-55` | `NotificationRuleTest:49`, `:112`; `NotificationFlowIntegrationTest:96`, `:146` | COVERED | — |
| 152 | CM: инциденты → 403 | `IncidentService:193-195` | ✗403 `OpsIncidentE2ETest:153` | PARTIAL | только список; get по id не проверен |
| 153 | CM: нет ППР и аудита | `PmPlanService:78`; `AuditQueryService:30` | нет | GAP | CM → 403 |
| 168 | T: инциденты → 403 | `IncidentService:179-182`, `:193-195` | нет | GAP | список и get по id |
| 170 | T: «Наряд назначен» и «Наряд принят» | `NotificationRule:43-45`, `:56-58` | `NotificationRuleTest:49`, `:119`; `NotificationFlowIntegrationTest:95`, `:156`; сквозной `LifecycleE2eTest:263-268`; `smoke.sh:468-478` | COVERED | — |
| **ADMIN, стр. 179–186** | | | | | |
| 179 | A: ППР как D | `PmPlanService:78` | ✓ create `ContractingApiTest:572` | PARTIAL | update, archive, generate, get под A |
| 180a | Создать пользователя — только ADMIN | `UserService:46` | ✗403 D `UserManagementE2eTest:192` | PARTIAL | ✗403 для OH, NM, SD, CM, T |
| 180b | Уникальный username | `UserService:121-126` | ✗409 `UserManagementE2eTest:65` | COVERED | — |
| 180c | Уникальный email | `UserService:128-133` | ✗409 `:86-87` (без учёта регистра) | COVERED | — |
| 180d | ≥1 роль | `User:228-230` | POST → ✗400 `:99` (bean-validation); домен `UserTest:49-54` | PARTIAL | через API это 400, а не 409; PATCH с пустыми ролями → 409 не проверен |
| 180e | CM/T требуют `contractorId` | `User:231-235` | ✗409 CM `:124-125`; T — только домен `UserTest:66-71` | PARTIAL | T через API → 409 |
| 180f | SD требует `storeId` | `User:236-239` | ✗409 `:138-139` | COVERED | — |
| 180g | NM требует `networkId` | `User:240-243` | только домен `UserTest:82-87` | PARTIAL | через API → 409 |
| 180h | Скоуп админа не проверяется | `UserService:45-65` | нет | GAP | ADMIN с сетью создаёт пользователя чужой сети |
| 181a | Изменить пользователя — только ADMIN | `UserService:92` | ✗403 D `:195` | PARTIAL | ✗403 для остальных пяти ролей |
| 181b | Поля patch | `UserService:96-114` | ФИО, телефон, роли `:235-241`; пароль `:259-267`; isActive `:280-284` | PARTIAL | email (и его уникальность), смена скоупа |
| 181c | Self-edit не защищён | `UserService:101-114` | нет | GAP | ADMIN снимает себе роли / деактивирует себя через PATCH |
| 182a | Сети — только ADMIN | `NetworkService` | ✗403 NM `DirectoryApiTest:157`; аноним 401 `:163` | PARTIAL | D, OH, SD, CM, T; архивация сети под чужими ролями |
| 182b | Зоны — только ADMIN | `ServiceZoneService` | ✓ A `DirectoryApiTest:691`; ✗403 NM `:695`; архив: ✗403 D `:753`, ✗403 NM `:754` | PARTIAL | остальные роли |
| 182c | Договоры — только ADMIN | `ContractService` | ✗403 D `ContractingApiTest:449`; ✗403 NM `:454` | PARTIAL | остальные роли и команды (terminate, zones) |
| 182d | Подрядчики — только ADMIN; уникальный ИНН | `ContractorService` | ✗403 NM `ContractingApiTest:186`; дубль ИНН ✗409 `:177`; ✓ A patch `:233` | PARTIAL | остальные роли |
| 182e | SLA-политики — только ADMIN | `SlaPolicyService` | ✗403 CM `ContractingApiTest:532`; архив ✗403 CM `:603`, ✗403 NM `:604` | PARTIAL | остальные роли |
| 182f | 409: сеть при активных магазинах | `NetworkService:90` | `DirectoryApiTest:305-307` | COVERED | — |
| 182g | 409: зона при активных магазинах | `ServiceZoneService:75` | `DirectoryApiTest:719-721` | COVERED | — |
| 182h | 409: подрядчик при незавершённых договорах | `ContractorService:102` | ✗409 и точный detail `ContractingApiTest:250-253`; после расторжения 200 `:261-264` | COVERED | проверен только DRAFT-договор, не ACTIVE |
| 182i | 409: SLA при активных ППР-планах | `SlaPolicyService:91-94` | `ContractingApiTest:574-576` | COVERED | — |
| 183 | A читает аудит | `AuditQueryService:30` | `AuditE2eTest:150` | COVERED | — |
| 185 | ADMIN не входит ни в одно правило | `NotificationRule:42-63` | нет (пользователя ADMIN нет в тестах flow) | GAP | явный негатив |
| 186 | A: инциденты как D (регистрация и отмена) | `IncidentService:88-89`, `:118` | нет | GAP | оба позитива |
| **Общесистемное, стр. 194–200** | | | | | |
| 194a | 401 при неверных кредах | `AuthService:36-45` | ✗401 и detail `AuthE2eTest:58-60`, `:70-71` | COVERED | — |
| 194b | 401 при деактивации | `AuthService:46-49` | ✗401 `:90-91` | COVERED | — |
| 194c | Каждая попытка в аудит | `AuditWriter:66-81` | успех `:47-50`; неудача `:62-64`, `:73-78`, `:93`; переживает откат `AuditPersistenceIntegrationTest:117-131` | COVERED | — |
| 194d | Тайминг выравнивается | `AuthService:36-39` | нет (grep `timingDummyHash` в тестах пуст) | GAP | хотя бы unit-ассерт фиктивного вызова хешера для неизвестного пользователя |
| 194e | TTL 12 ч | `application.yml:66` (720) | механика с TTL=60: `JwtTokenAdapterTest:53-68`; `AuthE2eTest:143-156` | PARTIAL | дефолт 720 не закреплён; в тестах TTL=60 (`application-test.yml:19`) |
| 194f | Refresh нет | `AuthController:35`, `:41` (нет эндпоинта) | нет | GAP | отсутствие эндпоинта тестом не закреплено |
| 195 | `/api/me` из JWT без БД | `AuthController:41-44` | ✓ A `AuthE2eTest:101-105`, NM `:115-117`; работает после деактивации в БД `:183-185` | PARTIAL | не доказано, что роли/скоуп не перечитываются из БД после выпуска токена |
| 196a | Уведомления — любой аутентифицированный | `NotificationService:81` | только D (`tokenFor` зашивает её: `NotificationsApiE2ETest:68-71`) и T (`LifecycleE2eTest:265`) | PARTIAL | 5 ролей не поданы |
| 196b | Строго свои; чужое → 403 | `NotificationService:96-100` | ✗403 и `read_at` NULL `:123-127`; список свой `:78-80`; count `:100-105`; read-all не трогает чужие `:146-151` | COVERED | — |
| 196c | Дедуп по (recipient, тип, объект) | `NotificationService:63-66` | `NotificationFlowIntegrationTest:102-110`, `:131-138`; разные типы таймеров `NotificationRuleTest:99-106` | COVERED | проверка прикладная (check-then-insert), DB-констрейнта нет — гонка не тестировалась |
| 196d | Канал IN_APP | `application.yml:57`; `NotificationService:66-73` | ассерт канала на SQL-вставленной строке `:82` (маппинг чтения) | PARTIAL | канал доставленного уведомления и неактивные каналы |
| 197a | «Наряд назначен» → T + CM | `NotificationRule:43-45` | `NotificationRuleTest:49`; `NotificationFlowIntegrationTest:95-98` | COVERED | — |
| 197b | «SLA нарушен» → D сети + OH | `NotificationRule:46-52` | `NotificationRuleTest:92`; `NotificationFlowIntegrationTest:127-128` | COVERED | — |
| 197c | «Наряд отклонён» → CM + D | `NotificationRule:53-55` | `NotificationRuleTest:112`; `NotificationFlowIntegrationTest:146-148` | COVERED | — |
| 197d | «Наряд принят» → T | `NotificationRule:56-58` | `NotificationRuleTest:119`; `NotificationFlowIntegrationTest:156-157` | COVERED | — |
| 197e | «Наряд закрыт» → SD магазина | `NotificationRule:59-61`, `:104-113` | `NotificationRuleTest:126`, `:133`; `NotificationFlowIntegrationTest:117-119` | COVERED | — |
| 197f | Получатели только активные | `NotificationRule:73-76`, `:84`, `:93`, `:99`, `:108` | неактивный техник `NotificationRuleTest:67`; выборки `UserPersistenceIntegrationTest:112-155` | COVERED | — |
| 197g | Точное равенство `networkId` | `UserSpecifications:21-23` | `UserPersistenceIntegrationTest:118-123` | PARTIAL | активный пользователь с NULL `network_id` не проверен (это и есть #249) |
| 200 | Пароль — только ADMIN через форму | `UserService:92`, `:105-107` | ✓ A `:259-267`; ✗403 D `:195` | COVERED | self-service-эндпоинта нет (тестом не закреплено) |

### Известные особенности §10 — есть ли характеризующий тест

| № | Пункт | Тест | Итог |
|---|---|---|---|
| 1 | Аудит без сетевого скоупа | `AuditE2eTest:143-154` — D и OH с сетью получают 200 без фильтра | PARTIAL: содержимое чужих сетей не ассертится |
| 2 | #249 (NULL `network_id`) | нет. `UserPersistenceIntegrationTest:112-124` без NULL-сетевого активного диспетчера; `SeedIntegrationTest:116-122` не проверяет `network_id` диспетчера | GAP |
| 3 | NM и вложения | `VisitWorkE2ETest:146-149` — ✗403 для NM своей сети | COVERED |
| 4 | OH и инциденты | нет | GAP |
| 5 | Подрядчик и инциденты | ✗403 CM list `OpsIncidentE2ETest:153` | PARTIAL: T и get по id — GAP |
| 6 | Self-deactivation админа | нет; `AuthE2eTest:179-181` деактивирует через репозиторий, не через PATCH | GAP |
| 7 | Токены не отзываются | `AuthE2eTest:173-186` — токен живёт после деактивации | есть (деактивация через БД) |
| 8 | Геозона чек-ина | `CheckInE2ETest:63-95`; `VisitTest:23-54`; `GeoCheckTest` | COVERED |
| 9 | Спящий планировщик | `PmSchedulerJobTest:19-27` (job → `generateDue`), `:30-35` (порта нет); `generateDue` `OpsPersistenceIntegrationTest:414-427` | PARTIAL: флаг `PM_ENABLED:false` (`application.yml:60`) и условный бин (`FlowConfig:43-47`) не закреплены |

## Приложение F. Неролевые инварианты: справочники и договоры

87 утверждений: 30 COVERED, 21 PARTIAL, 31 GAP, 5 «дока ≠ код». Значок `*` у COVERED — тот же 409 даёт и DB UNIQUE через `GlobalExceptionHandler:39-43`: удаление проверки `existsBy…` из сервиса тест не сломает, изменится только текст `detail`, который нигде не ассертится, кроме `ContractingApiTest:252-253`.

| ID | Утверждение `roles.md` (стр.) | Код (main) | Тест — что проверяется | Вердикт | Чего не хватает |
|---|---|---|---|---|---|
| **Магазины, стр. 106** | | | | | |
| S-1 | create: NM своей сети → успех | `StoreService:58-69`, `:132-139` | `DirectoryApiTest:326-338` | COVERED | — |
| S-2 | create: ADMIN → успех | там же | `DirectoryApiTest:98-105` (хелпер) | PARTIAL | явный ассерт 201 (хелпер статус не проверяет) |
| S-3 | create: D/OH/SD/CM/T → 403 | `StoreService:133` | — | GAP | 5 ролей |
| S-4 | create: NM чужая сеть → запрет | `StoreService:134-137` (403) | `DirectoryApiTest:340-351` | COVERED | код 403; общее правило §1 (стр. 12) ждёт 404 — сети читают все, сокрытие существования не имеет смысла |
| S-5 | update: NM/ADMIN своей сети → успех | `StoreService:71-85` | — | GAP | эндпоинт без тестов |
| S-6 | update: D/OH/SD/CM/T → 403 | `StoreService:75`, `:133` | — | GAP | — |
| S-7 | update: NM не может сменить `networkId` на чужой | `StoreService:76` | — | GAP | ключевое правило стр. 106 |
| S-8 | update: NM не может менять чужой магазин | `StoreService:75` | — | GAP | — |
| S-9 | уникальность code в сети (create) → 409 | `StoreService:62-64`, `V1:41` | `DirectoryApiTest:353-366`; `DirectoryPersistenceTest:142-152` | COVERED `*` | — |
| S-10 | уникальность code на update | `StoreService:79-81` | — | GAP | API-путь |
| S-11 | archive: ADMIN → успех, идемпотентно | `StoreService:118-130` | `DirectoryApiTest:587-602` | COVERED | — |
| S-12 | archive: NM своей сети → успех | `StoreService:121` | — | GAP | — |
| S-13 | archive: прочие роли и NM чужой → 403 | `StoreService:121` | — | GAP | — |
| S-14 | архивация магазина каскадно архивирует оборудование | `StoreService:126-127`, `EquipmentRepositoryAdapter:87-96` | `DirectoryApiTest:587-596`; `DirectoryPersistenceTest:218-238` | COVERED | — |
| **Оборудование, стр. 106** | | | | | |
| E-1 | create: NM своей сети → успех | `EquipmentService:51-62`, `:108-115` | — | GAP | — |
| E-2 | create: ADMIN → успех | там же | `DirectoryApiTest:107-113` (хелпер) | PARTIAL | явный 201 |
| E-3 | create: D/OH/SD/CM/T → 403 | `EquipmentService:109` | — | GAP | — |
| E-4 | create: NM чужой магазин → 403 | `EquipmentService:54` | `DirectoryApiTest:565-577` | COVERED | — |
| E-5 | create в архивированном магазине → 409 | `EquipmentService:55`, `:117-121` | `DirectoryApiTest:604-610` | COVERED | — |
| E-6 | update: NM/ADMIN → успех | `EquipmentService:64-78` | — | GAP | — |
| E-7 | update: D/OH/SD/CM/T → 403 | `EquipmentService:68`, `:109` | — | GAP | — |
| E-8 | update: перенос в чужую сеть запрещён | `EquipmentService:68`, `:70` | — | GAP | код проверяет и старый, и новый магазин (нахождение 10) |
| E-9 | уникальность code в магазине (create) → 409 | `EquipmentService:56`, `V1:62` | `DirectoryApiTest:557-562` | COVERED `*` | — |
| E-10 | уникальность QR → 409 | `EquipmentService:57`, `:130-134`, `V1:55` | `DirectoryApiTest:549-554`; `DirectoryPersistenceTest:240-249` | PARTIAL, DOC≠CODE | тест — только тот же магазин (комментарий «даже в другом магазине», но `storeId` тот же, `DirectoryApiTest:552-553`); update не проверен; в коде QR глобально уникален, в доке — «в скоупе» |
| E-11 | update: дубль code/QR с исключением себя | `EquipmentService:72-73` | — | GAP | — |
| E-12 | archive: NM/ADMIN → успех | `EquipmentService:99-106` | — | GAP | прямой вызов отсутствует |
| E-13 | archive: прочие и NM чужой → 403 | `EquipmentService:103` | — | GAP | — |
| **Датчики, стр. 106** | | | | | |
| N-1 | create: NM своей сети → успех | `SensorService:53-66`, `:134-141` | — | GAP | — |
| N-2 | create: ADMIN → успех | там же | `DirectoryApiTest:638-642`, `DirectoryApiTest:658-664` | COVERED | — |
| N-3 | create: D/OH/SD/CM/T → 403 | `SensorService:135` | — | GAP | — |
| N-4 | create: NM чужой → 403 | `SensorService:58` | — | GAP | — |
| N-5 | уникальность code на оборудовании → 409 | `SensorService:59-61`, `V1:79` | `DirectoryApiTest:644-648`; `DirectoryPersistenceTest:251-267` | COVERED `*` | — |
| N-6 | update: NM/ADMIN → успех | `SensorService:68-81` | — | GAP | — |
| N-7 | update: D/OH/SD/CM/T → 403 | `SensorService:71`, `:135` | — | GAP | — |
| N-8 | update: «перевесить» датчик в чужую сеть нельзя | `SensorService:71` (только старый магазин), `:72-74` (новый без проверки) | — | DOC≠CODE + GAP | проверки в коде нет (нахождение 1); теста нет |
| **Чтение справочников, стр. 107** | | | | | |
| R-1 | list networks: NM видит только свою | `NetworkService:73-82` | `DirectoryApiTest:274-280` | COVERED | — |
| R-2 | list stores: NM только свои, чужой фильтр → пусто (#80) | `StoreService:93-111` | `DirectoryApiTest:423-446` | COVERED | — |
| R-3 | list equipment: то же | `EquipmentService:86-96` | `DirectoryApiTest:469-491` | COVERED | — |
| R-4 | list sensors: то же | `SensorService:89-98` | `DirectoryApiTest:515-529` | COVERED | — |
| R-5 | list: любой аутентифицированный видит всё | там же | D: `DirectoryApiTest:284-295`, `:449-453`, `:494-498`, `:532-536`; A: `DirectoryApiTest:233-257` | PARTIAL | OH/SD/CM/T; D только с пустым `network_id` |
| R-6 | get by id: любой аутентифицированный | `NetworkService:67-71`, `StoreService:87-91`, `EquipmentService:80-84`, `SensorService:83-87` | `DirectoryApiTest:166-175`, `DirectoryApiTest:593-596` | PARTIAL | `GET /api/stores/{id}` и `/api/sensors/{id}` не вызываются |
| R-7 | «NM видит только свою сеть» при чтении по id | те же строки, скоупа нет | — | DOC≠CODE + GAP | NM по чужому id получает 200; по §1 (стр. 12) ожидался бы 404 (нахождение 13) |
| R-8 | скоуп чтения только у NM | скоуп по claim для любой роли: `NetworkService:78`, `StoreService:102-107`, `EquipmentService:94`, `SensorService:96` | — | DOC≠CODE + GAP | D/OH/SD с заполненным `network_id` тоже получают только свою сеть, вопреки стр. 198 «остальным — всё» |
| R-9 | без токена → 401 | `SecurityConfig:48-57` | `DirectoryApiTest:160-164` | PARTIAL | остальные 41 эндпоинт |
| **Запись «уровня системы», стр. 108 и 182** | | | | | |
| W-1 | networks create: не-ADMIN → 403 | `NetworkService:48` | ✗403 NM `DirectoryApiTest:153-158` | PARTIAL | D/OH/SD/CM/T |
| W-2 | networks update: не-ADMIN → 403 | `NetworkService:58` | — | GAP | — |
| W-3 | networks archive: не-ADMIN → 403 | `NetworkService:87` | — | GAP | — |
| W-4 | ADMIN: сети create/update/archive | `NetworkService:47-99` | `DirectoryApiTest:131-151`, `:184-195`, `:298-324` | COVERED | — |
| W-5 | zones create: не-ADMIN → 403 | `ServiceZoneService:40` | ✗403 NM `DirectoryApiTest:694-695` | PARTIAL | — |
| W-6 | zones update: ADMIN → 200, прочие → 403 | `ServiceZoneService:47` | — | GAP | эндпоинт без тестов |
| W-7 | zones archive: не-ADMIN → 403 | `ServiceZoneService:72` | `DirectoryApiTest:753-754` | PARTIAL | OH/SD/CM/T |
| W-8 | ADMIN: зоны create/archive | `ServiceZoneService:38-85` | `DirectoryApiTest:687-691`, `:712-741` | COVERED | — |
| W-9 | contractors create: не-ADMIN → 403 | `ContractorService:47` | ✗403 NM `ContractingApiTest:180-187` | PARTIAL | — |
| W-10 | contractors update/archive: не-ADMIN → 403 | `ContractorService:58`, `:95` | — | GAP | — |
| W-11 | ADMIN: подрядчики create/update/archive | `ContractorService:45-109` | `ContractingApiTest:166-171`, `:229-235`, `:248-269` | COVERED | — |
| W-12 | contracts create: не-ADMIN → 403 | `ContractService:58` | ✗403 D `ContractingApiTest:445-449` | PARTIAL | — |
| W-13 | contracts activate: не-ADMIN → 403 | `ContractService:125` | ✗403 NM `ContractingApiTest:452-454` | PARTIAL | — |
| W-14 | contracts update/zones/terminate: не-ADMIN → 403 | `ContractService:71`, `:116`, `:137` | — | GAP | 3 команды × 6 ролей |
| W-15 | ADMIN: договоры create/activate/terminate/zones | `ContractService:56-141` | `ContractingApiTest:72`, `:336-341`, `:344-347`, `:386-394` | PARTIAL | `PATCH /api/contracts/{id}` без тестов |
| W-16 | SLA create: не-ADMIN → 403 | `SlaPolicyService:45` | ✗403 CM `ContractingApiTest:526-532` | PARTIAL | — |
| W-17 | SLA archive: не-ADMIN → 403 | `SlaPolicyService:88` | `ContractingApiTest:603-604` | PARTIAL | — |
| W-18 | SLA update: ADMIN → 200, прочие → 403 | `SlaPolicyService:58` | — | GAP | — |
| W-19 | ADMIN: SLA create/archive | `SlaPolicyService:43-101` | `ContractingApiTest:495-502`, `:574-589` | COVERED | — |
| W-20 | «NM — только чтение» зон, договоров, подрядчиков, SLA | `require()` без роли: `ServiceZoneService:55`, `:61`, `ContractService:92`, `:103`, `ContractorService:70`, `:81`, `SlaPolicyService:71`, `:77` | — | GAP | ни одного GET с токеном NM на этих справочниках |
| **Инварианты 409, стр. 182** | | | | | |
| I-1 | уникальный ИНН подрядчика → 409 | `ContractorService:48-50`, `V1:88` | `ContractingApiTest:173-177`; `ContractingPersistenceTest:84-93` | COVERED `*` | update и пустой ИНН |
| I-2 | сеть при активных магазинах → 409 | `NetworkService:89-94` | `DirectoryApiTest:305-307`; позитив `DirectoryApiTest:311-320`; `DirectoryPersistenceTest:208-216` | COVERED | — |
| I-3 | зона при активных магазинах → 409 | `ServiceZoneService:74-80` | `DirectoryApiTest:719-721`; позитив `DirectoryApiTest:725-740` | PARTIAL | архивированный магазин в зоне не блокирует — не проверено |
| I-4 | подрядчик при незавершённых договорах → 409 | `ContractorService:97-104`, `ContractJpaRepository:13-17` | `ContractingApiTest:248-264`; `ContractingPersistenceTest:140-160` | COVERED | ACTIVE-договор → 409 только на уровне репозитория |
| I-5 | SLA при активных ППР-планах → 409 | `SlaPolicyService:90-96` | `ContractingApiTest:574-589` | COVERED | неактивный план → 200 не проверен |
| I-6 | уникальность code сети → 409 | `NetworkService:49-51`, `:60-62`, `V1:12` | `DirectoryApiTest:146-150`; `DirectoryPersistenceTest:86-94` | COVERED `*` | update |
| I-7 | уникальность (сеть, номер) договора → 409 | `ContractService:60-62`, `:80-82`, `V1:121` | `ContractingApiTest:299-303`; `ContractingPersistenceTest:125-138` | COVERED `*` | update |
| I-8 | уникальность code SLA → 409 | `SlaPolicyService:46-49`, `:60-63`, `V1:99` | `ContractingApiTest:504-510`; `ContractingPersistenceTest:209-210` | COVERED `*` | update |
| I-9 | активация договора требует зону, DRAFT и срок → 409 | `ContractService:127-129`, `Contract:79-89` | `ContractingApiTest:329-331`, `:350-352`, `:374-376`; `ContractTest:44-52`, `ContractTest:68-77` | COVERED | — |
| I-10 | расторгнутый договор нельзя менять → 409 | `Contract:60`, `:70` | `ContractTest:101-120` | PARTIAL | только домен, через API нет |
| I-11 | смена подрядчика или сети вне DRAFT → 409 | `ContractService:73-78` | — | GAP | — |
| **CONTRACTOR_MANAGER, стр. 148** | | | | | |
| P-1 | `GET /api/contractors/{id}`: свой → 200, чужой → 404 | `ContractorService:68-76` | `ContractingApiTest:206-209`, `ContractingApiTest:212-214` | COVERED | — |
| P-2 | `GET /api/contractors`: CM видит только своего | `ContractorService:82-87` | `ContractingApiTest:217-221` | COVERED | — |
| P-3 | фильтры сети/зоны игнорируются для CM | `ContractorService:82-87` | — | GAP | код доке соответствует |
| P-4 | `GET /api/contracts/{id}`: CM чужой → 404 | `ContractService:94-96` | `ContractingApiTest:434-436` | PARTIAL | свой → 200 не проверен |
| P-5 | `GET /api/contracts`: только свои, фильтр `contractorId` перекрыт | `ContractService:105-107` | `ContractingApiTest:425-430` | COVERED | — |
| P-6 | `GET /api/contracts`: фильтр сети игнорируется для CM | `ContractService:109`, `ContractRepositoryAdapter:80-82` — `networkId` применяется | — | DOC≠CODE + GAP | с `?networkId=X` CM получит пусто или подмножество, а не все свои договоры (нахождение 13) |
| P-7 | TECHNICIAN — тот же скоуп | `CurrentUser:40-42` | — | GAP | роль T в тестах среза не встречается |
| P-8 | внутренние роли видят все договоры и подрядчиков | скоуп только при `isContractorUser()` | ✓ D `ContractingApiTest:408-420`, `:472-485`; ✓ A `:280-284` | PARTIAL | OH/NM/SD |
| **Чтение справочников и SLA, стр. 198–199** | | | | | |
| G-1 | `GET /api/service-zones`: любой аутентифицированный | `ServiceZoneService:53-64` | `DirectoryApiTest:678-680`, `:731-734` | PARTIAL | тест `DirectoryApiTest:683-696` назван `…DispatcherReads`, но GET диспетчером не делает |
| G-2 | `GET /api/sla-policies`: любой, без скоупа | `SlaPolicyService:69-80` | `ContractingApiTest:546-550`, `:559-561` | PARTIAL | CM/T/NM/SD; чтение по id — ноль |
| G-3 | «остальным — всё» | см. R-8 | — | DOC≠CODE | — |
| G-4 | SD/OH/T читают все 8 справочников | `require()` | — | GAP | 3 роли × 8 GET |

## Приложение G. Прочие наблюдения

Вне предмета аудита или на заметку при создании матричного теста.

- **Порядок проверок мешает негативным ролевым тестам.** Валидация тела (`@Valid` в контроллерах) даёт 400 до проверки роли — тело должно быть валидным, иначе вместо 403 придёт 400. В справочниках `load` идёт до проверки роли (`StoreService:73` → `:75`, `EquipmentService:66` → `:68`, `SensorService:70` → `:71`): роль без прав по несуществующему id получает 404, по существующему — 403.
- **Пишущие команды требуют пользователя в `app_user`** (`registered_by`, `created_by`), иначе FK даёт 409 вместо ожидаемого кода.
- **`ContractService.update` молча игнорирует смену подрядчика и сети** (`ContractService:73-83`): проверка «только в DRAFT» есть, но `Contract.update` меняет только номер и сроки. В DRAFT изменённые `contractorId`/`networkId` не применяются. Эндпоинт без тестов. Вне RBAC — кандидат в отдельную issue.
- **Подмена фильтра в списках инцидентов и планов** (`IncidentService:196-197`, `PmPlanService:160-162`): у нарядов и магазинов чужой фильтр даёт пустое пересечение (#80), здесь — заменяется скоупом пользователя (нахождение 16).
- **Отмена инцидента в IN_PROGRESS через API практически недостижима**: при наличии наряда сначала срабатывает 409 по наряду (`IncidentService:126-129`).
- **Сообщения 401 при логине различаются**: для деактивированной учётки с верным паролем — «Учётная запись отключена» (`AuthService:48`, закреплено в `AuthE2eTest:91`). Существование учётки раскрывается только при верном пароле.
- **Асимметрия CM в пользователях**: список — 200, карточка — 403 (`UserService:69`); доке соответствует (стр. 150 — только список), теста на 403 нет.
- **Техники видят чужие наряды по id в ответах об ошибке**: команды техника не сверяют подрядчика наряда со скоупом — техник чужого подрядчика получает 403 «только назначенный техник» или 409 с именем статуса, а не 404. Id — UUID, риск низкий; дока (стр. 157) это и описывает.

## Приложение H. Тестовая инфраструктура и хелперы

Все токены выпускаются напрямую через `JwtTokenAdapter.issue(CurrentUser)` (`identity/infrastructure/security/JwtTokenAdapter.java`, `:84-108`): логин и пароль не нужны, строка в `app_user` — только для команд с FK на пользователя.

| Хелпер | Файл (в `core/src/test/java/ru/storeops/core/`) | Что даёт |
|---|---|---|
| `token(userId, username, Set<Role>, networkId, storeId, contractorId)` | `ops/support/OpsE2eBase.java:55-58` | произвольная роль и все три скоупа; пресеты `dispatcherToken` `:60`, `tech1Token` `:64`, `techOtherToken` `:68`, `techYToken` `:72`, `director1Token` `:76`, `managerXToken` `:81`, `managerYToken` `:85`; пресетов OH, NM, ADMIN нет |
| `user(userId, role, storeId, contractorId)` + `bearer(CurrentUser)` | `fulfillment/FulfillmentTestData.java:126-165`; `fulfillment/FulfillmentE2EBase.java:74-76` | пресеты всех ролей, кроме OH (`admin()`, `networkManager()`, `contractorManager2()`, `director2()`); `networkId` выдаётся только NM (`:128`) |
| `token(roles, networkId, contractorId)`, `adminToken()`, `networkManagerToken(networkId)`, `dispatcherToken()`, `contractorManagerToken(contractorId)`, `statusOf(url, method, token, body)` | `directory/infrastructure/web/DirectoryApiTest.java:39-58`, `:73-86` | приватные; `storeId` зашит как null; `statusOf` поддерживает post/patch/get, без put |
| `token(roles, networkId, contractorId)`, `createDbUser(prefix)`, `tokenFor(userId, roles)`, `postStatus(url, token)` | `contracting/infrastructure/web/ContractingApiTest.java:41-61`, `:121-132`, `:152-157` | копия из DirectoryApiTest; `createDbUser` — JDBC-вставка в `app_user` для FK |
| `seedUser(...)`, `seedAdmin()`, `loginAndGetToken(username, password)`, `tokenOf(user, password)` | `identity/infrastructure/web/IdentityE2eSupport.java:143-167`; `newNetwork`/`newStore`/`newContractor` `:122-132` | реальный bcrypt и логин через `POST /auth/login` |
| `insertUser(jdbc, id, username, fullName, networkId, storeId, contractorId, role)` | `flow/support/FlowTestDataSeeder.java:63-70` | `public static`: любой пользователь одним вызовом |
| `tokenFor(userId, username)` | `flow/infrastructure/web/NotificationsApiE2ETest.java:68-71` | роль DISPATCHER зашита |
| `token(...)`, `bearer(...)` | `e2e/LifecycleE2eTest.java:149-152`; `fulfillment/VisitInterruptionE2ETest.java:238-241` | локальные копии того же |
| `runAs(CurrentUser)`, `login(CurrentUser)` | `ops/OpsPersistenceIntegrationTest.java:503-506`; `fulfillment/RealWorkOrderPortIntegrationTest.java:78-81` | `SecurityContextHolder` без JWT; ассертится тип исключения, а не HTTP-код |
| «посеять пользователя» | `ops/PmPlanScopeE2ETest.java:161-173`; `ops/WorkOrderScopeE2ETest.java:364-369` | INSERT в `app_user` и `app_user_role` через JdbcTemplate |

На чём работают тесты:

- **HTTP** — везде MockMvc (`@AutoConfigureMockMvc`) поверх полного Spring-контекста, не реальный сервер. Реальный HTTP — только `scripts/smoke.sh` (curl, демо-сид); в нём две негативные проверки (assign с чужим `contractorId` → 403, `smoke.sh:306-310`; REJECTED без причины → 400, `:422-424`), остальное — позитивный флоу.
- **БД** — настоящий PostgreSQL 16 в Testcontainers, один контейнер на JVM (`testsupport/AbstractIntegrationTest.java`, `testsupport/SharedPostgres.java`); база общая между классами, часы фиксированные (`testsupport/TestClockConfiguration.java`).
- **Соседние контексты** — ops-тесты подменяют порты фейками (`ops/support/OpsFakePortsConfig.java`: прерывание визитов заглушено `:227-232`, ролевые выборки `UserLookupPort` возвращают пусто `:104-112`); fulfillment-тесты заменяют `WorkOrderService` на `@MockitoBean` (`FulfillmentE2EBase.java:58-62`), поэтому RBAC, скоуп и статусы ops в них не выполняются; identity, flow, `LifecycleE2eTest`, `VisitInterruptionE2ETest`, `SubmitCommentE2ETest` работают на реальных адаптерах.
- **`@ParameterizedTest`** в `core/src/test` не используется нигде; обычный цикл по ролям внутри `@Test` снимает вопрос о зависимости.
- **Гигиена общей БД**: `IdentityTestCleanup.cleanUsers` удаляет пользователей без FK-ссылок из чужих тестовых классов — сеять в `@BeforeEach`; `audit_log` append-only и не чистится — ассерты аудита строить на уникальных фильтрах.

## Приложение I. Обозначения, пути и проверка ссылок

**Обозначения в матрицах.** Роли: D — DISPATCHER, OH — OPERATIONS_HEAD, NM — NETWORK_MANAGER, SD — STORE_DIRECTOR, CM — CONTRACTOR_MANAGER, T — TECHNICIAN, A — ADMIN. В ячейке: `✓` — позитивный тест; `✗403`, `✗404`, `✗409`, `✗400`, `✗401` — негативный тест с точным кодом; `-` — теста на эту роль нет; `(стаб)` — отказ подставлен в мок порта, правило в реальном коде не выполняется; `(мок порта)` — порт ops заменён моком; `(домен)` — доменный unit-тест без HTTP; голый `:NNN` — тот же файл, что в предыдущей ссылке ячейки. В приложениях D–F: COVERED — тест упадёт при удалении проверки и есть позитив, и негатив с точным кодом для всех запрещённых ролей доки; PARTIAL — тест есть, но часть не покрыта; GAP — теста нет; DOC≠CODE — код делает не то, что говорит документ. `V1` — `core/src/main/resources/db/migration/V1__init.sql`. «стр. N» — номер строки `roles.md` на дату аудита.

**Пути.** Классы без пути в таблицах лежат так (от `core/src/`):

| Класс | Путь |
|---|---|
| `WorkOrderService`, `IncidentService`, `PmPlanService` | `main/java/ru/storeops/core/ops/application/` |
| `WorkOrder`, `Incident`, `PmPlan` | `main/java/ru/storeops/core/ops/domain/` |
| `VisitService`, `AcceptanceService`, `ActService`, `AttachmentService`, `WorkOrderAccess` | `main/java/ru/storeops/core/fulfillment/application/` |
| `NetworkService`, `StoreService`, `EquipmentService`, `SensorService`, `ServiceZoneService` | `main/java/ru/storeops/core/directory/application/` |
| `ContractService`, `ContractorService`, `SlaPolicyService` | `main/java/ru/storeops/core/contracting/application/` |
| `UserService`, `AuditQueryService`, `AuthService`, `AuditWriter` | `main/java/ru/storeops/core/identity/application/` |
| `User` | `main/java/ru/storeops/core/identity/domain/` |
| `SecurityConfig`, `JwtTokenAdapter`, `SecurityContextCurrentUserPort` | `main/java/ru/storeops/core/identity/infrastructure/security/` |
| `NotificationRule` | `main/java/ru/storeops/core/flow/domain/` |
| `NotificationService` | `main/java/ru/storeops/core/flow/application/` |
| `CurrentUserPort`, `CurrentUser` | `main/java/ru/storeops/core/shared/application/port/` |
| `GlobalExceptionHandler` | `main/java/ru/storeops/core/shared/infrastructure/web/` |
| `OpsWorkOrderE2ETest`, `OpsIncidentE2ETest`, `OpsPmPlanE2ETest`, `WorkOrderScopeE2ETest`, `PmPlanScopeE2ETest`, `PmWorkOrderUniquenessE2ETest`, `OpsPersistenceIntegrationTest`, `SlaFlagsResetIntegrationTest`, `WorkOrderDomainTest`, `WorkOrderSlaFlagsDomainTest`, `IncidentDomainTest`, `PmPlanDomainTest` | `test/java/ru/storeops/core/ops/` |
| `VisitWorkE2ETest`, `CheckInE2ETest`, `SubmitE2ETest`, `SubmitCommentE2ETest`, `VisitInterruptionE2ETest`, `AcceptanceActE2ETest`, `RealWorkOrderPortIntegrationTest`, `VisitTest`, `ActTest` | `test/java/ru/storeops/core/fulfillment/` |
| `LifecycleE2eTest` | `test/java/ru/storeops/core/e2e/` |
| `DirectoryApiTest` | `test/java/ru/storeops/core/directory/infrastructure/web/` |
| `DirectoryPersistenceTest` | `test/java/ru/storeops/core/directory/infrastructure/persistence/` |
| `ContractingApiTest` | `test/java/ru/storeops/core/contracting/infrastructure/web/` |
| `ContractingPersistenceTest` | `test/java/ru/storeops/core/contracting/infrastructure/persistence/` |
| `ContractTest` | `test/java/ru/storeops/core/contracting/domain/` |
| `AuthE2eTest`, `AuditE2eTest`, `UserManagementE2eTest`, `IdentityE2eSupport` | `test/java/ru/storeops/core/identity/infrastructure/web/` |
| `UserPersistenceIntegrationTest`, `AuditPersistenceIntegrationTest` | `test/java/ru/storeops/core/identity/infrastructure/persistence/` |
| `JwtTokenAdapterTest`, `SecurityIntegrationTest` | `test/java/ru/storeops/core/identity/infrastructure/security/` |
| `UserTest` | `test/java/ru/storeops/core/identity/domain/` |
| `NotificationRuleTest` | `test/java/ru/storeops/core/flow/domain/` |
| `NotificationFlowIntegrationTest` | `test/java/ru/storeops/core/flow/application/` |
| `NotificationsApiE2ETest` | `test/java/ru/storeops/core/flow/infrastructure/web/` |
| `PmSchedulerJobTest` | `test/java/ru/storeops/core/flow/infrastructure/persistence/` |
| `FlowTestDataSeeder` | `test/java/ru/storeops/core/flow/support/` |
| `SeedIntegrationTest` | `test/java/ru/storeops/core/seed/` |
| `GlobalExceptionHandlerTest` | `test/java/ru/storeops/core/shared/infrastructure/web/` |

**Веб.** Проверено по `web/src`: `cabinetsForRoles` — точные наборы кабинетов для каждой из 7 ролей и для комбинаций (`app/menu.test.tsx`, `:25-63`); `CabinetRouteGate` — чужой кабинет редиректит на «/», свой рендерится, union ролей, без ролей (`app/CabinetRouteGate.test.tsx`, `:74-104`); выбор панели по ролям на карточке — техник, директор, подрядчик и диспетчер (`pages/WorkOrderDetailsPage.test.tsx`, `:423-575`), кроме NETWORK_MANAGER; кнопка «Подтвердить акт» видна только D/A/OH (`:578-614`); скоуп NETWORK_MANAGER на странице магазинов (`pages/StoresPage.test.tsx`, `:575-597`). Веб дублирует бэк только в этих точках; кнопки записи в справочниках ролевым гейтом не закрыты — 403 бэка показывается тостом (`pages/StoresPage.test.tsx`, `:451`).

**Проверка ссылок.** Механизм §1 `roles.md` (стр. 9–14) и веб-часть §2 (стр. 18–30) разобраны ведущим агентом: 401 без токена и с мусорным токеном, публичный `/actuator/health` (`SecurityIntegrationTest`, `:32-44`, `:57-60`); маппинг 403/404/409/400/500 в problem+json (`GlobalExceptionHandlerTest`, `:37-57`); round-trip клеймов токена, отказ по истечении, подмене, чужому издателю (`JwtTokenAdapterTest`, `:40-95`); «колокольчик для всех ролей» — только DISPATCHER (`AppLayout.test.tsx`, `:88-92`). Остальные ссылки приложений проверены скриптом: существование файла, номер строки в диапазоне, код ответа в окне ±8 строк вокруг каждой негативной ссылки. Результат (2026-11-29, по этому файлу): 25 относительных ссылок — все ведут на существующие файлы; 713 уникальных ссылок «класс:строка» — класс существует, строка в диапазоне; 113 негативных ссылок — у каждой свой код ответа найден в окне ±8 строк; 118 позитивных — у 106 статус успеха найден в том же окне, остальные 12 просмотрены вручную (ассерт ниже по телу того же теста, хелпер создания данных или вызов сервиса без HTTP). Скрипт поймал две ошибки транскрипции — опечатку в имени класса и ссылку на начало теста вместо строки ассерта; обе исправлены.

## История изменений

- 2026-11-29 — создан по результатам аудита (main `4d52f25`).

# Диаграммы архитектуры (mermaid)

**Дата:** 2026-11-09 · **Основание:** `system-design.md` v0.5 (ADR-1…8), код `core/` (as-built пилота), `scripts/smoke.sh`, диаграммы состояний наряда — сверка 2026-11-28.
Три взгляда: as-built ядра пилота → C4 целевой схемы (L1 контекст, L2 контейнеры + подстановки пилота) → процесс «конвейер нарядов» по фактическому коду. Роли в переходах T0–T12 и их права — **источник истины по ролям**: `docs/roles.md`.

> Q1–Q6 заказчиком не подтверждены: 1С, карты и РФ-специфика на схемах — допущения аналитика, ядро от них не зависит.

---

## 1. Ядро пилота — as-built (ADR-8)

Гексагональный модульный монолит: шесть bounded-контекстов, домен на POJO, кросс-контекстное общение — только по id через порты published language. Все отклонения от целевой схемы — за исходящими портами (нижний ряд = точки замены).

```mermaid
flowchart TB
    CLIENT["Клиенты пилота — адаптивный веб: диспетчер · директор магазина · техник подрядчика"]

    subgraph CORE["storeops/core · гексагональный модульный монолит · Java 21 · Spring Boot 4.1"]
        direction TB
        API["Входящий адаптер — REST + Security<br/>/auth/login · /api/incidents · /api/work-orders · /api/visits · /api/contracts · /api/notifications<br/>идемпотентность операций — clientOperationId"]

        subgraph CTX["Bounded contexts — домен на POJO, без фреймворков"]
            direction LR
            identity["identity<br/>User · Role · ACL"]
            directory["directory<br/>Network · Store · Equipment · Sensor"]
            contracting["contracting<br/>Contractor · Contract · ServiceZone · SLAPolicy"]
            ops["ops<br/>Incident · PMPlan · WorkOrder"]
            fulfillment["fulfillment<br/>Visit · Acceptance · Act · Attachment · PartConsumption"]
            flowctx["flow<br/>SLA-таймеры · эскалации"]
        end

        PORTS["Published language — кросс-контекстное общение только по id<br/>WorkOrderPort · WorkOrderAggregateLookupPort · PmGenerationPort · SlaTimerPort · SlaTimerLookupPort<br/>ActLookupPort · UserLookupPort · SlaPolicyLookupPort · PmPlanUsagePort · ContractorLookupPort<br/>StoreLookupPort · ContractZoneLookupPort · NetworkStoresLookupPort"]

        subgraph OUT["Исходящие адаптеры — замены ADR-8, каждая за своим портом"]
            direction LR
            OUTBOX["OutboxPoller<br/>EVENTS_MODE=outbox-poller<br/>целевое: Kafka"]
            SLAP["SlaTimerPoller · 30 c<br/>таблица sla_timer в PG<br/>целевое: Temporal"]
            TOKP["TokenPort<br/>self-issued JWT HS256 · TTL 12 ч<br/>целевое: Keycloak"]
            STOR["StoragePort<br/>docker-том под фото<br/>целевое: MinIO S3"]
            NOTP["NotificationChannelPort<br/>in-app уведомления<br/>целевое: SMS · email"]
        end
    end

    subgraph VM["deploy/docker-compose.yml — single-VM пилот · ADR-7"]
        PG[("PostgreSQL 16 · БД storeops<br/>Flyway V1…V140 · демо-сид V200<br/>outbox · sla_timer · история статусов")]
    end

    CLIENT -->|"HTTPS · Bearer JWT"| API
    API -->|"application-сервисы"| CTX
    CTX <-.-> PORTS
    CTX -->|"JPA — домен и outbox в одной транзакции"| PG
    CTX -->|"инфраструктурные порты"| OUT
    OUT -->|"poll"| PG
    SLAP -.->|"wo.sla_escalated"| CTX
    OUTBOX -.->|"события wo.*"| NOTP
```

Доменные события не покидают транзакцию (outbox); поллеры 30-секундным тиком вывозят их в уведомления и SLA-эскалации. Пунктир — обращения через порты, сплошное — данные.

---

## 2. C4 — целевая архитектура (system-design §3)

### 2.1. Уровень 1 — контекст

Нагрузка двухкомпонентная: люди — низкочастотное OLTP, датчики — поток ~8–10 тыс сообщений/с с пиками ×3–5. Это причина ADR-1 — два контура.

```mermaid
C4Context
title System Context — storeops «Эксплуатация» · целевая архитектура

Enterprise_Boundary(tenants, "Заказчик — три торговые сети, ~5 000 магазинов") {
  Person(emp, "Сотрудник магазина", "Подает заявку при отказе оборудования")
  Person(disp, "Диспетчер", "Регистрирует заявки, назначает и закрывает наряды")
  Person(head, "Руководитель эксплуатации", "Контролирует SLA и эскалации")
  Person(mgr, "Менеджер сети", "Договоры, отчеты, scorecard подрядчиков")
  Person(dir, "Директор магазина", "Принимает выполненные работы")
  Person(tech, "Техник подрядчика", "Чек-ин, фото, чек-лист — 1 000–5 000 человек")
  System(sys, "storeops «Эксплуатация»", "Инциденты · ППР · наряды · телеметрия · обслуживание подрядчиками")
  System_Ext(iot, "IoT-датчики магазинов", "~100 на магазин, MQTT через шлюз с локальным буфером")
}

System_Ext(onesc, "1С:ERP — если подтвержден Q2", "Договоры и акты, батчи через коннектор")
System_Ext(tel, "Телефония / колл-центр", "Входящие заявки по webhook")
System_Ext(sms, "SMS / Push-провайдеры", "Уведомления по матрице событий")
System_Ext(maps, "Карты 2ГИС / Яндекс — зависит от Q1", "Гео чек-инов и сервисных зон")
System_Ext(ad, "AD / LDAP", "Корпоративные учетные записи, SSO")
System_Ext(bi, "BI · DataLens / Superset", "Отчеты сетям, MTTA/MTTR, scorecard")

Rel(emp, sys, "Заявка об отказе", "веб-кабинет")
Rel(disp, sys, "Регистрация, назначение, закрытие", "веб-кабинет · REST")
Rel(head, sys, "Панель SLA и эскалаций", "веб-кабинет")
Rel(mgr, sys, "Договоры и отчеты", "веб-кабинет")
Rel(dir, sys, "Приемка работ", "веб-кабинет")
Rel(tech, sys, "Исполнение нарядов", "Flutter offline-first, в пилоте адаптивный веб")
Rel(iot, sys, "Телеметрия ~8–10 тыс сообщ/с", "MQTT/TLS")
Rel(sys, onesc, "Акты и справочники", "асинхронный коннектор")
Rel(sys, tel, "Регистрация звонков", "webhook")
Rel(sys, sms, "Уведомления", "API провайдера")
Rel(sys, maps, "Геокодирование, зоны", "HTTP API")
Rel(sys, ad, "SSO", "LDAP / OIDC")
Rel(sys, bi, "Витрины данных", "реплика / витрины PG")
```

### 2.2. Уровень 2 — контейнеры

Связь контуров однонаправленная: телеметрия порождает события, ядро консьюмит; при недоступности ядра события копятся в Kafka. Автоинцидент рождается не мгновенно: правило держит порог и длительность, дедуп по (sensor, rule).

```mermaid
C4Container
title Container — storeops «Эксплуатация» · целевая архитектура

Person(disp, "Диспетчер")
Person(tech, "Техник подрядчика")

System_Boundary(platform, "СИСТЕМА «ЭКСПЛУАТАЦИЯ» storeops") {
  Container(spa, "Web SPA", "React + TypeScript", "Кабинеты: диспетчер · сеть · магазин · админ")
  Container(mob, "Приложение техника", "Flutter, offline-first", "Чек-ин, фото, чек-лист — в пилоте адаптивный веб")
  Container(gw, "API Gateway", "nginx / Kong", "TLS · статика SPA · reverse proxy /api")
  Container(kc, "Keycloak", "OIDC", "SSO · RBAC/ABAC · интеграция с AD")
  Container(core, "Операционное ядро", "Kotlin + Spring, модульный монолит", "Инциденты · наряды/ППР · подрядчики · справочники · приемка · уведомления · отчеты")
  Container(wf, "Temporal", "workflow engine", "ЖЦ наряда · SLA-таймеры · эскалации")
  ContainerDb(pg, "PostgreSQL 16", "OLTP + RLS", "Операционные данные · outbox · аудит")
  Container(kafka, "Kafka", "брокер", "Доменные события · телеметрия · audit log")
  ContainerDb(redis, "Redis", "кэш", "Кэш · идемпотентность")
  ContainerDb(minio, "MinIO", "S3", "Фото до/после · акты · документы")
  Container(emqx, "EMQX", "MQTT-брокер, кластер", "Прием телеметрии со шлюзов · LWT-детект офлайна магазина")
  Container(rules, "Rule Engine", "потоковая обработка", "Порог + длительность · дедуп · анти-flapping")
  ContainerDb(vm, "VictoriaMetrics", "TSDB", "Временные ряды телеметрии")
}

System_Ext(iotgw, "IoT-шлюзы магазинов", "Локальный буфер на сутки")
System_Ext(onesc, "1С:ERP — Q2", "Договоры, акты")
System_Ext(bi, "BI / DataLens", "Витрины и отчеты")

Rel(disp, spa, "Работает", "HTTPS")
Rel(tech, mob, "Работает офлайн-первым", "REST/mTLS при синке")
Rel(tech, spa, "Пилот без нативного мобайла", "HTTPS")
Rel(spa, gw, "API и WebSocket", "HTTPS")
Rel(mob, gw, "REST", "mTLS")
Rel(gw, kc, "Авторизация", "OIDC")
Rel(gw, core, "Проксирует /api", "HTTP")
Rel(core, wf, "Стартует workflow ЖЦ наряда", "gRPC")
Rel(core, pg, "Читает и пишет", "JDBC")
Rel(core, redis, "Кэширует", "RESP")
Rel(core, minio, "Фото и акты", "S3 API")
Rel(core, kafka, "Публикует и потребляет события", "outbox → publisher")
Rel(iotgw, emqx, "Телеметрия", "MQTT/TLS")
Rel(emqx, kafka, "Мост в топик телеметрии")
Rel(kafka, rules, "Поток показаний")
Rel(rules, vm, "Пишет метрики")
Rel(rules, kafka, "Событие автоинцидента")
Rel(kafka, core, "Доменные события к потребителям")
Rel(core, onesc, "Акты и справочники батчами", "HTTP / очередь")
Rel(bi, pg, "Читает витрины", "SQL")
```

### 2.3. Подстановки пилота (ADR-8)

| Целевая схема | В пилоте | Точка замены |
|---|---|---|
| Kafka | transactional outbox + poller, `EVENTS_MODE=outbox-poller` | `EventPublisher` / `OutboxPoller` |
| Temporal | `sla_timer` в PG + poll 30 с, эскалация L2 за 2 ч | `SlaTimerPort` / `SlaTimerPoller` |
| Keycloak | self-issued JWT HS256, TTL 12 ч | `TokenPort` |
| MinIO (S3) | локальный docker-том | `StoragePort` |
| SMS / Push | in-app уведомления, заглушки email/SMS | `NotificationChannelPort` |
| Flutter-мобайл | адаптивный веб подрядчика | — |
| Экспорт актов в 1С | акты DRAFT/CONFIRMED в БД, экспорта нет | коннектор, фаза 2 |

---

## 3. Процесс — «конвейер нарядов» (по коду)

Единый процесс для инцидентов и ППР: `WorkOrder` различает их полем `origin`, маршрут один. Статусы и переходы — из `WorkOrderStatus.java`, эндпоинты — из `scripts/smoke.sh`: это фактический процесс пилота, а не эскиз. Полная диаграмма состояний с условиями переходов — 3.1–3.3; stateDiagram в отчёте [session-2026-11-22-browser-manual](sessions/session-2026-11-22-browser-manual/README.md) сокращённая.

Главный путь: `NEW → ASSIGNED → ACKNOWLEDGED → EN_ROUTE → IN_PROGRESS → SUBMITTED → ACCEPTED → CLOSED`; ветки: `REOPENED` (после отклонения приёмки) и `CANCELLED` (до submit).

```mermaid
flowchart TD
    T1(["Заявка сотрудника магазина"]) --> REG
    T2(["Автоинцидент телеметрии — фаза 2<br/>порог + длительность · дедуп"]) --> REG
    T3(["Планировщик ППР · PMPlan<br/>cron-флаг есть, в пилоте выключен"]) --> REG

    subgraph LANE_D["Диспетчер"]
        REG["Регистрация · POST /api/incidents<br/>Incident = REGISTERED → WorkOrder NEW<br/>origin = INCIDENT / PM · приоритет × SLAPolicy"]
        ASSIGN["Назначение · assign → ASSIGNED<br/>подрядчик + техник · старт SLA-дедлайнов<br/>react · arrive · resolve — событие wo.assigned"]
        CANCEL["Отмена · cancel → CANCELLED<br/>допустима из статусов до submit"]
        CLOSE["Закрытие · close → CLOSED<br/>Incident → RESOLVED"]
    end

    subgraph LANE_T["Техник подрядчика"]
        ACK["Принял · acknowledge → ACKNOWLEDGED"]
        ENR["Выехал · en-route → EN_ROUTE"]
        CHK["Чек-ин · check-in → IN_PROGRESS<br/>геозона ~300 м · источник GPS|MANUAL (#180)<br/>открыт Visit"]
        WORK["Работы на объекте<br/>чек-лист · фото ДО · запчасти · фото ПОСЛЕ"]
        SUBM["Сдал · submit → SUBMITTED"]
    end

    subgraph LANE_S["Магазин · директор"]
        ACC{"Приёмка · acceptance<br/>ACCEPTED / REJECTED"}
        ACTN["Акт DRAFT — работы + запчасти<br/>→ CONFIRMED · экспорт в 1С — фаза 2"]
    end

    subgraph LANE_F["Система · фон"]
        SLAT["SLA-таймеры · flow · poll 30 c<br/>эскалация L1 → L2 за 2 ч · wo.sla_escalated"]
        NOTI["Outbox → уведомления in-app<br/>матрица: событие → роли"]
        HIST["История переходов · StatusChange"]
    end

    REG --> ASSIGN
    ASSIGN --> ACK
    ACK --> ENR
    ENR --> CHK
    CHK --> WORK
    WORK --> SUBM
    SUBM --> ACC
    ACC -->|"принято"| ACTN
    ACTN --> CLOSE
    ACC -->|"отклонено"| REO["REOPENED<br/>дедлайн resolve перезапускается"]
    REO -->|"переназначение на дублёра"| ASSIGN
    REO -->|"повторный выезд — новый визит, новые фото"| CHK
    WORK -.->|"cancel"| CANCEL
    SLAT -.->|"дедлайн пропущен"| ASSIGN
    ASSIGN -.->|"каждый переход пишет событие"| NOTI
    SUBM -.-> HIST
```

SLA-таймеры и уведомления идут фоном — это не этапы конвейера. Автозакрытие приёмки по таймеру — целевое поведение Temporal; в пилоте его закрывает эскалация.

### 3.1. Диаграмма состояний наряда (полная)

10 статусов, 10 команд, 19 рёбер. Условия — в 3.2 по номерам переходов.

```mermaid
stateDiagram-v2
    direction TB
    [*] --> NEW: T0 создание
    NEW --> ASSIGNED: T1 assign · диспетчерская
    REOPENED --> ASSIGNED: T2 assign · диспетчерская или подрядчик
    ASSIGNED --> ASSIGNED: T3 reassign · диспетчерская или подрядчик
    ACKNOWLEDGED --> ASSIGNED: T3 reassign
    EN_ROUTE --> ASSIGNED: T3 reassign
    IN_PROGRESS --> ASSIGNED: T3 reassign
    ASSIGNED --> ACKNOWLEDGED: T4 acknowledge · техник
    ACKNOWLEDGED --> EN_ROUTE: T5 en-route · техник
    EN_ROUTE --> IN_PROGRESS: T6 check-in · техник
    REOPENED --> IN_PROGRESS: T7 check-in · техник
    IN_PROGRESS --> SUBMITTED: T8 submit · техник
    SUBMITTED --> ACCEPTED: T9 accept · директор
    SUBMITTED --> REOPENED: T10 reject · директор
    ACCEPTED --> CLOSED: T11 close · диспетчерская
    NEW --> CANCELLED: T12 cancel · диспетчерская
    ASSIGNED --> CANCELLED: T12 cancel
    ACKNOWLEDGED --> CANCELLED: T12 cancel
    EN_ROUTE --> CANCELLED: T12 cancel
    IN_PROGRESS --> CANCELLED: T12 cancel
    CLOSED --> [*]
    CANCELLED --> [*]
```

Чего в схеме нет: выходов из `CLOSED` и `CANCELLED`; отмены из `REOPENED`, `SUBMITTED`, `ACCEPTED`; reassign из `NEW` и `REOPENED` (там только assign), из `SUBMITTED`, `ACCEPTED`; автозакрытия приёмки по таймеру.

### 3.2. Условия переходов

Обозначения. «Диспетчерская» — `DISPATCHER`, `ADMIN`, `OPERATIONS_HEAD`; «подрядчик» — `CONTRACTOR_MANAGER`; «техник» — `TECHNICIAN`, назначенный на наряд; «директор» — `STORE_DIRECTOR` магазина наряда. Коды отказа: 400 — невалидное тело, 401 — нет аутентификации, 403 — не та роль или скоуп, 404 — наряда нет либо он вне скоупа инициатора, 409 — не тот статус или нарушен инвариант.

| ID | Переход | Команда | Роль | Обязательные поля | Инварианты |
|---|---|---|---|---|---|
| T0 | ∅ → `NEW` | `POST /api/incidents` | `DISPATCHER`, `ADMIN`, `NETWORK_MANAGER`, `STORE_DIRECTOR` (свой магазин) | `storeId`, `category` ≤ 64, `priority`, `description` | инцидент создаётся вместе с нарядом origin=INCIDENT |
| T0 | ∅ → `NEW` | `POST /api/work-orders` | диспетчерская | `storeId`, `origin`, `title`, `priority` | origin=INCIDENT ⇒ `incidentId` инцидента без наряда и тот же магазин; origin=PM ⇒ `pmPlanId` плана, магазин в сети плана, нет активного наряда на пару «план, магазин» (409); наряд в скоупе инициатора (404) |
| T0 | ∅ → `NEW` | `POST /api/pm-plans/{id}/generate` | диспетчерская | — | план активен; один активный наряд на пару «план, магазин»; план в сети инициатора (404); ночной планировщик — тот же код, в пилоте выключен |
| T1 | `NEW` → `ASSIGNED` | `POST /api/work-orders/{id}/assign` | диспетчерская | `contractorId` | активный договор покрывает магазин (403); техник, если задан, — активный `TECHNICIAN` этого подрядчика; наряд в скоупе инициатора (404); заводятся SLA-дедлайны и таймеры |
| T2 | `REOPENED` → `ASSIGNED` | `POST /api/work-orders/{id}/assign` | диспетчерская; подрядчик — только наряд своего подрядчика | `contractorId` (у подрядчика — свой, иначе 403) | то же, что T1; флаги SLA сбрасываются |
| T3 | `ASSIGNED` … `IN_PROGRESS` → `ASSIGNED` | `POST /api/work-orders/{id}/reassign` | диспетчерская; подрядчик — свой подрядчик | `contractorId` | то же, что T1; окно перезаписывается только при передаче обоих краёв; активный визит прерывается (`INTERRUPTED`); таймеры и флаги SLA сбрасываются |
| T4 | `ASSIGNED` → `ACKNOWLEDGED` | `POST /api/work-orders/{id}/acknowledge` | назначенный техник | — | таймер REACTION → MET |
| T5 | `ACKNOWLEDGED` → `EN_ROUTE` | `POST /api/work-orders/{id}/en-route` | назначенный техник | — | — |
| T6 | `EN_ROUTE` → `IN_PROGRESS` | `POST /api/work-orders/{id}/check-in` | назначенный техник | `latitude`, `longitude`, `source` = `GPS` или `MANUAL`; `accuracyM` только с `GPS` (400) | активного визита нет (409); геозона считается и фиксируется, но не блокирует; повтор с тем же `clientOperationId` → 200 без перехода |
| T7 | `REOPENED` → `IN_PROGRESS` | `POST /api/work-orders/{id}/check-in` | назначенный техник | то же, что T6 | то же; «Принять» и «Выехал» не повторяются, данные прошлого визита не переиспользуются |
| T8 | `IN_PROGRESS` → `SUBMITTED` | `POST /api/work-orders/{id}/submit` | назначенный техник | — | есть активный визит этого техника; на визите хотя бы одно `PHOTO_BEFORE` и хотя бы одно `PHOTO_AFTER`; чек-лист непуст и соответствует шаблону (или свободный); комментарий сохраняется в истории |
| T9 | `SUBMITTED` → `ACCEPTED` | `POST /api/work-orders/{id}/acceptance` | директор | `decision` = `ACCEPTED` | создаётся акт DRAFT |
| T10 | `SUBMITTED` → `REOPENED` | `POST /api/work-orders/{id}/acceptance` | директор | `decision` = `REJECTED`, `comment` (иначе 400) | дедлайн и таймер RESOLUTION перезапускаются, `resolutionBreached` сбрасывается |
| T11 | `ACCEPTED` → `CLOSED` | `POST /api/work-orders/{id}/close` | диспетчерская | — | подтверждать акт не требуется; таймеры отменяются, связанный инцидент → `RESOLVED` |
| T12 | `NEW` … `IN_PROGRESS` → `CANCELLED` | `POST /api/work-orders/{id}/cancel`; каскадом — `POST /api/incidents/{id}/cancel` (`DISPATCHER`, `ADMIN`; наряд `NEW` или `ASSIGNED`) | диспетчерская | `reason` (иначе 400) | по команде на наряде активный визит прерывается; таймеры отменяются |

### 3.3. Ациклические ветки

Циклы в схеме 3.1 создают только три возвратных перехода: T3, T2 и T7. Каждый из них открывает новый виток — тот же статус с номером k+1. Виток — отрезок жизни наряда между двумя возвратами; первый проход — виток 0. Внутри витка статус только растёт, возврат всегда ведёт в виток k+1, поэтому в каждой схеме ниже статус не повторяется. Номер витка существует только на рисунке: в коде и базе его нет.

С1 — основной путь (виток 0). Вход — создание наряда. Выход — `CLOSED`. Из `NEW` … `IN_PROGRESS` возможна отмена (С2), из `ASSIGNED` … `IN_PROGRESS` — переназначение (С3), после сдачи — отклонение (С4 или С5).

```mermaid
stateDiagram-v2
    direction TB
    [*] --> NEW: T0 создание
    NEW --> ASSIGNED: T1 assign · диспетчерская
    ASSIGNED --> ACKNOWLEDGED: T4 acknowledge · техник
    ACKNOWLEDGED --> EN_ROUTE: T5 en-route · техник
    EN_ROUTE --> IN_PROGRESS: T6 check-in · техник
    IN_PROGRESS --> SUBMITTED: T8 submit · техник
    SUBMITTED --> ACCEPTED: T9 accept · директор
    ACCEPTED --> CLOSED: T11 close · диспетчерская
    CLOSED --> [*]
```

С2 — отмена. Вход — любой статус от `NEW` до `IN_PROGRESS` любого витка. Выход — `CANCELLED`, статус конечный. Из `SUBMITTED` и позже отмены нет.

```mermaid
stateDiagram-v2
    direction TB
    [*] --> NEW
    NEW --> ASSIGNED: T1
    ASSIGNED --> ACKNOWLEDGED: T4
    ACKNOWLEDGED --> EN_ROUTE: T5
    EN_ROUTE --> IN_PROGRESS: T6
    IN_PROGRESS --> SUBMITTED: T8
    SUBMITTED --> [*]: дальше С1
    NEW --> CANCELLED: T12 cancel
    ASSIGNED --> CANCELLED: T12 cancel
    ACKNOWLEDGED --> CANCELLED: T12 cancel
    EN_ROUTE --> CANCELLED: T12 cancel
    IN_PROGRESS --> CANCELLED: T12 cancel
    CANCELLED --> [*]
```

С3 — переназначение. Вход — исполнительский статус витка k. Один возврат T3 открывает виток k+1, активный визит прерывается, дальше цепочка как в С1. Выход — `CLOSED` либо `REOPENED` витка k+1 (переход в С4 или С5).

```mermaid
stateDiagram-v2
    direction TB
    state "ASSIGNED · виток k" as A1
    state "ACKNOWLEDGED · виток k" as K1
    state "EN_ROUTE · виток k" as R1
    state "IN_PROGRESS · виток k" as P1
    state "ASSIGNED · виток k+1" as A2
    state "ACKNOWLEDGED · виток k+1" as K2
    state "EN_ROUTE · виток k+1" as R2
    state "IN_PROGRESS · виток k+1" as P2
    state "SUBMITTED · виток k+1" as S2
    state "REOPENED · виток k+1" as RE2
    [*] --> A1
    A1 --> K1: T4
    K1 --> R1: T5
    R1 --> P1: T6
    A1 --> A2: T3 reassign
    K1 --> A2: T3 reassign
    R1 --> A2: T3 reassign
    P1 --> A2: T3 reassign
    A2 --> K2: T4 acknowledge · техник
    K2 --> R2: T5 en-route · техник
    R2 --> P2: T6 check-in · техник
    P2 --> S2: T8 submit · техник
    S2 --> ACCEPTED: T9 accept · директор
    ACCEPTED --> CLOSED: T11 close · диспетчерская
    S2 --> RE2: T10 reject · директор
    CLOSED --> [*]
    RE2 --> [*]: выход в С4 или С5 с витка k+2
```

С4 — доработка тем же техником. Вход — `SUBMITTED` витка k после отклонения. T7 открывает виток k+1 и ведёт сразу в работу: «Принять» и «Выехал» не повторяются. Выход — `CLOSED` либо снова `REOPENED` (тогда С4 или С5 повторяются уже с витка k+2).

```mermaid
stateDiagram-v2
    direction TB
    state "SUBMITTED · виток k" as S1
    state "REOPENED · виток k" as RE1
    state "IN_PROGRESS · виток k+1" as P2
    state "SUBMITTED · виток k+1" as S2
    state "REOPENED · виток k+1" as RE2
    [*] --> S1
    S1 --> RE1: T10 reject · директор
    RE1 --> P2: T7 check-in · техник
    P2 --> S2: T8 submit · техник
    S2 --> ACCEPTED: T9 accept · директор
    ACCEPTED --> CLOSED: T11 close · диспетчерская
    S2 --> RE2: T10 reject · директор
    CLOSED --> [*]
    RE2 --> [*]: выход в С4 или С5 с витка k+2
```

С5 — смена исполнителя после отклонения. Вход тот же, что у С4. T2 открывает виток k+1 с полного цикла исполнителя. Выход тот же.

```mermaid
stateDiagram-v2
    direction TB
    state "SUBMITTED · виток k" as S1
    state "REOPENED · виток k" as RE1
    state "ASSIGNED · виток k+1" as A2
    state "ACKNOWLEDGED · виток k+1" as K2
    state "EN_ROUTE · виток k+1" as R2
    state "IN_PROGRESS · виток k+1" as P2
    state "SUBMITTED · виток k+1" as S2
    state "REOPENED · виток k+1" as RE2
    [*] --> S1
    S1 --> RE1: T10 reject · директор
    RE1 --> A2: T2 assign · диспетчерская или подрядчик
    A2 --> K2: T4 acknowledge · техник
    K2 --> R2: T5 en-route · техник
    R2 --> P2: T6 check-in · техник
    P2 --> S2: T8 submit · техник
    S2 --> ACCEPTED: T9 accept · директор
    ACCEPTED --> CLOSED: T11 close · диспетчерская
    S2 --> RE2: T10 reject · директор
    CLOSED --> [*]
    RE2 --> [*]: выход в С4 или С5 с витка k+2
```

---

## 4. User journey — техник подрядчика (пилот)

Техник — центральная persona системы (ADR-4, D1): мобильный пользователь, работающий на объектах. Оценка шага 0–5 — субъективный комфорт; линия настроения показывает, где трение. Провалы (2 и 1) — осознанные ограничения пилота: offline-режима нет (D1, нужен стабильный интернет на объекте), карт и нативной камеры нет. Их закрывает MVP-полный: Flutter offline-first с локальной очередью операций (ADR-4).

```mermaid
journey
    title День техника подрядчика — пилот storeops
    section Приём наряда
      Диспетчер назначил подрядчика и техника: 4: Диспетчер, Техник
      Уведомление wo.assigned в in-app: 5: Техник
      Карточка наряда — SLA-дедлайны и оборудование: 4: Техник
      Подтверждение приёма — acknowledge: 5: Техник
    section Дорога
      Статус «выезжаю» — en-route: 4: Техник
      Маршрут до магазина — карт в пилоте нет: 3: Техник
    section На объекте
      Чек-ин по гео — геозона ~300 м (при отказе гео — ввод вручную с пометкой): 4: Техник
      Работа в подвале или холодном цеху — сеть обязательна: 2: Техник
      Чек-лист по оборудованию: 4: Техник
      Фото ДО и ПОСЛЕ через камеру — file input: 3: Техник
      Фиксация заменённой запчасти: 4: Техник
      Сдача работ — submit: 5: Техник
    section Приёмка и закрытие
      Ожидание решения директора: 3: Техник
      Отклонение — повторный выезд и новые фото: 1: Техник
      Принято — акт DRAFT формируется сам: 5: Техник, Директор
      Наряд закрыт — инцидент RESOLVED: 5: Диспетчер, Техник
```

---

## 5. Sequence — полный процесс, все роли и статусы

Взаимодействие по шагам: четыре роли, API ядра, SLA-контур и уведомления. Каждый переход подписан статусом (`WorkOrder`, а по ходу — `Incident`, `Visit`, `Act`). Эндпоинты — из `openapi.yaml` и `smoke.sh`.

```mermaid
sequenceDiagram
    autonumber
    actor EMP as Сотрудник магазина
    actor TRG as Телеметрия / Rule engine
    actor DSP as Диспетчер
    participant API as core · REST API
    participant OUT as outbox → уведомления
    participant FLOW as flow · SLA-таймеры
    actor TECH as Техник подрядчика
    actor DIR as Директор магазина

    alt Триггер 1 · заявка — основной в пилоте
        EMP->>DSP: Обращение об отказе оборудования
        DSP->>API: POST /api/incidents
    else Триггер 2 · автоинцидент — фаза 2
        TRG->>API: порог + длительность · дедуп (sensor, rule)
    else Триггер 3 · ППР
        DSP->>API: POST /api/pm-plans/{id}/generate (cron в пилоте выключен)
    end
    Note over API: Incident REGISTERED → WorkOrder NEW<br/>origin = INCIDENT / PM · приоритет × SLAPolicy

    DSP->>API: POST /work-orders/{id}/assign — подрядчик + техник
    Note over API: ASSIGNED · SLA-дедлайны стартуют: react · arrive · resolve
    API-->>OUT: wo.assigned — outbox, одна транзакция с доменом
    OUT-->>TECH: уведомление in-app

    loop SLA-контроль · фоном до close или cancel · poll 30 c
        FLOW->>API: тик — проверка sla_timer
        alt дедлайн пропущен
            API-->>FLOW: wo.sla_escalated — L1, затем L2 за 2 ч
            FLOW-->>OUT: эскалация
            OUT-->>DSP: уведомление диспетчеру
            DSP->>API: POST /work-orders/{id}/reassign — дублёр
            Note over API: → ASSIGNED · SLA-отсчёт перезапущен
        end
    end

    TECH->>API: POST /work-orders/{id}/acknowledge
    Note over API: ACKNOWLEDGED
    TECH->>API: POST /work-orders/{id}/en-route
    Note over API: EN_ROUTE
    TECH->>API: POST /work-orders/{id}/check-in — гео + clientOperationId
    Note over API: IN_PROGRESS · открыт Visit (IN_PROGRESS)<br/>геозона ~300 м фиксируется
    TECH->>API: PUT /visits/{id}/checklist
    TECH->>API: POST /visits/{id}/photos — фото ДО и ПОСЛЕ
    TECH->>API: POST /visits/{id}/parts — расход запчастей
    TECH->>API: POST /work-orders/{id}/submit
    Note over API: SUBMITTED · Visit COMPLETED · wo.submitted

    DIR->>API: POST /work-orders/{id}/acceptance
    alt decision = ACCEPTED
        Note over API: ACCEPTED · Act DRAFT — ACT-YYYY-NNNNNN<br/>работы + запчасти, сумма уточняется
        DSP->>API: POST /work-orders/{id}/close
        Note over API: CLOSED · Incident RESOLVED
        DSP->>API: POST /acts/{id}/confirm — сумма
        Note over API: Act CONFIRMED · экспорт в 1С — фаза 2 (Q2)
    else decision = REJECTED
        Note over API: REOPENED · дедлайн resolve перезапущен · wo.rejected
        alt Повторный выезд тем же техником
            TECH->>API: POST /check-in — новый Visit, новые фото
            Note over API: IN_PROGRESS → снова до SUBMITTED
        else Смена подрядчика или техника
            DSP->>API: POST /assign — из REOPENED → ASSIGNED
        end
    end

    opt Отмена — до submit
        DSP->>API: POST /work-orders/{id}/cancel
        Note over API: CANCELLED — из NEW…IN_PROGRESS
        DSP->>API: POST /incidents/{id}/cancel
        Note over API: Incident CANCELLED — из REGISTERED / IN_PROGRESS
    end
```

Точности ради: `reassign` доступен из активных статусов (ASSIGNED…IN_PROGRESS → ASSIGNED), из REOPENED возвращение идёт через `assign` (NEW|REOPENED → ASSIGNED). Переход инцидента в IN_PROGRESS в пилоте нигде не вызывается — статус зарезервирован в домене, фактический путь REGISTERED → RESOLVED. Автозакрытие приёмки по таймеру — целевое поведение Temporal, в пилоте его подстраховывает эскалация.

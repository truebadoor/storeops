# Диаграммы архитектуры (mermaid)

**Дата:** 2026-11-09 · **Основание:** `system-design.md` v0.5 (ADR-1…8), код `core/` (as-built пилота), `scripts/smoke.sh`.
Три взгляда: as-built ядра пилота → C4 целевой схемы (L1 контекст, L2 контейнеры + подстановки пилота) → процесс «конвейер нарядов» по фактическому коду.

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

Единый процесс для инцидентов и ППР: `WorkOrder` различает их полем `origin`, маршрут один. Статусы и переходы — из `WorkOrderStatus.java`, эндпоинты — из `scripts/smoke.sh`: это фактический процесс пилота, а не эскиз.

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

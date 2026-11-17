# storeops core — конвенции разработки (MVP-пилот)

Модульный монолит (ADR-1): Hexagonal Architecture + DDD, Java 21, Spring Boot **4.1**, Maven, PostgreSQL 16, Flyway.

## Быстрый старт

```bash
./mvnw test                     # все тесты (unit + интеграционные на Testcontainers PG)
./mvnw spring-boot:run          # локальный запуск (нужен PG на localhost:5432; dev-секрет JWT вшит)
docker compose -f ../deploy/docker-compose.yml up -d --build   # пилотный запуск
```

Параллельная работа агентов: свой каталог сборки — `./mvnw -Dbuild.dir=target/<буква> test -Dtest='<свои тесты>'`
(полный прогон всей сюиты делает координатор в Этапе 2; `target/` общий не использовать, пока работают агенты).

## Структура (гексагон внутри каждого bounded context)

```
src/main/java/ru/storeops/core/<ctx>/
  domain/            агрегаты (POJO, БЕЗ Spring/JPA-аннотаций), VO, доменные события,
                     инварианты (нарушение → DomainRuleViolationException), порты репозиториев
  application/       use cases (@Transactional), входные порты, вызовы портов соседних контекстов
  infrastructure/
    persistence/     JPA-модели (@JdbcTypeCode(SqlTypes.JSON) для jsonb), MapStruct-мапперы
                     домен↔JPA, реализации репозиториев
    web/             REST-контроллеры (тонкие: только HTTP↔DTO), DTO-records
```

Контексты: `directory`, `contracting`, `identity`, `ops`, `fulfillment`, `flow`.
Кросс-контекстно — **только по id + через порты application-слоя** (пример: `fulfillment` → `WorkOrderPort` из `ops`), никаких JPA-связей между контекстами.

## Что уже есть (не дублировать!)

- `shared.domain`: `AggregateRoot` (регистрация событий, `pullDomainEvents`), `DomainEvent`, `Role`, `NotFoundException` (404), `AccessDeniedException` (403), `DomainRuleViolationException` (409).
- `shared.application.port`: `ClockPort`, `CurrentUserPort` (+`CurrentUser`, `requireRole(...)`), `EventPublisher` (outbox), `StoragePort`, `TokenPort` (identity).
- `shared.application`: `PageRequest`/`PageResponse`/`SortOrder`.
- `shared.infrastructure.web`: `GlobalExceptionHandler` (RFC 7807 — новые типы ошибок добавляйте туда).
- identity: `JwtTokenAdapter` (issue/decode), `SecurityConfig` (permit: /auth/login, /actuator/health, swagger), `SecurityContextCurrentUserPort`.
- flow: outbox (`EventPublisher.publish` внутри транзакции → poller → `DomainEventHandler`), `OutboxPoller.tick()`.
- storage: `LocalDiskStorageAdapter`.

### Контракты портов между контекстами (published language — зафиксированы координатором)

| Порт (место) | Провайдер | Потребители |
|---|---|---|
| `WorkOrderPort`, `WorkOrderSnapshot` (ops.application) | ops | fulfillment, flow |
| `PmGenerationPort` (ops.application) | ops | flow (@Scheduled генератор) |
| `SlaPolicyLookupPort`, `SlaPolicySnapshot` (contracting.application) | contracting | ops |
| `UserLookupPort`, `UserSnapshot` (identity.application) | identity | ops, flow |
| `StoreLookupPort`, `StoreSnapshot` (directory.application) | directory | fulfillment |
| `SlaTimerPort` (flow.application) | flow | ops |
| `ActLookupPort` (ops.application) | fulfillment (адаптер) | ops |
| `ContractZoneLookupPort` (ops.application) | contracting (адаптер) | ops |
| `SlaTimerLookupPort` (ops.application) | flow (адаптер) | ops |
| `WorkOrderAggregateLookupPort` (ops.application) | fulfillment (адаптер) | ops |
| `ContractorLookupPort` (contracting.application) | contracting | ops |
| `PmPlanUsagePort` (contracting.application) | ops (адаптер) | contracting (проверка использования SLA-политики) |

Реализация порта — адаптер/сервис в провайдере; менять сигнатуры только через координатора.
Consumer-side lookup-порты (интерфейс в контексте-потребителе, адаптер в контексте-владельце данных — `ActLookupPort`, `ContractZoneLookupPort`, `SlaTimerLookupPort`, `WorkOrderAggregateLookupPort`, `PmPlanUsagePort`) — та же published language-дисциплина: сигнатура живёт у потребителя, реализация у провайдера.

## TDD — обязательный порядок

1. **Домен** — чистый JUnit5+AssertJ (без Spring): happy-path + corner-cases инвариантов.
2. **Адаптеры** — класс extends `testsupport.AbstractIntegrationTest` (Testcontainers PG, полный контекст): репозитории, уникальности, транзакции, outbox-события.
3. **E2E API→service→DB** — `AbstractIntegrationTest` + `@AutoConfigureMockMvc`: HTTP-запрос с Bearer-токеном (`JwtTokenAdapter#issue`), проверка статуса/тела/эффекта в БД/прав (401/403/409/404).
4. Порты соседних контекстов и инфраструктуры — Mockito/фейки; даты — `TestClockConfiguration.CLOCK` (FixedClock, `advance(...)`).

## Бут 4 отличия (важно, агенты знают Boot 3)

- Тестовые аннотации: `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest` / `.AutoConfigureMockMvc` (не `org.springframework.boot.test.autoconfigure...`).
- Jackson 3 (`tools.jackson.databind.ObjectMapper`); ISO-даты из коробки.
- Spring Security 7: `NimbusJwtEncoder.withSecretKey(k).algorithm(MacAlgorithm.HS256)`, заголовок `JwsHeader.with(...)`, claim `iss` обязан быть URL (`https://storeops.core`).
- Стартеры: `spring-boot-starter-webmvc` (не `-web`). **pom.xml заморожен — зависимости не добавлять**; недостающее — в отчёт координатору.
- MockMvc: `getContentAsString()` бросает checked `UnsupportedEncodingException` → тестовый метод объявляет `throws Exception`.
- JPA-модели: типы полей ТОЧНО соответствуют V1 (`int` в БД → `Integer`/`int` в entity + при несовпадении `columnDefinition`; `char(3)` → `columnDefinition="char(3)"`), иначе `ddl-auto=validate` валит контекст ВСЕХ интеграционных тестов модуля.
- Query-method имена репозиториев должны совпадать с реальными полями entity (ошибка «No property X found» валит поднятие контекта у всех — @Repository бины создаются на старте).

## Правила

- **Диапазоны миграций Flyway** строго по владельцу: A — `V100–109`, B — `V110–119`, C — `V120–129`, D — `V130–139`, E — `V140–149`, F — `V200+` (seed). Схема V1 не меняется; дыры в схеме — в отчёт координатору (не править V1!). Правки вне своей зоны запрещены.
- Сущности: uuid PK, `created_at`/`updated_at`, статусы — varchar + CHECK в БД и enum в домене; время — `Instant` (UTC); jsonb — `Map<String,Object>`/списки.
- Авторизация: `currentUserPort.requireRole(...)` в application-слое; ABAC-скоуп — фильтры запросов по `CurrentUser` (networkId/storeId/contractorId); подрядчик видит только свои наряды.
- События: агрегат регистрирует → application публикует `eventPublisher.publish(...)` в той же транзакции после сохранения. Типы: `wo.created|assigned|reassigned|acknowledged|en_route|checkin|submitted|accepted|rejected|closed|cancelled`, `wo.sla_breached`, `incident.created`, `pm.generated`, `act.created|confirmed`.
- Аудит: пишется обработчиком `DomainEventHandler` (append-only; UPDATE/DELETE заблокированы триггером БД).
- Тексты ошибок/сообщения — по-русски; идентификаторы и код — по-английски.
- Контроллеры тонкие; валидация тела — `@Valid` + jakarta annotations; доменные инварианты — в агрегатах.
- Каждый use case — метод application-сервиса с юнит/интеграционным тестом; имя теста отражает сценарий (`assign_workOrderFromNewToAssigned`, `assign_duplicateAssignmentConflicts`...).

## Запуск пилота

```bash
cd ../deploy && cp .env.example .env && <задать JWT_SECRET, PG_PASSWORD>
docker compose up -d --build
# http://localhost:8080/swagger-ui.html , health: /actuator/health
```

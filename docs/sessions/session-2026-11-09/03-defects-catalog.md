# 03. Каталог дефектов и решений сессии

Каждая запись: симптом → причина → фикс → урок. Сгруппировано по слоям. Это самый переиспользуемый слой знаний сессии: половина пунктов стреляет в любом следующем Spring Boot 4 / мультиагентном проекте.

## A. Spring Boot 4 / Spring Security 7 / Jackson 3 (переход с Boot 3)

| # | Симптом | Причина | Фикс / правило |
|---|---|---|---|
| A1 | Тест-аннотации «package does not exist» | Boot 4 перенёс тестовые авто-конфигурации: `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest/AutoConfigureMockMvc` (было `boot.test.autoconfigure.web.servlet`) | Использовать новые пакеты; список отличий — в `core/README.md` |
| A2 | Контекст падает: `Failed to bind properties 'spring.jackson.serialization'` | Boot 4 = **Jackson 3** (`tools.jackson`); `write-dates-as-timestamps` удалён, ISO-даты включены по умолчанию | Не переносить Jackson-2 конфиги слепо |
| A3 | `iss` claim отклоняется («Unable to convert claim to URL») | Security 7 требует URL в issuer | Issuer = `https://storeops.core` |
| A4 | JWT-декодер пропускает истёкший токен в тестах с фиксированными часами | NimbusJwtDecoder валидирует exp по wall-clock, а не по ClockPort | Явная проверка `jwt.getExpiresAt()` vs ClockPort в `JwtTokenAdapter` (заодно детерминизм тестов) |
| A5 | API encoder/decoder «cannot find symbol» | Security 7: `NimbusJwtEncoder.withSecretKey(k).algorithm(MacAlgorithm.HS256)`, заголовок `JwsHeader.with(...)`, у декодера нет `mustBeSigned()` | См. `JwtTokenAdapter` — рабочая матрица HS256 self-issued |
| A6 | Стартеры «does not exist» | Boot 4 переименовал: `spring-boot-starter-webmvc` (не `-web`), модульные `-test` стартеры | pom заморожен координатором; агентам зависимости не добавлять |
| A7 | Тесты падают на `getContentAsString()` | Boot 4: MockMvc бросает checked `UnsupportedEncodingException` | Тестовый метод объявляет `throws Exception` |

## B. Spring-паттерны (нашли в собственном коде)

| # | Симптом | Причина | Фикс / правило |
|---|---|---|---|
| B1 | Бин порта **вообще не создаётся**, контекст падает (`WorkOrderService` без зависимости) | **`@ConditionalOnMissingBean` на обычном `@Component` самоотменяется**: условие видит собственное pending-определение | Не использовать на сканируемых компонентах — только в auto-configuration/`@Configuration` с порядком; либо управлять вручную (удалить заглушку, когда появится настоящий адаптер) |
| B2 | События outbox навсегда `NEW`, обработчики перезапускаются (прод); в тестах не воспроизводится | `@Transactional` на `tick()` **не работает у raw-`new` объекта** (нет прокси): dirty-checking detached-сущностей не флэшится, `FOR UPDATE SKIP LOCKED` без tx бесполезен | `@Transactional` на `@Scheduled`-методе шедулера (бин → прокси) + явный `save()` в poller; **тест через прокси-путь** (вызов шедулера, не poller напрямую). Нашёл агент B на код-ревью своего смежного кода |
| B3 | `NoUniqueBeanDefinitionException` в части контекстов | Два `@Primary`-бина одного типа: адаптер провайдера получил `@Primary` для перекрытия временной заглушки, а заглушку удалили | `@Primary` снимать вместе с удалением заглушки; правило: `@Primary` только у тестовых фейков |
| B4 | Entity несоответствия валили **контекст всех** интеграционных тестов | `ddl-auto=validate` + поле `Long` против колонки `int` (sla_policy), `String` против `char(3)` (act.currency) | Типы entity = типам V1 точно; `char(3)` → `columnDefinition`/`@JdbcTypeCode(Types.CHAR)`; у остальных — `Integer` |
| B5 | Контекст падает на старте: «No property 'work' found for type AcceptanceEntity» | Derived query-method имя репозитория не совпало с полем entity; `@Repository` бины создаются на старте → падение глобальное | Имена query-method сверять с полями; симптом «падает контекст у всех» → искать чей-то бин репозитория |
| B6 | bulk-DELETE зон договора **молча** терял вставленные следом зоны при activate | `@Modifying` без `clearAutomatically` — managed-копии подавляли re-INSERT тех же PK | `@Modifying(clearAutomatically=true, flushAutomatically=true)` для bulk-операций |
| B7 | «Too many clients already» в полном прогоне | Много Spring-контекстов × Hikari по 10 соединений на PG с 100 коннектами | Контейнер `max_connections=300` + `hikari.maximum-pool-size: 8` в test-профиле |
| B8 | Загрузка фото сломалась бы на проде | Дефолт Spring multipart = 1 МБ против намерения 20 МБ | `spring.servlet.multipart.max-file-size` в application.yml (конфигурацию лимитов не доверять дефолтам) |
| B9 | 404-ответ на несмапленный путь превращался в 500 | Boot 3.2+/4 бросает `NoResourceFoundException`/`NoHandlerFoundException`, generic-хендлер давал 500 | Явные `@ExceptionHandler` для обоих в `GlobalExceptionHandler` |

## C. Общая тестовая БД (мультиагентная специфика)

| # | Симптом | Причина | Фикс / правило |
|---|---|---|---|
| C1 | Тесты сида видели 0 строк, хотя сид применён | Чужой тест-фикстура делала `DELETE FROM work_order` без WHERE в общей БД | Скоупировать cleanup по фикстуре; критичные от полноты данных тесты (seed) — **на отдельной БД** контейнера (`storeops_seed`), сид применяется заново |
| C2 | CI: поиск `q` вернул лишний магазин | Глобальный ассерт на общей БД + другой порядок выполнения на runner'е | Ассерты списков в общей БД — со скоупом (networkId); считать «всего N» глобально нельзя |
| C3 | `uuid = character varying` в JDBC-тестах | JdbcTemplate биндит `String` как varchar для uuid-колонки | Передавать `java.util.UUID` объекты (или `?::uuid` в SQL) |
| C4 | Lifecycle-тест сломал чужой тест после себя | Остатки данных сценария в общей БД | `@AfterEach` FK-безопасный cleanup (порядок: дети → родители, contract_zone ДО contract); повторный прогон не должен зависеть от предыдущего |
| C5 | Тест-класс ловил бизнес-хендлеры соседей | Тестовый poller получил `List<DomainEventHandler>` всех бинов контекста; бизнес-хендлер падал на тестовом payload → rollback-only | В тестовом poller'е — **явный список** только своих хендлеров |

## D. CI / платформа (Windows → Linux)

| # | Симптом | Причина | Фикс |
|---|---|---|---|
| D1 | CI: `./mvnw: Permission denied` (exit 126) | Git на Windows не сохранил exec-бит | `git update-index --chmod=+x core/mvnw` + коммит |
| D2 | Smoke: инцидент 400 «Некорректный формат» только на Windows | curl.exe перекодирует кириллицу из argv в ANSI → битый UTF-8 в JSON | Тело запроса писать в файл и слать `--data-binary @file` |
| D3 | Повторный smoke: чек-ин 403 | Фиксированный `clientOperationId` на той же БД → идемпотентность отработала «против» повтора | `RUN_ID="$(date +%s)-$$"` в идемпотентных id; smoke стал повторяемым на живой БД |

## E. Домен/данные (мелкие, но коварные)

| # | Симптом | Причина | Фикс |
|---|---|---|---|
| E1 | После REOPENED reassign давал 409 | Матрица: `REOPENED → ASSIGNED` входит в **assign**, не reassign (у reassign входы ASSIGNED..IN_PROGRESS) | Тест LifecycleE2eTest фиксирует контракт |
| E2 | Уведомление «диспетчеру сети» не доставлено | Получатель-диспетчер в тестовом сиде без `network_id`, резолв идёт по сети | Матрица уведомлений требует скоупа у получателя; сид — с network_id |
| E3 | Record с аксессором-«дубликатом» не компилируется | Свой метод `networkId()` с другим возвращаемым типом конфликтует с аксессором record | Не переопределять аксессоры record другим типом |
| E4 | Спорное поведение приёмки | Reject приёмки → REOPENED; повторное исполнение требует новый визит и новые фото | Зафиксировано как контракт в LifecycleE2eTest + допущение в ADR-8 (подтвердить у заказчика) |

---
Урок-итог: больше всего потерь — не в домене (агенты покрыли его отлично), а на **стыках**: общая БД, общие бины, платформенные отличия CI. Каталог — обязательное чтение перед следующей сессией с параллельными агентами.

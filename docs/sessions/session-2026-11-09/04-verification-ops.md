# 04. Верификация и эксплуатация пилота

## 1. Подъём с нуля (проверено: `down -v` → up → UP за ~12 с)

```bash
cd deploy
cp .env.example .env          # задать PG_PASSWORD и JWT_SECRET (обязателен, fail-fast)
# JWT_SECRET: node -e "console.log(require('crypto').randomBytes(48).toString('base64'))"
docker compose up -d --build  # первый запуск собирает образ (~276 МБ)
# http://localhost:8080/actuator/health  |  http://localhost:8080/swagger-ui.html
```

Flyway применяет V1→V110→V120→V130→V200 автоматически при старте core. Данные: том `pgdata`; фото — том `photos` (`/app/data/photos` в контейнере). Останов/сброс: `docker compose down` / `down -v`.

Локальная разработка без Docker: `cd core && ./mvnw spring-boot:run` (нужен PG на localhost:5432; dev-дефолт JWT-секрета вшит, для пилота переопределяется env).

## 2. Smoke-сценарий (`scripts/smoke.sh`)

20 шагов полного ЖЦ по HTTP: health → login dispatcher → инцидент (ALFA-001) → assign (СервисПро + tech-servis-1) → login техник → acknowledge → en-route → check-in (координаты магазина ±5 м, геозона 300 м) → чек-лист → 2 фото (PNG генерируются в tmp) → запчасть → submit → login директор → ACCEPTED → акт DRAFT в детальном виде наряда → confirm не требуется для close → close → контроль CLOSED → уведомления техника содержат `wo.assigned`.

- Флаги: `--quick` (health+login), `--verbose`; `BASE_URL` через env
- Повторяемость: идемпотентные операции получают `RUN_ID="$(date +%s)-$$"` — можно гонять многократно на живой БД
- JSON-движок: python3 → node fallback (на Windows python часто — битая заглушка MS Store)
- Кириллица в телах запросов идёт через `--data-binary @file` (Windows curl портит argv-UTF-8)

## 3. Демо-данные (V200__demo_seed.sql)

- **Пароль всех пользователей: `Demo1234!`** (один bcrypt-хеш)
- Роли/логины (полный список — в шапке V200): `dispatcher` (диспетчер), `ophead` (руководитель эксплуатации), `netmgr-alfa/beta/gamma` (менеджеры сетей), `director-alfa-001…004` и др. (директора магазинов), `mgr-servis/…` (менеджеры подрядчиков), `tech-servis-1` и др. (техники), `admin`
- Объекты: сети NET-ALPHA/BETA/GAMMA; магазины ALFA-001…004 и т.д.; подрядчики «СервисПро»/«ТеплоСервисПлюс»/«КлиматТехМонтаж» с ACTIVE-договорами на все сети/зоны; SLA: CRITICAL 15/60/240 мин, HIGH 30/120/480, MEDIUM 60/240/1440, LOW 240/480/4320
- Готовые наряды: WO в NEW / ASSIGNED (с 3 ACTIVE-таймерами) / SUBMITTED / ACCEPTED+акт DRAFT / CLOSED+акт CONFIRMED — для демонстрации любого экрана
- Фиксированные UUID (для скриптов): магазин ALFA-001 = `30000000-…-01`, оборудование `40000000-…-01`, подрядчик `60000000-…-01`, техник `80000000-…-15`

## 4. Тесты и CI

- Полный сюит: `cd core && ./mvnw test` — 466 тестов (~7–8 мин на машине, ~3 мин в CI); Testcontainers требует Docker
- Кросс-контекстный E2E: `LifecycleE2eTest` (happy-path, reject→reopen→assign, SLA L2-эскалация) — на реальных адаптерах всех контекстов
- Seed-тест — на изолированной БД `storeops_seed` того же контейнера (не зависит от чужих cleanup)
- **GitHub Actions** (`.github/workflows/ci.yml`): push/PR → JDK 21, кэш .m2, `mvnw test` (артефакт surefire, 7 дней) → job сборки образа (без публикации). Рабочий раннеры: ubuntu-latest
- **GitLab CI** (`.gitlab-ci.yml`): maven-образ + docker:dind — требует runner с docker-executor; активен, когда решится Q1
- Параллельная разработка агентами: `./mvnw -Dbuild.dir=target/<буква> test` — изолированный target (см. 02-agent-workflow)

## 5. Известные ограничения и допущения пилота (ADR-8 + отчёты агентов)

**Функциональные:**
- Токен stateless: деактивация пользователя не инвалидирует выпущенный JWT до конца TTL (12 ч) — ревокация в фазе 2
- После REOPENED работа выполняется заново: новый визит, новые фото (подтвердить флоу у заказчика)
- `accuracyM` чек-ина принимается, но не сохраняется (колонки нет)
- Авто-перевод договоров в EXPIRED не реализован — срок проверяется при activate/assign
- Чек-ин вне геозоны **не блокируется** (флаг `geofenceOk=false`, попадает в отчёты) — осознанно
- CONTRACTOR-пользователям инциденты не показываются (403) — скоуп «по зонам договоров» не реализован
- contractorName в списке нарядов = null (нет порта к подрядчику); N+1 по именам магазинов/техников в списках — ок для пилота
- PATCH пользователя: null = «не менять», сброс скоупа в null не поддержан
- Email/SMS пишутся в лог (`storeops.notifications.channels=IN_APP` по умолчанию)

**Технические:**
- RLS (ADR-5) отложена: изоляция — сервисный слой + тесты; policies не включены
- MapStruct не используется (ручные мапперы в entity) — отклонение от конвенции README, принято
- WebSocket нет: уведомления через polling `unread-count`
- PM-автогенератор: cron есть, выключен (`storeops.pm.enabled=false`), `generateDue()` реализован
- Локальное хранилище фото без репликации — бэкапить том `photos`
- Бэкапы PG в пилоте не настроены (WAL→S3 — при переходе на 2 ВМ)

## 6. Известные рабочие приёмы отладки

- «Падает контекст у всех» → искать чужой битый entity/repository (см. каталог дефектов B4/B5)
- Взаимодействие с живым стеком руками: пример curl с токеном — `curl -X POST http://127.0.0.1:8080/auth/login -H 'Content-Type: application/json' -d '{"username":"dispatcher","password":"Demo1234!"}'`
- Health-проба с группами liveness/readiness включена (compose healthcheck их использует)

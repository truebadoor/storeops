# Фикстуры problem+json (сняты с живого бэка)

Реальные тела ответов стека из `deploy/docker-compose.yml` (демо-сид V200):
`me-…`/`users-…` — 2026-11-10 (W1-2), `login-…` — 2026-11-11 (W1-3).
Используются юнит-тестами `../problem.test.ts` и `../../app/*.test.tsx` — поля тестов сверены с этими ответами.

| Файл | Сценарий | Как получен |
|---|---|---|
| `me-401-unauthorized.json` | `GET /api/me` без Authorization → 401 | `curl -i http://localhost:8080/api/me` |
| `users-400-validation.json` | `POST /api/users` с пустым телом (под админ-токеном) → 400 | `curl -i -X POST http://localhost:8080/api/users -H "Authorization: Bearer <token>" -H "Content-Type: application/json" -d '{"username":"","password":"short","roles":[]}'` |
| `login-401-invalid-credentials.json` | `POST /auth/login` с неверным паролем → 401 | `curl -i -X POST http://localhost:8080/auth/login -H "Content-Type: application/json" -d '{"username":"dispatcher","password":"wrong-pass"}'` |

Наблюдения по контракту (важно для парсера `../problem.ts`):

- Поля `type` и `instance` присутствуют не всегда (Spring опускает `type=about:blank`;
  `instance` есть у ошибок контроллеров, но нет у ответов security-фильтров).
- `errors` — **массив строк** `"поле: сообщение"` (см. `GlobalExceptionHandler`,
  `ProblemDetail.setProperty("errors", List<String>)`), соответствует
  `components.schemas.ProblemDetail` в `docs/api/openapi.yaml`.
- `Content-Type` варьируется: `application/problem+json;charset=UTF-8` (security-фильтры)
  и `application/problem+json` (контроллеры) — парсер проверяет подстрокой.
- `title` — английская reason phrase HTTP (Unauthorized, Bad Request), человекочитаемый
  текст — в `detail`; тост показывает `detail` телом, `title`/`status` заголовком.

// Хранилище access-токена — только память процесса (module-scope переменная).
// Решение пилота (ADR-8): stateless JWT до конца TTL, refresh-токенов нет —
// перезагрузка страницы = повторный вход; localStorage/sessionStorage/cookie
// не используются (проверка приёмки issue W1-3).
// Здесь же — подписка на принудительный logout: http.ts обнаруживает 401
// защищённого запроса и вызывает notifyUnauthorized; слушателя регистрирует
// AuthProvider (редирект на /login делает RouteGuard через свой статус anonymous).

type UnauthorizedHandler = () => void;

let token: string | null = null;
const unauthorizedHandlers = new Set<UnauthorizedHandler>();

export function getToken(): string | null {
  return token;
}

export function setToken(value: string): void {
  token = value;
}

export function clearToken(): void {
  token = null;
}

/** Подписка на принудительный logout по 401. Возвращает функцию отписки. */
export function subscribeUnauthorized(handler: UnauthorizedHandler): () => void {
  unauthorizedHandlers.add(handler);
  return () => {
    unauthorizedHandlers.delete(handler);
  };
}

/** Только для http.ts: 401 перехвачен, сессия больше не действительна. */
export function notifyUnauthorized(): void {
  for (const handler of unauthorizedHandlers) {
    handler();
  }
}

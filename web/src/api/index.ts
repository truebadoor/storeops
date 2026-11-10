// Публичный API-слой приложения: HTTP-клиент, ошибки RFC 7807, сессия, типы контракта.
// Весь HTTP-код приложения живёт только здесь — docs/plans/web-w1-plan.md §3.
export { http } from './http';
export { ApiError, isApiError, toApiError, type ApiErrorKind } from './problem';
export { clearToken, getToken, setToken, subscribeUnauthorized } from './token';
export { fetchMe, login, type LoginResponse } from './auth';
export type { RoleName, CurrentUserView } from './types';

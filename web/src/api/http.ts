// Единый HTTP-клиент приложения (docs/plans/web-w1-plan.md §3): весь HTTP — только в src/api.
import axios, { isAxiosError } from 'axios';
import { toApiError } from './problem';
import { clearToken, getToken, notifyUnauthorized } from './token';

export const http = axios.create({
  timeout: 30_000,
  headers: {
    Accept: 'application/json',
  },
});

// Bearer из памяти на каждый защищённый запрос; явно заданный вызывающим заголовок не перетираем.
http.interceptors.request.use((config) => {
  const token = getToken();
  if (token && !config.headers.Authorization) {
    config.headers.Authorization = `Bearer ${token}`;
  }
  return config;
});

// JSON Content-Type — только у методов с телом запроса; на GET/HEAD не попадает.
http.defaults.headers.post['Content-Type'] = 'application/json';
http.defaults.headers.put['Content-Type'] = 'application/json';
http.defaults.headers.patch['Content-Type'] = 'application/json';

// Любая ошибка ответа наружу отдаётся как ApiError (RFC 7807 / сеть / ответ не по контракту).
// 401 защищённого запроса — сессия истекла/отозвана (TTL, logout): токен сбрасывается,
// AuthProvider уходит в anonymous, редирект на /login делает RouteGuard. Сам /auth/login
// исключён: там 401 = «неверные данные», пользователь остаётся на форме (issue W1-3).
http.interceptors.response.use(
  (response) => response,
  (error: unknown) => {
    const apiError = toApiError(error);
    const url = isAxiosError(error) ? error.config?.url : undefined;
    if (apiError.status === 401 && !url?.startsWith('/auth/login')) {
      clearToken();
      notifyUnauthorized();
    }
    return Promise.reject(apiError);
  },
);

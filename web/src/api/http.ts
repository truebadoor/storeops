// Единый HTTP-клиент приложения (docs/plans/web-w1-plan.md §3): весь HTTP — только в src/api.
// Единая точка настройки: W1-3 добавит сюда Bearer-интерцептор (токен в памяти).
import axios from 'axios';
import { toApiError } from './problem';

export const http = axios.create({
  timeout: 30_000,
  headers: {
    Accept: 'application/json',
  },
});

// JSON Content-Type — только у методов с телом запроса; на GET/HEAD не попадает.
http.defaults.headers.post['Content-Type'] = 'application/json';
http.defaults.headers.put['Content-Type'] = 'application/json';
http.defaults.headers.patch['Content-Type'] = 'application/json';

// Любая ошибка ответа наружу отдаётся как ApiError (RFC 7807 / сеть / ответ не по контракту).
http.interceptors.response.use(
  (response) => response,
  (error: unknown) => Promise.reject(toApiError(error)),
);

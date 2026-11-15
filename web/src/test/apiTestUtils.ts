// Общие хелперы юнит-тестов API-слоя (review #131): подмена axios-адаптера с
// фиксацией запросов и имитацией статусов ошибок, разбор отклонений и тел запросов.
// Раньше эти ~40 строк были скопированы в каждый тест-файл модуля (workOrders,
// directories, contracting, pmPlans) — теперь один источник.
import type { AxiosResponse } from 'axios';
import { AxiosError } from 'axios';
import { http } from '../api/http';

/** Захваченный запрос: метод/URL/query/тело (тело — JSON-строка после transformRequest). */
export interface CapturedCall {
  method?: string;
  url?: string;
  params: unknown;
  data: unknown;
}

/** Подменяет адаптер axios: запоминает запросы и отвечает `response`; не-2xx → AxiosError,
 *  который интерцептор http.ts превращает в ApiError (problem+json). */
export function adapterCapturing(response: Partial<AxiosResponse>): CapturedCall[] {
  const seen: CapturedCall[] = [];
  http.defaults.adapter = (config) => {
    seen.push({ method: config.method, url: config.url, params: config.params, data: config.data });
    const res = { status: 200, statusText: '', headers: {}, ...response, config } as AxiosResponse;
    if (config.validateStatus && !config.validateStatus(res.status)) {
      return Promise.reject(
        new AxiosError(
          `Request failed with status code ${res.status}`,
          AxiosError.ERR_BAD_REQUEST,
          config,
          undefined,
          res,
        ),
      );
    }
    return Promise.resolve(res);
  };
  return seen;
}

/** Возвращает отклонение промиса; падает, если промис разрешился (ожидалась ошибка). */
export async function rejectionOf(promise: Promise<unknown>): Promise<unknown> {
  try {
    await promise;
  } catch (e) {
    return e;
  }
  throw new Error('ожидалось отклонение, а промис разрешился');
}

/** Тело запроса после transformRequest (JSON-строка) → объект. */
export function bodyOf(request: CapturedCall): unknown {
  return JSON.parse(request.data as string);
}

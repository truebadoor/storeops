// Мок axios-адаптера для юнит-тестов страниц (issue W3-3): ответ по паре
// «метод + URL» из очереди (последний ответ повторами), все запросы фиксируются
// для проверок. Отдельно от apiTestUtils.ts: там — тесты API-модулей, здесь —
// страницы с Table/Modal, где важен порядок вызовов (список → мутация → перезагрузка).
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { http } from '../api/http';

/** Захваченный запрос страницы: метод, URL без query, query-параметры, тело. */
export interface RecordedRequest {
  method?: string;
  url?: string;
  params: unknown;
  data: unknown;
}

/** Ответ-заглушка: успех с телом либо problem+json с заданным статусом. */
export type StubResponse =
  | { ok: true; data: unknown }
  | { ok: false; status: number; body: unknown };

export interface PageRoute {
  /** HTTP-метод в нижнем регистре: get/post/patch. */
  method: string;
  /** Точный URL без query либо префикс, оканчивающийся на `*`. */
  url: string;
  responses: StubResponse[];
}

function matches(pattern: string, url: string): boolean {
  return pattern.endsWith('*') ? url.startsWith(pattern.slice(0, -1)) : pattern === url;
}

/** Подменяет адаптер axios: ответы по маршрутам, запросы — в `seen`.
 *  Неизвестный запрос → ошибка (тест должен падать, а не молча получать пустоту). */
export function installPageAdapter(routes: PageRoute[], seen: RecordedRequest[]): void {
  const counters = new Map<PageRoute, number>();
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    const method = (config.method ?? 'get').toLowerCase();
    const url = config.url ?? '';
    seen.push({ method, url, params: config.params, data: config.data });

    const route = routes.find((r) => r.method === method && matches(r.url, url));
    if (!route) {
      return Promise.reject(new Error(`нет мока страницы: ${method.toUpperCase()} ${url}`));
    }
    const index = Math.min(counters.get(route) ?? 0, route.responses.length - 1);
    counters.set(route, index + 1);
    const response = route.responses[index];

    if (response.ok) {
      return Promise.resolve({
        status: 200,
        statusText: '',
        headers: {},
        data: response.data,
        config,
      } as AxiosResponse);
    }
    return Promise.reject(
      new AxiosError(
        `Request failed with status code ${response.status}`,
        AxiosError.ERR_BAD_RESPONSE,
        config,
        undefined,
        {
          status: response.status,
          statusText: '',
          headers: { 'content-type': 'application/problem+json' },
          data: response.body,
          config,
        } as AxiosResponse,
      ),
    );
  };
}

/** Запросы к эндпоинту (по префиксу URL, без query). */
export function callsTo(seen: RecordedRequest[], prefix: string): RecordedRequest[] {
  return seen.filter((request) => (request.url ?? '').startsWith(prefix));
}

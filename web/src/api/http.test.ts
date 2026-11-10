// Юнит-тесты интерцептора http-клиента: AxiosError → ApiError на пути наружу.
// Адаптер axios подменяется заглушкой — сеть не используется.
import { afterEach, describe, expect, it } from 'vitest';
import { http } from './http';
import { ApiError } from './problem';
import me401 from './fixtures/me-401-unauthorized.json';
import users400 from './fixtures/users-400-validation.json';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';

type AdapterBehavior = AxiosResponse | { networkCode: string };

// Подмена адаптера: резолв готовым ответом или реджект сетевой ошибкой.
// Как реальный адаптер (xhr/http), сам проверяет validateStatus: не-2xx —
// реджект AxiosError с response (ядро axios повторно статус не проверяет).
function mockAdapter(behavior: AdapterBehavior): void {
  http.defaults.adapter = (config) => {
    if ('networkCode' in behavior) {
      return Promise.reject(
        new AxiosError('failure', behavior.networkCode, config as InternalAxiosRequestConfig),
      );
    }
    const response = { ...behavior, config } as AxiosResponse;
    if (config.validateStatus && !config.validateStatus(response.status)) {
      return Promise.reject(
        new AxiosError(
          `Request failed with status code ${response.status}`,
          response.status >= 500 ? AxiosError.ERR_BAD_RESPONSE : AxiosError.ERR_BAD_REQUEST,
          config as InternalAxiosRequestConfig,
          undefined,
          response,
        ),
      );
    }
    return Promise.resolve(response);
  };
}

async function rejectionOf(promise: Promise<unknown>): Promise<unknown> {
  try {
    await promise;
  } catch (e) {
    return e;
  }
  throw new Error('ожидалось отклонение, а промис разрешился');
}

afterEach(() => {
  // http — singleton: снимаем подмену, чтобы тесты не влияли друг на друга
  http.defaults.adapter = undefined;
});

describe('response-interceptor http-клиента', () => {
  it('2xx проходит без изменений (не ApiError)', async () => {
    mockAdapter({
      data: { ok: true },
      status: 200,
      statusText: '',
      headers: {},
      config: {} as InternalAxiosRequestConfig,
    });
    const res = await http.get('/api/anything');
    expect(res.data).toEqual({ ok: true });
  });

  it('401 problem+json с живой фикстурой превращается в ApiError с полями бэка', async () => {
    mockAdapter({
      data: me401,
      status: 401,
      statusText: '',
      headers: { 'content-type': 'application/problem+json;charset=UTF-8' },
      config: {} as InternalAxiosRequestConfig,
    });
    const err = (await rejectionOf(http.get('/api/me'))) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(401);
    expect(err.detail).toBe('Требуется аутентификация');
    expect(err.title).toBe('Unauthorized');
    expect(err.message).toBe('Требуется аутентификация');
  });

  it('400 с ошибками валидации — ApiError.errors заполнен из problem+json', async () => {
    mockAdapter({
      data: users400,
      status: 400,
      statusText: '',
      headers: { 'content-type': 'application/problem+json' },
      config: {} as InternalAxiosRequestConfig,
    });
    const err = (await rejectionOf(http.post('/api/users', {}))) as ApiError;

    expect(err.kind).toBe('problem');
    expect(err.errors).toEqual(users400.errors);
  });

  it('сетевой сбой (адаптер отклонился) — ApiError ветки network', async () => {
    mockAdapter({ networkCode: AxiosError.ERR_NETWORK });
    const err = (await rejectionOf(http.get('/api/me'))) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('network');
    expect(err.status).toBe(0);
    expect(err.message).toContain('Не удалось связаться с сервером');
  });

  it('timeout (ECONNABORTED) — network-формулировка про таймаут', async () => {
    mockAdapter({ networkCode: 'ECONNABORTED' });
    const err = (await rejectionOf(http.get('/api/me'))) as ApiError;

    expect(err.kind).toBe('network');
    expect(err.message).toContain('Истекло время ожидания');
  });

  it('настройки клиента: timeout 30 с и Accept: application/json', () => {
    expect(http.defaults.timeout).toBe(30_000);
    expect(http.defaults.headers.Accept).toBe('application/json');
  });
});

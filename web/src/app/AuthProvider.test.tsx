// Юнит-тесты AuthProvider (issue W1-3): login-flow с мок-адаптером axios —
// статусы anonymous → authenticating → authenticated, токен только в памяти,
// ошибка входа и 401 защищённого запроса возвращают в anonymous.
import { act, renderHook, waitFor } from '@testing-library/react';
import { AxiosError } from 'axios';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { afterEach, describe, expect, it } from 'vitest';
import { fetchMe } from '../api/auth';
import { http } from '../api/http';
import { clearToken, getToken } from '../api/token';
import { AuthProvider } from './AuthProvider';
import { useAuth } from './authContext';
import login401 from '../api/fixtures/login-401-invalid-credentials.json';
import type { ReactNode } from 'react';

type AdapterBehavior = AxiosResponse | { networkCode: string };

// Подмена адаптера — как в ../api/http.test.ts: сеть не используется.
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
          AxiosError.ERR_BAD_REQUEST,
          config as InternalAxiosRequestConfig,
          undefined,
          response,
        ),
      );
    }
    return Promise.resolve(response);
  };
}

const dispatcherProfile = {
  id: '80000000-0000-0000-0000-000000000002',
  username: 'dispatcher',
  fullName: 'Ирина Смирнова',
  roles: ['DISPATCHER'],
};

const wrapper = ({ children }: { children: ReactNode }) => <AuthProvider>{children}</AuthProvider>;

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('AuthProvider', () => {
  it('старт: anonymous, пользователь null, токена нет', () => {
    const { result } = renderHook(() => useAuth(), { wrapper });

    expect(result.current.status).toBe('anonymous');
    expect(result.current.user).toBeNull();
    expect(getToken()).toBeNull();
  });

  it('login: успех — authenticating на время запроса, затем authenticated, токен в памяти', async () => {
    mockAdapter({
      data: { token: 'jwt-1', user: dispatcherProfile },
      status: 200,
      statusText: '',
      headers: {},
      config: {} as InternalAxiosRequestConfig,
    });
    const { result } = renderHook(useAuth, { wrapper });

    let promise: Promise<void> | undefined;
    act(() => {
      promise = result.current.login('dispatcher', 'Demo1234!');
    });
    expect(result.current.status).toBe('authenticating');

    await waitFor(() => expect(result.current.status).toBe('authenticated'));
    await act(() => promise);

    expect(result.current.user).toEqual(dispatcherProfile);
    expect(getToken()).toBe('jwt-1');
  });

  it('login: 401 problem+json — ApiError пробрасывается, статус возвращается в anonymous', async () => {
    mockAdapter({
      data: login401,
      status: 401,
      statusText: '',
      headers: { 'content-type': 'application/problem+json' },
      config: {} as InternalAxiosRequestConfig,
    });
    const { result } = renderHook(useAuth, { wrapper });

    await expect(result.current.login('dispatcher', 'wrong')).rejects.toMatchObject({
      status: 401,
      detail: 'Неверное имя пользователя или пароль',
    });
    expect(result.current.status).toBe('anonymous');
    expect(result.current.user).toBeNull();
    expect(getToken()).toBeNull();
  });

  it('logout: сбрасывает пользователя и токен, статус anonymous', async () => {
    mockAdapter({
      data: { token: 'jwt-1', user: dispatcherProfile },
      status: 200,
      statusText: '',
      headers: {},
      config: {} as InternalAxiosRequestConfig,
    });
    const { result } = renderHook(useAuth, { wrapper });
    await act(async () => {
      await result.current.login('dispatcher', 'Demo1234!');
    });
    expect(getToken()).toBe('jwt-1');

    act(() => result.current.logout());

    expect(result.current.status).toBe('anonymous');
    expect(result.current.user).toBeNull();
    expect(getToken()).toBeNull();
  });

  it('401 защищённого запроса после входа — принудительный logout (интерцептор)', async () => {
    mockAdapter({
      data: login401,
      status: 200,
      statusText: '',
      headers: {},
      config: {} as InternalAxiosRequestConfig,
    });
    const { result } = renderHook(useAuth, { wrapper });
    await act(async () => {
      await result.current.login('dispatcher', 'Demo1234!');
    });
    expect(result.current.status).toBe('authenticated');

    // Тот же адаптер теперь отвечает 401 на GET /api/me (токен истёк/отозван).
    mockAdapter({
      data: { detail: 'Требуется аутентификация', status: 401, title: 'Unauthorized' },
      status: 401,
      statusText: '',
      headers: { 'content-type': 'application/problem+json' },
      config: {} as InternalAxiosRequestConfig,
    });
    await expect(fetchMe()).rejects.toMatchObject({ status: 401 });

    await waitFor(() => expect(result.current.status).toBe('anonymous'));
    expect(result.current.user).toBeNull();
    expect(getToken()).toBeNull();
  });
});

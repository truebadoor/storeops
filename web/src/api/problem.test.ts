// Юнит-тесты парсера RFC 7807 (toApiError). Фикстуры сняты с живого бэка —
// provenance и сверка полей: ./fixtures/README.md.
import { describe, expect, it } from 'vitest';
import me401 from './fixtures/me-401-unauthorized.json';
import users400 from './fixtures/users-400-validation.json';
import { ApiError, isApiError, toApiError } from './problem';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';

// Заготовленный axios-ответ ошибки (как это делает ядро axios при validateStatus=fail).
function axiosErrorWith(status: number, data: unknown, contentType: string): AxiosError {
  const config: InternalAxiosRequestConfig = { headers: {} } as InternalAxiosRequestConfig;
  const response: AxiosResponse = {
    data,
    status,
    statusText: '',
    headers: { 'content-type': contentType },
    config,
  };
  return new AxiosError('Request failed', AxiosError.ERR_BAD_RESPONSE, config, undefined, response);
}

function networkError(code: string): AxiosError {
  const config: InternalAxiosRequestConfig = { headers: {} } as InternalAxiosRequestConfig;
  return new AxiosError(
    code === 'ECONNABORTED' ? 'timeout exceeded' : 'Network Error',
    code,
    config,
  );
}

describe('toApiError — problem+json (контрактная ветка)', () => {
  it('парсит живую фикстуру 401 GET /api/me без токена (поля сверены с curl)', () => {
    const e = toApiError(axiosErrorWith(401, me401, 'application/problem+json;charset=UTF-8'));

    expect(e).toBeInstanceOf(ApiError);
    expect(e.kind).toBe('problem');
    // Поля из тела ответа бэка (fixture == реальный curl-ответ, см. fixtures/README.md)
    expect(e.status).toBe(me401.status);
    expect(e.title).toBe(me401.title);
    expect(e.detail).toBe(me401.detail);
    // type/instance у security-фильтров отсутствуют
    expect(e.type).toBeUndefined();
    expect(e.instance).toBeUndefined();
    expect(e.errors).toEqual([]);
    // message — готовый текст для пользователя
    expect(e.message).toBe('Требуется аутентификация');
  });

  it('парсит живую фикстуру 400 POST /api/users с невалидным телом (ошибки валидации)', () => {
    const e = toApiError(axiosErrorWith(400, users400, 'application/problem+json'));

    expect(e.kind).toBe('problem');
    expect(e.status).toBe(users400.status);
    expect(e.instance).toBe(users400.instance);
    expect(e.errors).toEqual(users400.errors);
    expect(e.message).toBe('Некорректное тело запроса');
  });

  it('без detail берёт title в качестве сообщения', () => {
    const e = toApiError(
      axiosErrorWith(
        500,
        { status: 500, title: 'Internal Server Error' },
        'application/problem+json',
      ),
    );
    expect(e.message).toBe('Internal Server Error');
  });

  it('без detail и title — статусный fallback', () => {
    const e = toApiError(axiosErrorWith(503, { status: 503 }, 'application/problem+json'));
    expect(e.message).toBe('Ошибка запроса (HTTP 503)');
  });

  it('content-type с problem+json, но тело не problem — ответ не по контракту', () => {
    const e = toApiError(axiosErrorWith(500, '<html>boom</html>', 'application/problem+json'));
    expect(e.kind).toBe('bad-response');
  });
});

describe('toApiError — ответы не по контракту', () => {
  it('иной JSON (не problem) — статусное сообщение', () => {
    const e = toApiError(axiosErrorWith(502, { message: 'Bad gateway' }, 'application/json'));
    expect(e.kind).toBe('bad-response');
    expect(e.status).toBe(502);
    expect(e.message).toBe('Неожиданный формат ответа сервера (HTTP 502)');
  });

  it('HTML-страница (прокси/шлюз) — отдельная формулировка', () => {
    const e = toApiError(
      axiosErrorWith(502, '<html><body>502 Bad Gateway</body></html>', 'text/html'),
    );
    expect(e.kind).toBe('bad-response');
    expect(e.message).toBe('Сервер вернул HTML-страницу вместо JSON (HTTP 502)');
  });
});

describe('toApiError — network (ответа нет)', () => {
  it('сервер недоступен', () => {
    const e = toApiError(networkError(AxiosError.ERR_NETWORK));
    expect(e.kind).toBe('network');
    expect(e.status).toBe(0);
    expect(e.message).toBe(
      'Не удалось связаться с сервером. Проверьте подключение и попробуйте ещё раз',
    );
  });

  it('истёк timeout 30 с', () => {
    const e = toApiError(networkError('ECONNABORTED'));
    expect(e.kind).toBe('network');
    expect(e.message).toBe('Истекло время ожидания ответа сервера. Повторите попытку позже');
  });
});

describe('toApiError — прочие ветки', () => {
  it('ApiError проходит насквозь без пересоздания', () => {
    const original = new ApiError('уже готовая ошибка', { kind: 'problem', status: 409 });
    expect(toApiError(original)).toBe(original);
  });

  it('не-axios значение из catch обёртывается нейтральным текстом', () => {
    const e = toApiError(new Error('баг в коде'));
    expect(e.kind).toBe('bad-response');
    expect(e.status).toBe(0);
    expect(e.message).toBe('Неизвестная ошибка приложения');
    expect(e.cause).toEqual(new Error('баг в коде'));
  });

  it('isApiError различает ApiError и прочие ошибки', () => {
    expect(isApiError(new ApiError('x', { kind: 'problem', status: 400 }))).toBe(true);
    expect(isApiError(new Error('x'))).toBe(false);
    expect(isApiError('строка')).toBe(false);
  });
});

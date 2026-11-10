// Юнит-тесты showProblem: раскладка тоста (заголовок/тело) по видам ApiError.
// antd notification подменяется spy — DOM-рендер статических методов не проверяется.
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { notification } from 'antd';
import { showProblem } from './notifications';
import { ApiError } from '../api/problem';

const errorSpy = vi.spyOn(notification, 'error');

beforeEach(() => {
  errorSpy.mockClear();
});

describe('showProblem', () => {
  it('problem: заголовок = status · title, тело = detail', () => {
    showProblem(
      new ApiError('Требуется аутентификация', {
        kind: 'problem',
        status: 401,
        title: 'Unauthorized',
        detail: 'Требуется аутентификация',
      }),
    );

    expect(errorSpy).toHaveBeenCalledOnce();
    const config = errorSpy.mock.calls[0][0];
    expect(config?.message).toBe('401 · Unauthorized');
    expect(config?.description).toBe('Требуется аутентификация');
  });

  it('ошибки валидации попадают в тело тоста списком', () => {
    showProblem(
      new ApiError('Некорректное тело запроса', {
        kind: 'problem',
        status: 400,
        title: 'Bad Request',
        detail: 'Некорректное тело запроса',
        errors: ['username: Логин обязателен', 'roles: Нужна минимум одна роль'],
      }),
    );

    const description = String(errorSpy.mock.calls[0][0]?.description);
    expect(description).toContain('Некорректное тело запроса');
    expect(description).toContain('• username: Логин обязателен');
    expect(description).toContain('• roles: Нужна минимум одна роль');
  });

  it('network: отдельная формулировка без status/title', () => {
    showProblem(
      new ApiError('Не удалось связаться с сервером. Проверьте подключение и попробуйте ещё раз', {
        kind: 'network',
        status: 0,
      }),
    );

    const config = errorSpy.mock.calls[0][0];
    expect(config?.message).toBe('Сервер недоступен');
    expect(config?.description).toContain('Не удалось связаться с сервером');
  });

  it('ответ не по контракту (HTML): статусный заголовок', () => {
    showProblem(
      new ApiError('Сервер вернул HTML-страницу вместо JSON (HTTP 502)', {
        kind: 'bad-response',
        status: 502,
      }),
    );

    const config = errorSpy.mock.calls[0][0];
    expect(config?.message).toBe('Ошибка HTTP 502');
    expect(config?.description).toContain('HTML-страницу');
  });

  it('произвольное значение из catch проходит через toApiError (нейтральный тост)', () => {
    showProblem(new Error('что-то упало'));

    const config = errorSpy.mock.calls[0][0];
    expect(config?.message).toBe('Ошибка приложения');
    expect(config?.description).toBe('Неизвестная ошибка приложения');
  });
});

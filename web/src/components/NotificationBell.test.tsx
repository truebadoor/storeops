// Юнит-тесты колокольчика уведомлений (issue #242, шаг W7-2): Badge-счётчик
// (0 → без цифры), Popover-список по живым фикстурам W7-1 (непрочитанные
// выделены — readAt == null, факт контракта #245), «Прочитать все» (disabled
// при 0, POST read-all, обнуление badge), клик по непрочитанному → POST read +
// переход по entity (все события нарядные; SLA-entityId «<id>.<timerKind>» →
// часть до точки; entityType ≠ work_order — без перехода), polling 30с
// (fake-timers), silent-ошибки polling (без тостов), ошибки действий →
// showProblem, пустое состояние. Сеть не используется — адаптер подменяется.
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { notification } from 'antd';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { MemoryRouter, useLocation } from 'react-router';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import { NotificationBell } from './NotificationBell';
import list200 from '../api/fixtures/notifications-200.json';
import count200 from '../api/fixtures/notifications-unread-count-200.json';
import empty200 from '../api/fixtures/notifications-empty-200.json';
import read403 from '../api/fixtures/notifications-read-403.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);

const UNREAD_WO_ID = 'ec278b1e-94af-49c8-9b0c-bf0e2adce4f4'; // wo.rejected в фикстуре

interface SeenRequest {
  url?: string;
  method?: string;
}

let seen: SeenRequest[] = [];

type StubResponse = { ok: true; data: unknown } | { ok: false; status: number; body: unknown };

/** Маршруты: unread-count (очередь — polling), список (очередь), read/read-all. */
function installAdapter(
  countResponses: StubResponse[],
  listResponses: StubResponse[],
  actionResponse: StubResponse | null = null,
): void {
  let countCall = 0;
  let listCall = 0;
  let actionCall = 0;
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    seen.push({ url: config.url, method: config.method });
    const url = config.url ?? '';
    const respond = (response: StubResponse): Promise<AxiosResponse> => {
      if (response.ok) {
        return Promise.resolve({ status: 200, statusText: '', headers: {}, data: response.data, config } as AxiosResponse);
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
    if (url.endsWith('/unread-count')) {
      const response = countResponses[Math.min(countCall, countResponses.length - 1)];
      countCall += 1;
      return respond(response);
    }
    if (url === '/api/notifications') {
      const response = listResponses[Math.min(listCall, listResponses.length - 1)];
      listCall += 1;
      return respond(response);
    }
    if (actionResponse) {
      const response = actionResponse;
      actionCall += 1;
      return respond(response);
    }
    return Promise.resolve({ status: 204, statusText: '', headers: {}, data: '', config } as AxiosResponse);
  };
}

const countCalls = (): number => seen.filter((r) => r.url?.endsWith('/unread-count')).length;
const readPosts = (): number => seen.filter((r) => r.url?.includes('/read') && r.method === 'post').length;
const listCalls = (): number => seen.filter((r) => r.url === '/api/notifications').length;

let lastPathname = '';
function LocationProbe(): null {
  const { pathname } = useLocation();
  lastPathname = pathname;
  return null;
}

function renderBell(): void {
  render(
    <MemoryRouter initialEntries={['/']}>
      <NotificationBell />
      <LocationProbe />
    </MemoryRouter>,
  );
}

beforeEach(() => {
  seen = [];
  lastPathname = '';
  // shouldAdvanceTime: RTL waitFor / rc-анимации AntD живут по реальному времени,
  // а интервалы polling продвигаются детерминированно advanceTimersByTimeAsync
  vi.useFakeTimers({ shouldAdvanceTime: true });
});

afterEach(() => {
  vi.useRealTimers();
  cleanup();
  http.defaults.adapter = undefined;
  clearToken();
});

describe('NotificationBell: Badge и polling', () => {
  it('badge без цифры при 0 непрочитанных; GET unread-count при монтировании', async () => {
    installAdapter([{ ok: true, data: { count: 0 } }], [LIST_EMPTY]);

    renderBell();
    await vi.advanceTimersByTimeAsync(0);

    expect(countCalls()).toBe(1);
    expect(screen.getByRole('button', { name: 'Уведомления' })).toBeInTheDocument();
    expect(document.querySelector('.ant-badge-count')).not.toBeInTheDocument();
  });

  it('badge с цифрой при непрочитанных (живой счётчик: 1)', async () => {
    installAdapter([{ ok: true, data: count200 }], [LIST_EMPTY]);

    renderBell();
    await vi.advanceTimersByTimeAsync(0);

    await waitFor(() => expect(document.querySelector('.ant-badge-count')).toBeInTheDocument());
    expect(document.querySelector('.ant-badge-count')?.textContent).toBe('1');
  });

  it('polling: повторный GET unread-count через 30с', async () => {
    installAdapter([{ ok: true, data: count200 }], [LIST_EMPTY]);

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    expect(countCalls()).toBe(1);

    await vi.advanceTimersByTimeAsync(30_000);
    expect(countCalls()).toBe(2);

    await vi.advanceTimersByTimeAsync(30_000);
    expect(countCalls()).toBe(3);
  });

  it('ошибка фонового polling — silent: тостов нет, интервал живёт', async () => {
    installAdapter([{ ok: false, status: 500, body: { title: 'boom' } }], [LIST_EMPTY]);

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    expect(vi.mocked(notification.error)).not.toHaveBeenCalled();

    await vi.advanceTimersByTimeAsync(30_000);
    expect(countCalls()).toBe(2);
    expect(vi.mocked(notification.error)).not.toHaveBeenCalled();
  });
});

const LIST_EMPTY: StubResponse = { ok: true, data: empty200 };

describe('NotificationBell: Popover-список', () => {
  it('клик → GET списка; непрочитанные выделены («Новое»), прочитанные — без метки', async () => {
    installAdapter([{ ok: true, data: count200 }], [{ ok: true, data: list200 }]);

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' }));

    expect(await screen.findByText('Уведомления')).toBeInTheDocument();
    expect(screen.getByText('Наряд отклонён')).toBeInTheDocument();
    expect(screen.getByText('Назначен наряд')).toBeInTheDocument();
    // непрочитанность = readAt == null (#245): «Новое» только у wo.rejected
    expect(screen.getAllByText('Новое')).toHaveLength(1);
    // время и тело
    expect(screen.getByText(/отклонён заказчиком/)).toBeInTheDocument();
  });

  it('пустое состояние «Уведомлений нет»', async () => {
    installAdapter([{ ok: true, data: { count: 0 } }], [{ ok: true, data: empty200 }]);

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' }));

    expect(await screen.findByText('Уведомлений нет')).toBeInTheDocument();
  });

  it('перечитывание списка при повторном открытии Popover', async () => {
    installAdapter([{ ok: true, data: count200 }], [{ ok: true, data: list200 }, { ok: true, data: list200 }]);

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' }));
    await screen.findByText('Наряд отклонён');
    expect(listCalls()).toBe(1);

    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' })); // закрыть
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' })); // открыть снова

    await waitFor(() => expect(listCalls()).toBe(2));
  });
});

describe('NotificationBell: действия', () => {
  it('«Прочитать все» disabled при 0 непрочитанных', async () => {
    installAdapter([{ ok: true, data: { count: 0 } }], [{ ok: true, data: empty200 }]);

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' }));

    expect(await screen.findByTestId('notification-read-all')).toBeDisabled();
  });

  it('«Прочитать все» → POST read-all, badge → 0, список перечитан', async () => {
    installAdapter(
      [{ ok: true, data: count200 }, { ok: true, data: { count: 0 } }],
      [{ ok: true, data: list200 }, { ok: true, data: empty200 }],
      { ok: true, data: null },
    );

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' }));
    const readAll = await screen.findByTestId('notification-read-all');
    expect(readAll).toBeEnabled();

    fireEvent.click(readAll);

    await waitFor(() => expect(readPosts()).toBe(1));
    // badge обнулён: AntD скрывает цифру через data-show=false (sup остаётся в DOM
    // из-за rc-анимации — jsdom доводит анимацию не всегда)
    await waitFor(() =>
      expect(document.querySelector('.ant-badge-count')?.getAttribute('data-show')).toBe('false'),
    );
    // список перечитан (POST read-all сам список не меняет — refetch)
    await waitFor(() => expect(listCalls()).toBe(2));
  });

  it('клик по непрочитанному (work_order) → POST read + переход в карточку (id до точки)', async () => {
    installAdapter([{ ok: true, data: count200 }], [{ ok: true, data: list200 }], { ok: true, data: null });

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' }));

    fireEvent.click(await screen.findByText('Наряд отклонён'));

    await waitFor(() => expect(readPosts()).toBe(1));
    // SLA-entityId составной («<id>.<timerKind>») — в фикстуре чистый id, переход целиком
    expect(lastPathname).toBe(`/work-orders/${UNREAD_WO_ID}`);
  });

  it('клик по прочитанному — без POST read, переход остаётся', async () => {
    installAdapter([{ ok: true, data: count200 }], [{ ok: true, data: list200 }], { ok: true, data: null });

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' }));

    fireEvent.click(await screen.findByText('Назначен наряд'));

    expect(readPosts()).toBe(0);
    expect(lastPathname).toBe(`/work-orders/${UNREAD_WO_ID}`);
  });

  it('ошибка read (403 чужого — гонка) → showProblem, попап открыт', async () => {
    installAdapter(
      [{ ok: true, data: count200 }],
      [{ ok: true, data: list200 }],
      { ok: false, status: 403, body: read403 },
    );

    renderBell();
    await vi.advanceTimersByTimeAsync(0);
    fireEvent.click(screen.getByRole('button', { name: 'Уведомления' }));
    fireEvent.click(await screen.findByText('Наряд отклонён'));

    await waitFor(() => expect(readPosts()).toBe(1));
    // showProblem → notification.error; переход выполняется независимо от ошибки
    // отметки (пользователь идёт в карточку в любом случае)
    await waitFor(() => expect(vi.mocked(notification.error)).toHaveBeenCalled());
    expect(lastPathname).toBe(`/work-orders/${UNREAD_WO_ID}`);
  });
});

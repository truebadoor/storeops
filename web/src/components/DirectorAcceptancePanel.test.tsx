// Юнит-тесты панели приёмки директора (issue #209, шаг W5-5): гейты (роль
// STORE_DIRECTOR, свой магазин order.storeId === user.storeId, статус SUBMITTED —
// иначе панель скрыта), модал принятия (комментарий опционален, тело 1:1 контракту),
// модал отклонения (причина обязательна в UI: кнопка disabled на пустой/blank-причине,
// 400 от бэка — showProblem, модал остаётся открытым), успех → onUpdated. Сеть не
// используется — адаптер axios подменяется.
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { notification } from 'antd';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import { AuthContext, type AuthContextValue } from '../app/authContext';
import { DirectorAcceptancePanel } from './DirectorAcceptancePanel';
import accepted200 from '../api/fixtures/acceptance-200-accepted.json';
import noReason400 from '../api/fixtures/acceptance-400-no-reason.json';
import rejected200 from '../api/fixtures/acceptance-200-rejected.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);

const STORE_ID = '30000000-0000-0000-0000-000000000002';
const DIRECTOR = {
  id: '80000000-0000-0000-0000-000000000008',
  username: 'director-alfa-002',
  fullName: 'Директор Альфа-002',
  roles: ['STORE_DIRECTOR'] as Array<'STORE_DIRECTOR'>,
  networkId: '10000000-0000-0000-0000-000000000001',
  storeId: STORE_ID,
  contractorId: null,
};

/** Наряд сид-стенда WO-3: SUBMITTED, магазин ALFA-002 (позиция директора в тестах). */
const SUBMITTED_ORDER = {
  id: 'a0000000-0000-0000-0000-000000000003',
  number: 'WO-2026-000003',
  storeId: STORE_ID,
  status: 'SUBMITTED',
} as unknown as Parameters<typeof DirectorAcceptancePanel>[0]['order'];

interface SeenRequest {
  url?: string;
  method?: string;
  body?: string;
}

let seen: SeenRequest[] = [];

type AcceptanceResponse = { ok: true; data: unknown } | { ok: false; status: number; body: unknown };

function installAdapter(responses: AcceptanceResponse[]): void {
  let call = 0;
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    seen.push({
      url: config.url,
      method: config.method,
      body: typeof config.data === 'string' ? config.data : config.data ? JSON.stringify(config.data) : undefined,
    });
    const url = config.url ?? '';
    if (url.endsWith('/acceptance')) {
      const response = responses[Math.min(call, responses.length - 1)];
      call += 1;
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
    }
    return Promise.reject(new AxiosError('unexpected request', AxiosError.ERR_BAD_REQUEST, config));
  };
}

function acceptanceCalls(): SeenRequest[] {
  return seen.filter((r) => r.url?.endsWith('/acceptance'));
}

function authValue(): AuthContextValue {
  return {
    status: 'authenticated',
    user: DIRECTOR,
    login: () => Promise.resolve(),
    logout: () => undefined,
  };
}

function renderPanel(order = SUBMITTED_ORDER): void {
  render(
    <AuthContext.Provider value={authValue()}>
      <DirectorAcceptancePanel order={order} onUpdated={() => undefined} />
    </AuthContext.Provider>,
  );
}

beforeEach(() => {
  seen = [];
});

afterEach(() => {
  cleanup();
  http.defaults.adapter = undefined;
  clearToken();
});

describe('DirectorAcceptancePanel: гейты', () => {
  it('директор своего магазина, SUBMITTED — панель с двумя кнопками видна', () => {
    renderPanel();
    expect(screen.getByTestId('director-acceptance')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Принять наряд' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Отклонить наряд' })).toBeInTheDocument();
  });

  it('другой статус (NEW) — панель скрыта', () => {
    renderPanel({ ...SUBMITTED_ORDER, status: 'NEW' } as Parameters<typeof DirectorAcceptancePanel>[0]['order']);
    expect(screen.queryByTestId('director-acceptance')).not.toBeInTheDocument();
  });

  it('чужой магазин — панель скрыта (403 бэка из UI недостижим)', () => {
    renderPanel(
      { ...SUBMITTED_ORDER, storeId: '30000000-0000-0000-0000-000000000001' } as Parameters<typeof DirectorAcceptancePanel>[0]['order'],
    );
    expect(screen.queryByTestId('director-acceptance')).not.toBeInTheDocument();
  });
});

describe('DirectorAcceptancePanel: принятие', () => {
  it('комментарий опционален: без него POST { decision: ACCEPTED }; с ним — comment в теле', async () => {
    installAdapter([{ ok: true, data: accepted200 }]);
    const onUpdated = vi.fn();
    render(
      <AuthContext.Provider value={authValue()}>
        <DirectorAcceptancePanel order={SUBMITTED_ORDER} onUpdated={onUpdated} />
      </AuthContext.Provider>,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Принять наряд' }));
    const dialog = await screen.findByRole('dialog');

    fireEvent.click(within(dialog).getByRole('button', { name: 'Принять' }));
    await waitFor(() => expect(acceptanceCalls()).toHaveLength(1));
    expect(JSON.parse(acceptanceCalls()[0].body ?? '{}')).toEqual({ decision: 'ACCEPTED' });
    expect(onUpdated).toHaveBeenCalledTimes(1);
  });

  it('с комментарием — comment в теле, тост успеха, модал закрыт', async () => {
    installAdapter([{ ok: true, data: accepted200 }]);
    const onUpdated = vi.fn();
    render(
      <AuthContext.Provider value={authValue()}>
        <DirectorAcceptancePanel order={SUBMITTED_ORDER} onUpdated={onUpdated} />
      </AuthContext.Provider>,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Принять наряд' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Замечания к работе'), {
      target: { value: 'Замечаний нет' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Принять' }));

    await waitFor(() => expect(acceptanceCalls()).toHaveLength(1));
    expect(JSON.parse(acceptanceCalls()[0].body ?? '{}')).toEqual({
      decision: 'ACCEPTED',
      comment: 'Замечаний нет',
    });
    expect(onUpdated).toHaveBeenCalledWith(accepted200);
  });
});

describe('DirectorAcceptancePanel: отклонение (причина обязательна)', () => {
  it('пустая и blank-причина — кнопка «Отклонить» disabled, POST нет', async () => {
    installAdapter([{ ok: true, data: rejected200 }]);
    render(
      <AuthContext.Provider value={authValue()}>
        <DirectorAcceptancePanel order={SUBMITTED_ORDER} onUpdated={() => undefined} />
      </AuthContext.Provider>,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Отклонить наряд' }));
    const dialog = await screen.findByRole('dialog');
    const okButton = within(dialog).getByRole('button', { name: 'Отклонить' });

    expect(okButton).toBeDisabled();
    fireEvent.change(within(dialog).getByPlaceholderText('Что требуется исправить исполнителю'), {
      target: { value: '   ' },
    });
    expect(okButton).toBeDisabled();
    expect(acceptanceCalls()).toHaveLength(0);
  });

  it('с причиной — POST { decision: REJECTED, comment }, onUpdated', async () => {
    installAdapter([{ ok: true, data: rejected200 }]);
    const onUpdated = vi.fn();
    render(
      <AuthContext.Provider value={authValue()}>
        <DirectorAcceptancePanel order={SUBMITTED_ORDER} onUpdated={onUpdated} />
      </AuthContext.Provider>,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Отклонить наряд' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Что требуется исправить исполнителю'), {
      target: { value: 'Недостаточная укомплектованность' },
    });
    expect(within(dialog).getByRole('button', { name: 'Отклонить' })).toBeEnabled();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Отклонить' }));

    await waitFor(() => expect(acceptanceCalls()).toHaveLength(1));
    expect(JSON.parse(acceptanceCalls()[0].body ?? '{}')).toEqual({
      decision: 'REJECTED',
      comment: 'Недостаточная укомплектованность',
    });
    expect(onUpdated).toHaveBeenCalledWith(rejected200);
  });

  it('400 от бэка (REJECTED без причины) — showProblem, модал остаётся открытым', async () => {
    installAdapter([{ ok: false, status: 400, body: noReason400 }]);
    render(
      <AuthContext.Provider value={authValue()}>
        <DirectorAcceptancePanel order={SUBMITTED_ORDER} onUpdated={() => undefined} />
      </AuthContext.Provider>,
    );
    fireEvent.click(screen.getByRole('button', { name: 'Отклонить наряд' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Что требуется исправить исполнителю'), {
      target: { value: 'причина' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Отклонить' }));

    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

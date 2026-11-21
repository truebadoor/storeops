// Юнит-тесты панели назначения подрядчика (issue #224, шаг W6-4): гейты (роль
// CONTRACTOR_MANAGER, свой подрядчик order.contractorId === user.contractorId, статус
// NEW|REOPENED → «Назначить», ASSIGNED..IN_PROGRESS → «Переназначить» — иначе панель
// скрыта), модал (каскад своих техников listTechnicians(user.contractorId) — W6-1,
// техник обязателен в панели подрядчика, плановое окно assign, тело 1:1 контракту с
// contractorId=user.contractorId всегда), успех → onUpdated, 403 от бэка — showProblem,
// модал открыт. Сеть не используется — адаптер axios подменяется.
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { notification } from 'antd';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import type { WorkOrderView } from '../api';
import { AuthContext, type AuthContextValue } from '../app/authContext';
import { ContractorAssignPanel } from './ContractorAssignPanel';
import assignByContractor200 from '../api/fixtures/work-order-assign-200-by-contractor.json';
import assignForeignContractor403 from '../api/fixtures/work-order-assign-403-foreign-contractor.json';
import technicians200 from '../api/fixtures/users-200-contractor-technicians.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);

const CONTRACTOR_ID = '60000000-0000-0000-0000-000000000001';
const CONTRACTOR = {
  id: '80000000-0000-0000-0000-000000000012',
  username: 'cm-servis',
  fullName: 'Николай Прохоров',
  roles: ['CONTRACTOR_MANAGER'] as Array<'CONTRACTOR_MANAGER'>,
  networkId: null,
  storeId: null,
  contractorId: CONTRACTOR_ID,
};

/** Наряд своего подрядчика в REOPENED (после reject директора, W5-5) — позиция «Назначить». */
const REOPENED_ORDER = {
  id: 'a0000000-0000-0000-0000-000000000003',
  number: 'WO-2026-000003',
  contractorId: CONTRACTOR_ID,
  status: 'REOPENED',
} as unknown as WorkOrderView;

interface SeenRequest {
  url?: string;
  method?: string;
  body?: string;
  params?: unknown;
}

let seen: SeenRequest[] = [];

type StubResponse = { ok: true; data: unknown } | { ok: false; status: number; body: unknown };

/** Адаптер: GET /api/users (каскад техников) + POST /api/work-orders/{id}/assign|reassign. */
function installAdapter(responses: StubResponse[]): void {
  let call = 0;
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    seen.push({
      url: config.url,
      method: config.method,
      params: config.params,
      body: typeof config.data === 'string' ? config.data : config.data ? JSON.stringify(config.data) : undefined,
    });
    const url = config.url ?? '';
    if (url === '/api/users') {
      return Promise.resolve({
        status: 200,
        statusText: '',
        headers: {},
        data: technicians200,
        config,
      } as AxiosResponse);
    }
    if (url.endsWith('/assign') || url.endsWith('/reassign')) {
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

function actionCalls(): SeenRequest[] {
  return seen.filter((r) => r.url?.endsWith('/assign') || r.url?.endsWith('/reassign'));
}

function userCalls(): SeenRequest[] {
  return seen.filter((r) => r.url === '/api/users');
}

function authValue(): AuthContextValue {
  return {
    status: 'authenticated',
    user: CONTRACTOR,
    login: () => Promise.resolve(),
    logout: () => undefined,
  };
}

function renderPanel(order = REOPENED_ORDER): void {
  render(
    <AuthContext.Provider value={authValue()}>
      <ContractorAssignPanel order={order} onUpdated={() => undefined} />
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

describe('ContractorAssignPanel: гейты', () => {
  it('свой наряд в REOPENED — панель с кнопкой «Назначить техника» видна', () => {
    renderPanel();
    expect(screen.getByTestId('contractor-assign')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Назначить техника' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Переназначить техника' })).not.toBeInTheDocument();
  });

  it('свой наряд в ASSIGNED — кнопка «Переназначить техника» (assign недоступен)', () => {
    renderPanel({ ...REOPENED_ORDER, status: 'ASSIGNED' } as WorkOrderView);
    expect(screen.getByTestId('contractor-assign')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Переназначить техника' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Назначить техника' })).not.toBeInTheDocument();
  });

  it('чужой подрядчик — панель скрыта (403 бэка из UI недостижим)', () => {
    renderPanel({ ...REOPENED_ORDER, contractorId: '60000000-0000-0000-0000-000000000002' } as WorkOrderView);
    expect(screen.queryByTestId('contractor-assign')).not.toBeInTheDocument();
  });

  it('NEW без подрядчика — панель скрыта (NEW подрядчику не виден вовсе, W6-1)', () => {
    renderPanel({ ...REOPENED_ORDER, contractorId: null } as unknown as WorkOrderView);
    expect(screen.queryByTestId('contractor-assign')).not.toBeInTheDocument();
  });

  it('не-actionable статус (SUBMITTED) — панель скрыта', () => {
    renderPanel({ ...REOPENED_ORDER, status: 'SUBMITTED' } as WorkOrderView);
    expect(screen.queryByTestId('contractor-assign')).not.toBeInTheDocument();
  });
});

describe('ContractorAssignPanel: назначение (assign)', () => {
  it('каскад: открытие модала — GET /api/users?role=TECHNICIAN&contractorId=свой; техник обязателен', async () => {
    installAdapter([{ ok: true, data: assignByContractor200 }]);
    renderPanel();

    fireEvent.click(screen.getByRole('button', { name: 'Назначить техника' }));
    const dialog = await screen.findByRole('dialog');

    await waitFor(() => expect(userCalls()).toHaveLength(1));
    expect(userCalls()[0].params).toEqual({ role: 'TECHNICIAN', contractorId: CONTRACTOR_ID, page: 0, size: 200 });
    // свои техники из живой фикстуры в опциях селекта
    fireEvent.mouseDown(within(dialog).getByRole('combobox'));
    await waitFor(() => expect(document.querySelectorAll('.ant-select-item-option').length).toBeGreaterThan(0));

    // пустой submit — валидация «Выберите техника», POST нет
    fireEvent.click(within(dialog).getByRole('button', { name: 'Назначить' }));
    await waitFor(() =>
      expect(within(dialog).getByText('Выберите техника')).toBeInTheDocument(),
    );
    expect(actionCalls()).toHaveLength(0);
  });

  it('выбор техника + окно + комментарий → POST /assign { contractorId: свой, … } 200 → onUpdated', async () => {
    installAdapter([{ ok: true, data: assignByContractor200 }]);
    const onUpdated = vi.fn();
    render(
      <AuthContext.Provider value={authValue()}>
        <ContractorAssignPanel order={REOPENED_ORDER} onUpdated={onUpdated} />
      </AuthContext.Provider>,
    );

    fireEvent.click(screen.getByRole('button', { name: 'Назначить техника' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getByRole('combobox'));
    const option = await screen.findByText('Алексей Морозов', { selector: '.ant-select-item-option-content' });
    fireEvent.click(option);
    fireEvent.change(within(dialog).getByPlaceholderText('Что передать технику'), {
      target: { value: 'переназначение после отказа' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Назначить' }));

    await waitFor(() => expect(actionCalls()).toHaveLength(1));
    const call = actionCalls()[0];
    expect(call.url).toBe('/api/work-orders/a0000000-0000-0000-0000-000000000003/assign');
    const body = JSON.parse(call.body ?? '{}');
    expect(body.contractorId).toBe(CONTRACTOR_ID);
    expect(body.technicianId).toBe('80000000-0000-0000-0000-000000000015');
    expect(body.comment).toBe('переназначение после отказа');
    expect(onUpdated).toHaveBeenCalledWith(assignByContractor200);
  });

  it('403 чужой contractorId (гонка/устаревание) — showProblem, модал открыт', async () => {
    installAdapter([
      { ok: false, status: 403, body: assignForeignContractor403 },
    ]);
    renderPanel();

    fireEvent.click(screen.getByRole('button', { name: 'Назначить техника' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getByRole('combobox'));
    const option = await screen.findByText('Алексей Морозов', { selector: '.ant-select-item-option-content' });
    fireEvent.click(option);
    fireEvent.click(within(dialog).getByRole('button', { name: 'Назначить' }));

    await waitFor(() => expect(actionCalls()).toHaveLength(1));
    expect(vi.mocked(notification.error)).toHaveBeenCalled();
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

describe('ContractorAssignPanel: переназначение (reassign)', () => {
  it('ASSIGNED → POST /reassign с телом { contractorId: свой, technicianId, comment } → onUpdated', async () => {
    installAdapter([{ ok: true, data: { ...assignByContractor200, status: 'ASSIGNED' } }]);
    const onUpdated = vi.fn();
    render(
      <AuthContext.Provider value={authValue()}>
        <ContractorAssignPanel
          order={{ ...REOPENED_ORDER, status: 'ASSIGNED', technicianId: '80000000-0000-0000-0000-000000000015' } as WorkOrderView}
          onUpdated={onUpdated}
        />
      </AuthContext.Provider>,
    );

    fireEvent.click(screen.getByRole('button', { name: 'Переназначить техника' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getByRole('combobox'));
    const option = await screen.findByText('Алексей Морозов', { selector: '.ant-select-item-option-content' });
    fireEvent.click(option);
    fireEvent.click(within(dialog).getByRole('button', { name: 'Переназначить' }));

    await waitFor(() => expect(actionCalls()).toHaveLength(1));
    const call = actionCalls()[0];
    expect(call.url).toBe('/api/work-orders/a0000000-0000-0000-0000-000000000003/reassign');
    const body = JSON.parse(call.body ?? '{}');
    expect(body).toEqual({
      contractorId: CONTRACTOR_ID,
      technicianId: '80000000-0000-0000-0000-000000000015',
    });
    expect(onUpdated).toHaveBeenCalledTimes(1);
  });
});

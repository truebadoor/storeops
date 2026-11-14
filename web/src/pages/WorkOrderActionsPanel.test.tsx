// Юнит-тесты панели действий диспетчера (issue W2-4): гейтинг кнопок по всем
// статусам конвейера, каскад подрядчик→техники, валидация форм (подрядчик
// обязателен, причина отмены обязательна), предупреждение «техник обязателен для
// исполнения» при пустом технике, сборка тела assign (плановое окно), 409 →
// showProblem с сохранением формы. Сеть не используется — адаптер axios.
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { message as antdMessage, Modal, notification } from 'antd';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import type { WorkOrderStatus, WorkOrderView } from '../api';
import { buildExecutorRequest } from './assignRequest';
import { WorkOrderActionsPanel } from './WorkOrderActionsPanel';
import problem409 from '../api/fixtures/work-order-409-invalid-transition.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(Modal, 'confirm').mockImplementation((config) => {
  // Заглушка confirms: показ текста проверяем отдельно через рендер-вариант,
  // в остальных тестах сразу «OK» — продолжаем действие.
  lastConfirm = config;
  return {
    destroy: () => undefined,
    update: () => undefined,
  } as ReturnType<typeof Modal.confirm>;
});
let lastConfirm: Parameters<typeof Modal.confirm>[0] | null = null;

vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

/** Миним-наряд-болванка: статус подставляется тестом. */
function orderWith(status: WorkOrderStatus): WorkOrderView {
  return {
    id: 'a0000000-0000-0000-0000-000000000001',
    number: 'WO-2026-000001',
    networkId: '10000000-0000-0000-0000-000000000001',
    storeId: '30000000-0000-0000-0000-000000000001',
    origin: 'INCIDENT',
    title: 'Ремонт морозильного ларя',
    priority: 'HIGH',
    status,
    createdAt: '2026-11-08T22:45:50Z',
  };
}

const CONTRACTORS_PAGE = {
  content: [
    { id: 'c-1', name: 'ХолодСервис', status: 'ACTIVE' },
    { id: 'c-2', name: 'СервисПро', status: 'ACTIVE' },
    { id: 'c-archived', name: 'АрхивныйПодрядчик', status: 'ARCHIVED' },
  ],
  page: 0,
  size: 200,
  totalElements: 3,
  totalPages: 1,
};
const TECHNICIANS_PAGE = {
  content: [
    { id: 't-1', username: 'tech1', fullName: 'Алексей Морозов', roles: ['TECHNICIAN'], isActive: true },
    { id: 't-2', username: 'tech2', fullName: 'Сергей Виноградов', roles: ['TECHNICIAN'], isActive: true },
  ],
  page: 0,
  size: 200,
  totalElements: 2,
  totalPages: 1,
};

interface SeenRequest {
  url?: string;
  method?: string;
  body?: string;
}

let seen: SeenRequest[] = [];

type ActionResponse = { ok: true; data: unknown } | { ok: false; status: number; body: unknown };

/** Адаптер: справочники всегда, действия (POST /api/work-orders/{id}/<action>) —
 *  по очереди ответов (последний повторяется). */
function installAdapter(actionResponses: ActionResponse[]): void {
  let actionCall = 0;
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    seen.push({
      url: config.url,
      method: config.method,
      body:
        typeof config.data === 'string'
          ? config.data
          : config.data
            ? JSON.stringify(config.data)
            : undefined,
    });
    const url = config.url ?? '';
    if (url.startsWith('/api/contractors')) {
      return resolveWith(config, CONTRACTORS_PAGE);
    }
    if (url.startsWith('/api/users')) {
      return resolveWith(config, TECHNICIANS_PAGE);
    }
    if (url.startsWith('/api/work-orders/')) {
      const response = actionResponses[Math.min(actionCall, actionResponses.length - 1)];
      actionCall += 1;
      if (response.ok) {
        return resolveWith(config, response.data);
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

function resolveWith(
  config: InternalAxiosRequestConfig | undefined,
  data: unknown,
): Promise<AxiosResponse> {
  return Promise.resolve({ status: 200, statusText: '', headers: {}, data, config } as AxiosResponse);
}

function actionCalls(): SeenRequest[] {
  return seen.filter((r) => r.url?.startsWith('/api/work-orders/'));
}

// Combobox-инпуты AntD Select имеют стабильные id по имени поля формы.
function contractorBox(dialog: HTMLElement): HTMLElement {
  return dialog.querySelector('#contractorId') as HTMLElement;
}
function technicianBox(dialog: HTMLElement): HTMLElement {
  return dialog.querySelector('#technicianId') as HTMLElement;
}

function renderPanel(order: WorkOrderView, onUpdated = () => undefined): void {
  render(<WorkOrderActionsPanel order={order} onUpdated={onUpdated} />);
}

beforeEach(() => {
  seen = [];
  lastConfirm = null;
});

afterEach(() => {
  cleanup();
  http.defaults.adapter = undefined;
  clearToken();
});

describe('WorkOrderActionsPanel: гейтинг по статусам', () => {
  const cases: Array<[WorkOrderStatus, string[]]> = [
    ['NEW', ['Назначить', 'Отменить']],
    ['REOPENED', ['Назначить', 'Отменить']],
    ['ASSIGNED', ['Переназначить', 'Отменить']],
    ['ACKNOWLEDGED', ['Переназначить', 'Отменить']],
    ['EN_ROUTE', ['Переназначить', 'Отменить']],
    ['IN_PROGRESS', ['Переназначить', 'Отменить']],
    ['SUBMITTED', []],
    ['ACCEPTED', ['Закрыть']],
    ['CLOSED', []],
    ['CANCELLED', []],
  ];
  it.each(cases)('статус %s — кнопки: %j', (status, expected) => {
    renderPanel(orderWith(status));
    for (const label of ['Назначить', 'Переназначить', 'Закрыть', 'Отменить']) {
      const buttons = screen.queryAllByRole('button', { name: label });
      if (expected.includes(label)) {
        expect(buttons).toHaveLength(1);
      } else {
        expect(buttons).toHaveLength(0);
      }
    }
  });
});

describe('WorkOrderActionsPanel: assign', () => {
  it('каскад: подрядчик → техники; пустой техник — подтверждение «обязателен для исполнения»; тело запроса', async () => {
    installAdapter([
      {
        ok: true,
        data: { ...orderWith('ASSIGNED'), contractorId: 'c-2', contractorName: 'СервисПро' },
      },
    ]);
    const onUpdated = vi.fn();
    renderPanel(orderWith('NEW'), onUpdated);

    fireEvent.click(screen.getByRole('button', { name: 'Назначить' }));

    const dialog = await screen.findByRole('dialog');
    // подрядчик: открыть селект и выбрать «СервисПро»
    fireEvent.mouseDown(contractorBox(dialog));
    fireEvent.click(await screen.findByRole('option', { name: 'СервисПро' }));
    // техники подгрузились каскадом (архивный подрядчик не предлагается);
    // опции видны в открытом дропдауне техника
    fireEvent.mouseDown(technicianBox(dialog));
    expect(await screen.findByRole('option', { name: 'Алексей Морозов' })).toBeInTheDocument();
    expect(screen.getByRole('option', { name: 'Сергей Виноградов' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: /Архивный/ })).not.toBeInTheDocument();
    expect(seen.some((r) => r.url?.startsWith('/api/users'))).toBe(true);

    // техник НЕ выбран → подтверждение, а не сразу POST
    fireEvent.click(within(dialog).getByRole('button', { name: 'Назначить' }));
    await waitFor(() => {
      expect(lastConfirm).not.toBeNull();
    });
    expect(lastConfirm?.title).toBe('Техник не выбран');
    expect(String(lastConfirm?.content)).toContain('обязателен для исполнения');
    expect(actionCalls()).toHaveLength(0);

    // подтверждение → POST assign без technicianId
    await lastConfirm?.onOk?.({} as MouseEvent);
    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    expect(actionCalls()[0].url).toBe('/api/work-orders/a0000000-0000-0000-0000-000000000001/assign');
    expect(JSON.parse(actionCalls()[0].body ?? '{}')).toEqual({ contractorId: 'c-2' });
    expect(onUpdated).toHaveBeenCalledWith(
      expect.objectContaining({ status: 'ASSIGNED', contractorName: 'СервисПро' }),
    );
  });

  it('с выбранным техником — POST сразу, technicianId в теле, валидация подрядчика блокирует пустой сабмит', async () => {
    installAdapter([
      {
        ok: true,
        data: { ...orderWith('ASSIGNED'), contractorId: 'c-1', technicianId: 't-1', technicianName: 'Алексей Морозов' },
      },
    ]);
    renderPanel(orderWith('NEW'));

    fireEvent.click(screen.getByRole('button', { name: 'Назначить' }));
    const dialog = await screen.findByRole('dialog');

    // пустой сабмит — ошибка валидации, POST нет
    fireEvent.click(within(dialog).getByRole('button', { name: 'Назначить' }));
    expect(await screen.findByText('Подрядчик обязателен')).toBeInTheDocument();
    expect(actionCalls()).toHaveLength(0);

    // выбрать подрядчика и техника → POST без подтверждений
    fireEvent.mouseDown(contractorBox(dialog));
    fireEvent.click(await screen.findByRole('option', { name: 'ХолодСервис' }));
    fireEvent.mouseDown(technicianBox(dialog));
    fireEvent.click(await screen.findByRole('option', { name: 'Алексей Морозов' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Назначить' }));

    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    expect(JSON.parse(actionCalls()[0].body ?? '{}')).toEqual({
      contractorId: 'c-1',
      technicianId: 't-1',
    });
  });

  it('409 от бэка — showProblem, форма остаётся открытой', async () => {
    installAdapter([{ ok: false, status: 409, body: problem409 }]);
    renderPanel(orderWith('NEW'));

    fireEvent.click(screen.getByRole('button', { name: 'Назначить' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(contractorBox(dialog));
    fireEvent.click(await screen.findByRole('option', { name: 'ХолодСервис' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Назначить' }));

    // техник пуст → подтверждение → OK → 409
    await waitFor(() => {
      expect(lastConfirm).not.toBeNull();
    });
    await lastConfirm?.onOk?.({} as MouseEvent);

    await waitFor(() => {
      expect(vi.mocked(notification.error)).toHaveBeenCalled();
    });
    // модал остался открыт, значения формы на месте
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(screen.getAllByText('ХолодСервис').length).toBeGreaterThan(0);
  });
});

describe('WorkOrderActionsPanel: cancel/close', () => {
  it('cancel: пустая причина блокирует; с причиной — POST { reason }', async () => {
    installAdapter([{ ok: true, data: { ...orderWith('NEW'), status: 'CANCELLED', cancelReason: 'Дубликат' } }]);
    const onUpdated = vi.fn();
    renderPanel(orderWith('NEW'), onUpdated);

    fireEvent.click(screen.getByRole('button', { name: 'Отменить' }));
    const dialog = await screen.findByRole('dialog');

    fireEvent.click(within(dialog).getByRole('button', { name: 'Отменить наряд' }));
    expect(await screen.findByText('Причина отмены обязательна')).toBeInTheDocument();
    expect(actionCalls()).toHaveLength(0);

    fireEvent.change(within(dialog).getByPlaceholderText('Почему наряд отменяется'), {
      target: { value: 'Дубликат заявки' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Отменить наряд' }));

    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    expect(actionCalls()[0].url).toContain('/cancel');
    expect(JSON.parse(actionCalls()[0].body ?? '{}')).toEqual({ reason: 'Дубликат заявки' });
    expect(onUpdated).toHaveBeenCalledWith(expect.objectContaining({ status: 'CANCELLED' }));
  });

  it('close: комментарий опционален — POST {} сразу', async () => {
    installAdapter([{ ok: true, data: { ...orderWith('ACCEPTED'), status: 'CLOSED' } }]);
    const onUpdated = vi.fn();
    renderPanel(orderWith('ACCEPTED'), onUpdated);

    fireEvent.click(screen.getByRole('button', { name: 'Закрыть' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Закрыть наряд' }));

    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    expect(actionCalls()[0].url).toContain('/close');
    expect(JSON.parse(actionCalls()[0].body ?? '{}')).toEqual({});
    expect(onUpdated).toHaveBeenCalledWith(expect.objectContaining({ status: 'CLOSED' }));
  });
});

describe('buildExecutorRequest (чистая функция)', () => {
  it('окно конвертируется в ISO только для assign при заполненном from', () => {
    const from = { toISOString: () => '2026-11-20T10:00:00.000Z' } as unknown as import('dayjs').Dayjs;
    const to = { toISOString: () => '2026-11-20T12:00:00.000Z' } as unknown as import('dayjs').Dayjs;
    const withWindow = buildExecutorRequest(
      { contractorId: 'c-1', technicianId: 't-1', plannedWindow: [from, to], comment: '  ок  ' },
      true,
    );
    expect(withWindow).toEqual({
      contractorId: 'c-1',
      technicianId: 't-1',
      comment: 'ок',
      plannedWindowFrom: '2026-11-20T10:00:00.000Z',
      plannedWindowTo: '2026-11-20T12:00:00.000Z',
    });
    const withoutWindow = buildExecutorRequest(
      { contractorId: 'c-1', plannedWindow: [from, to] },
      false,
    );
    expect(withoutWindow).toEqual({ contractorId: 'c-1' });
    // пустой from → поля окна не пишутся
    const emptyWindow = buildExecutorRequest(
      { contractorId: 'c-1', plannedWindow: [null, null] },
      true,
    );
    expect(emptyWindow).toEqual({ contractorId: 'c-1' });
  });
});

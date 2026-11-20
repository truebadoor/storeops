// Юнит-тесты модала регистрации инцидента (issue W2-5): валидация обязательных
// полей и длины категории, каскад оборудования по магазину, обработка живой
// 400-фикстуры (инлайн-ошибки полей, форма не очищается), 201 → тост + onCreated
// (переход на карточку делает страница). Сеть не используется — адаптер axios.
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { message as antdMessage, notification } from 'antd';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import { IncidentCreateModal } from './IncidentCreateModal';
import incident400 from '../api/fixtures/incident-400-validation.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const STORES_PAGE = {
  content: [
    { id: 's-1', networkId: 'n-1', code: 'ALFA-001', name: 'Альфа Ритейл — Химки', timezone: 'Europe/Moscow', status: 'ACTIVE' },
    { id: 's-arch', networkId: 'n-1', code: 'ALFA-099', name: 'Архивный магазин', timezone: 'Europe/Moscow', status: 'ARCHIVED' },
  ],
  page: 0,
  size: 200,
  totalElements: 2,
  totalPages: 1,
};
const EQUIPMENT_PAGE = {
  content: [
    { id: 'e-1', storeId: 's-1', code: 'ALFA-001-RF-01', name: 'Морозильный ларь', kind: 'REFRIGERATION', status: 'ACTIVE' },
    { id: 'e-arch', storeId: 's-1', code: 'ALFA-001-XX-99', name: 'Списанное', kind: 'OTHER', status: 'ARCHIVED' },
  ],
  page: 0,
  size: 200,
  totalElements: 2,
  totalPages: 1,
};

interface SeenRequest {
  url?: string;
  method?: string;
  params?: unknown;
  body?: string;
}

let seen: SeenRequest[] = [];

type IncidentResponse = { ok: true; data: unknown } | { ok: false; status: number; body: unknown };

function installAdapter(incidentResponses: IncidentResponse[]): void {
  let incidentCall = 0;
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    seen.push({
      url: config.url,
      method: config.method,
      params: config.params,
      body:
        typeof config.data === 'string'
          ? config.data
          : config.data
            ? JSON.stringify(config.data)
            : undefined,
    });
    const url = config.url ?? '';
    if (url === '/api/stores/s-1') {
      // W5-4: getStore для fixedStoreId (имя магазина в подписи модала)
      return resolveWith(config, {
        id: 's-1',
        networkId: 'n-1',
        code: 'ALFA-001',
        name: 'Альфа Ритейл — Химки',
        timezone: 'Europe/Moscow',
        status: 'ACTIVE',
      });
    }
    if (url.startsWith('/api/stores')) {
      return resolveWith(config, STORES_PAGE);
    }
    if (url.startsWith('/api/equipment')) {
      return resolveWith(config, EQUIPMENT_PAGE);
    }
    if (url === '/api/work-orders/w-1' || url === '/api/incidents') {
      // /api/work-orders/w-1 — дозапрос номера для тоста
      if (url === '/api/work-orders/w-1') {
        return resolveWith(config, { id: 'w-1', number: 'WO-2026-000099', status: 'NEW' });
      }
      const response = incidentResponses[Math.min(incidentCall, incidentResponses.length - 1)];
      incidentCall += 1;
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

function incidentCalls(): SeenRequest[] {
  return seen.filter((r) => r.url === '/api/incidents');
}

function equipmentCalls(): SeenRequest[] {
  return seen.filter((r) => r.url === '/api/equipment');
}

function renderModal(onCreated = () => undefined, fixedStoreId?: string): void {
  render(
    <IncidentCreateModal onClose={() => undefined} onCreated={onCreated} fixedStoreId={fixedStoreId} />,
  );
}

function selectOption(inputId: string, optionName: string): void {
  // AntD Select: открытие дропдауна mousedown'ом по инпуту, выбор — клик по опции.
  const input = document.querySelector(`#${inputId}`) as HTMLElement;
  fireEvent.mouseDown(input);
  fireEvent.click(screen.getByRole('option', { name: optionName }));
}

const VALID_VALUES = {
  store: 'Альфа Ритейл — Химки',
  equipment: 'Морозильный ларь',
  category: 'Холодильное оборудование',
  priority: 'Высокий',
  description: 'Ларь не держит температуру',
};

beforeEach(() => {
  seen = [];
});

afterEach(() => {
  cleanup();
  http.defaults.adapter = undefined;
  clearToken();
});

describe('IncidentCreateModal: валидация', () => {
  it('пустой сабмит — сообщения на 4 обязательных полях, POST нет', async () => {
    installAdapter([{ ok: true, data: {} }]);
    renderModal();

    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать инцидент' }));

    // валидация AntD асинхронна — все сообщения ждём
    expect(await screen.findByText('Магазин обязателен')).toBeInTheDocument();
    expect(await screen.findByText('Категория обязательна')).toBeInTheDocument();
    expect(await screen.findByText('Приоритет обязателен')).toBeInTheDocument();
    expect(await screen.findByText('Описание обязательно')).toBeInTheDocument();
    expect(incidentCalls()).toHaveLength(0);
  });

  it('category длиннее 64 символов — блок с сообщением, POST нет', async () => {
    installAdapter([{ ok: true, data: {} }]);
    renderModal();

    const dialog = await screen.findByRole('dialog');
    selectOption('storeId', VALID_VALUES.store);
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Холодильное оборудование'), {
      target: { value: 'К'.repeat(65) },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать инцидент' }));

    expect(await screen.findByText('Категория — не больше 64 символов')).toBeInTheDocument();
    expect(incidentCalls()).toHaveLength(0);
  });
});

describe('IncidentCreateModal: каскад оборудования', () => {
  it('выбор магазина — запрос /api/equipment?storeId=; архивное не предлагается', async () => {
    installAdapter([{ ok: true, data: {} }]);
    renderModal();

    await screen.findByRole('dialog');
    selectOption('storeId', VALID_VALUES.store);

    await waitFor(() => {
      expect(equipmentCalls()).toHaveLength(1);
    });
    expect(equipmentCalls()[0].params).toEqual({ storeId: 's-1', page: 0, size: 200 });

    fireEvent.mouseDown(document.querySelector('#equipmentId') as HTMLElement);
    expect(await screen.findByRole('option', { name: 'Морозильный ларь (ALFA-001-RF-01)' })).toBeInTheDocument();
    expect(screen.queryByRole('option', { name: /Списанное/ })).not.toBeInTheDocument();
  });
});

describe('IncidentCreateModal: 400 от бэка', () => {
  it('живая 400-фикстура — инлайн-ошибки у полей, форма не очищается, перехода нет', async () => {
    installAdapter([{ ok: false, status: 400, body: incident400 }]);
    const onCreated = vi.fn();
    renderModal(onCreated);

    const dialog = await screen.findByRole('dialog');
    selectOption('storeId', VALID_VALUES.store);
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Холодильное оборудование'), {
      target: { value: VALID_VALUES.category },
    });
    selectOption('priority', VALID_VALUES.priority);
    fireEvent.change(within(dialog).getByPlaceholderText('Что произошло'), {
      target: { value: VALID_VALUES.description },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать инцидент' }));

    await waitFor(() => {
      expect(incidentCalls()).toHaveLength(1);
    });
    // инлайн-ошибки из problem+json: «поле: сообщение» → под полем.
    // Не findOne: findAllByText резолвится по первому матчу, а AntD рендерит
    // ошибки не атомарно (гонка CI, issue #70) — полный набор ждём через waitFor.
    await waitFor(() => {
      expect(screen.getAllByText('must not be blank')).toHaveLength(3);
    });
    expect(await screen.findByText('must not be null')).toBeInTheDocument();
    // форма не очищена: категория на месте, перехода не было
    expect(within(dialog).getByPlaceholderText('Например: Холодильное оборудование')).toHaveValue(VALID_VALUES.category);
    expect(onCreated).not.toHaveBeenCalled();
  });
});

describe('IncidentCreateModal: 201', () => {
  it('успех — POST с телом контракта, тост с номером, onCreated(workOrderId)', async () => {
    installAdapter([{ ok: true, data: { id: 'i-1', workOrderId: 'w-1', status: 'REGISTERED' } }]);
    const onCreated = vi.fn();
    renderModal(onCreated);

    const dialog = await screen.findByRole('dialog');
    selectOption('storeId', VALID_VALUES.store);
    fireEvent.mouseDown(document.querySelector('#equipmentId') as HTMLElement);
    fireEvent.click(await screen.findByRole('option', { name: 'Морозильный ларь (ALFA-001-RF-01)' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Холодильное оборудование'), {
      target: { value: VALID_VALUES.category },
    });
    selectOption('priority', VALID_VALUES.priority);
    fireEvent.change(within(dialog).getByPlaceholderText('Что произошло'), {
      target: { value: VALID_VALUES.description },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать инцидент' }));

    await waitFor(() => {
      expect(incidentCalls()).toHaveLength(1);
    });
    expect(JSON.parse(incidentCalls()[0].body ?? '{}')).toEqual({
      storeId: 's-1',
      equipmentId: 'e-1',
      category: VALID_VALUES.category,
      priority: 'HIGH',
      description: VALID_VALUES.description,
    });
    // тост с номером авто-наряда (дозапрос карточки) + переход
    await waitFor(() => {
      expect(vi.mocked(antdMessage.success)).toHaveBeenCalledWith('Инцидент создан, наряд WO-2026-000099');
    });
    expect(onCreated).toHaveBeenCalledWith('w-1');
  });
});

describe('IncidentCreateModal: fixedStoreId (W5-4, директор /store)', () => {
  const FIXED_STORE_ID = 's-1';

  it('селект магазина скрыт, имя из GET /api/stores/{id}, оборудование каскадом сразу', async () => {
    installAdapter([{ ok: true, data: {} }]);
    renderModal(() => undefined, FIXED_STORE_ID);

    const dialog = await screen.findByRole('dialog');
    // селект магазина скрыт: placeholder выбора магазина отсутствует
    expect(screen.queryByText('Выберите магазин')).not.toBeInTheDocument();
    // имя магазина — подпись из getStore
    expect(await screen.findByText('Альфа Ритейл — Химки')).toBeInTheDocument();
    // оборудование каскадом по фиксированному магазину — без выбора магазина
    await waitFor(() => expect(equipmentCalls()).toHaveLength(1));
    expect(equipmentCalls()[0].params).toEqual({ storeId: FIXED_STORE_ID, page: 0, size: 200 });
    // валидация «Магазин обязателен» не появляется при пустом сабмите остального
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать инцидент' }));
    expect(screen.queryByText('Магазин обязателен')).not.toBeInTheDocument();
  });

  it('POST /api/incidents уходит с storeId=fixedStoreId без ввода пользователя', async () => {
    installAdapter([{ ok: true, data: { id: 'i-1', workOrderId: 'w-1', status: 'REGISTERED' } }]);
    const onCreated = vi.fn();
    renderModal(onCreated, FIXED_STORE_ID);

    const dialog = await screen.findByRole('dialog');
    await screen.findByText('Альфа Ритейл — Химки');
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Холодильное оборудование'), {
      target: { value: VALID_VALUES.category },
    });
    selectOption('priority', VALID_VALUES.priority);
    fireEvent.change(within(dialog).getByPlaceholderText('Что произошло'), {
      target: { value: VALID_VALUES.description },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать инцидент' }));

    await waitFor(() => {
      expect(incidentCalls()).toHaveLength(1);
    });
    const body = JSON.parse(incidentCalls()[0].body ?? '{}');
    expect(body.storeId).toBe(FIXED_STORE_ID);
    expect(body.category).toBe(VALID_VALUES.category);
    expect(body.priority).toBe('HIGH');
    // 201: тост с номером авто-наряда и onCreated — как у диспетчерского потока
    expect(antdMessage.success).toHaveBeenCalledWith(
      expect.stringContaining('WO-2026-000099'),
    );
    expect(onCreated).toHaveBeenCalledWith('w-1');
  });
});

// Юнит-тесты страницы «Датчики» (issue W3-5): рендер строк по живой фикстуре W3-2
// (код/тип/единица/пороги/оборудование/статус), фильтры storeId/equipmentId (каскад
// магазин → оборудование) и URL-sync, серверная пагинация, форма (каскад магазин →
// оборудование, kind свободной строкой, пороги с проверкой min < max), архивация и
// ветки 400/409.
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { message as antdMessage, notification } from 'antd';
import { MemoryRouter, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import {
  callsTo,
  installPageAdapter,
  type PageRoute,
  type RecordedRequest,
  type StubResponse,
} from '../test/pageAdapter';
import { SensorsPage } from './SensorsPage';
import sensors200 from '../api/fixtures/sensors-200.json';
import stores200 from '../api/fixtures/stores-200.json';
import equipment200 from '../api/fixtures/equipment-200.json';
import sensors400 from '../api/fixtures/sensors-400-validation.json';
import sensors409 from '../api/fixtures/sensors-409-duplicate-code.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const ALPHA_STORE_ID = '30000000-0000-0000-0000-000000000001';
const FIRST_EQUIP_ID = '40000000-0000-0000-0000-000000000001';
const FIRST_SENSOR_ID = '50000000-0000-0000-0000-000000000001';

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: sensors200 };
const STORES_OK: StubResponse = { ok: true, data: stores200 };
const EQUIPMENT_OK: StubResponse = { ok: true, data: equipment200 };

let seen: RecordedRequest[] = [];
let lastSearch = '';

function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher/sensors'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <SensorsPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

/** Маршруты страницы: датчики + справочники магазинов и оборудования. */
function sensorRoutes(options: {
  sensors?: StubResponse | StubResponse[];
  mutation?: PageRoute;
}): PageRoute[] {
  const sensors = options.sensors ?? LIST_OK;
  const routes: PageRoute[] = [
    { method: 'get', url: '/api/sensors*', responses: Array.isArray(sensors) ? sensors : [sensors] },
    { method: 'get', url: '/api/stores*', responses: [STORES_OK] },
    { method: 'get', url: '/api/equipment*', responses: [EQUIPMENT_OK] },
  ];
  if (options.mutation) {
    routes.push(options.mutation);
  }
  return routes;
}

function sensorCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/sensors');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return sensorCalls('get');
}

async function selectOption(comboboxIndex: number, optionName: string): Promise<void> {
  fireEvent.mouseDown(screen.getAllByRole('combobox')[comboboxIndex]);
  fireEvent.click(await screen.findByRole('option', { name: optionName }));
}

beforeEach(() => {
  seen = [];
  lastSearch = '';
  vi.clearAllMocks();
});

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('SensorsPage: рендер по фикстуре W3-2', () => {
  it('рендерит код, тип, единицу, пороги, оборудование и статус; стартовый запрос — page=0&size=20', async () => {
    installPageAdapter(sensorRoutes({}), seen);

    renderPage();

    expect(await screen.findByText('ALFA-001-RF-01-T1')).toBeInTheDocument();
    expect(screen.getAllByText('TEMPERATURE').length).toBeGreaterThan(0);
    expect(screen.getAllByText('°C').length).toBeGreaterThan(0);
    // пороги «min … max unit»
    expect(screen.getAllByText('-20 … -16 °C').length).toBeGreaterThan(0);
    // оборудование резолвится по справочнику (id → код)
    expect(screen.getAllByText('ALFA-001-RF-01').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Активна').length).toBeGreaterThan(0);
    expect(screen.getByText('Всего датчиков: 16')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Датчики не найдены»', async () => {
    installPageAdapter(sensorRoutes({ sensors: { ok: true, data: EMPTY_PAGE } }), seen);

    renderPage();

    expect(await screen.findByText('Датчики не найдены')).toBeInTheDocument();
  });
});

describe('SensorsPage: фильтры и URL-sync', () => {
  it('каскад магазин → оборудование: storeId, затем equipmentId в запросе и URL', async () => {
    installPageAdapter(sensorRoutes({}), seen);

    renderPage();
    await screen.findByText('ALFA-001-RF-01-T1');

    // магазин
    await selectOption(0, 'Альфа Ритейл — Химки');
    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ storeId: ALPHA_STORE_ID, page: 0, size: 20 });
    });
    expect(lastSearch).toBe(`?storeId=${ALPHA_STORE_ID}`);

    // оборудование (опции отфильтрованы по магазину)
    fireEvent.mouseDown(screen.getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Морозильный ларь (ALFA-001-RF-01)' }));

    await waitFor(() => {
      expect(listCalls()[2]?.params).toEqual({
        storeId: ALPHA_STORE_ID,
        equipmentId: FIRST_EQUIP_ID,
        page: 0,
        size: 20,
      });
    });
    expect(lastSearch).toBe(`?storeId=${ALPHA_STORE_ID}&equipmentId=${FIRST_EQUIP_ID}`);
  });

  it('deep-link с фильтрами — состояние применено при старте', async () => {
    installPageAdapter(sensorRoutes({}), seen);

    renderPage(`/dispatcher/sensors?storeId=${ALPHA_STORE_ID}&equipmentId=${FIRST_EQUIP_ID}`);

    await screen.findByText('ALFA-001-RF-01-T1');
    expect(listCalls()[0].params).toEqual({
      storeId: ALPHA_STORE_ID,
      equipmentId: FIRST_EQUIP_ID,
      page: 0,
      size: 20,
    });
  });

  it('мусор в deep-link игнорируется — дефолтный запрос', async () => {
    installPageAdapter(sensorRoutes({}), seen);

    renderPage('/dispatcher/sensors?storeId=garbage&equipmentId=42&page=abc&size=999');

    await screen.findByText('ALFA-001-RF-01-T1');
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });
});

describe('SensorsPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(sensorRoutes({}), seen);

    renderPage('/dispatcher/sensors?size=2');

    expect(await screen.findByText('Всего датчиков: 16')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('SensorsPage: создание датчика', () => {
  it('пустой сабмит — валидация обязательных полей, POST нет', async () => {
    installPageAdapter(sensorRoutes({ mutation: { method: 'post', url: '/api/sensors', responses: [LIST_OK] } }), seen);

    renderPage();
    await screen.findByText('ALFA-001-RF-01-T1');
    fireEvent.click(screen.getByRole('button', { name: '+ Датчик' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Магазин обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Оборудование обязательно')).toBeInTheDocument();
    expect(await within(dialog).findByText('Код обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Тип обязателен')).toBeInTheDocument();
    expect(sensorCalls('post')).toHaveLength(0);
  });

  it('каскад магазин → оборудование и успех — POST с телом контракта, тост, список перечитан', async () => {
    const created = {
      id: '50000000-0000-0000-0000-0000000000ff',
      equipmentId: FIRST_EQUIP_ID,
      storeId: ALPHA_STORE_ID,
      code: 'ALFA-001-RF-01-T9',
      kind: 'TEMPERATURE',
      unit: '°C',
      minValue: -20,
      maxValue: -16,
      status: 'ACTIVE',
    };
    installPageAdapter(
      sensorRoutes({
        mutation: { method: 'post', url: '/api/sensors', responses: [{ ok: true, data: created }] },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01-T1');
    fireEvent.click(screen.getByRole('button', { name: '+ Датчик' }));
    const dialog = await screen.findByRole('dialog');
    // магазин → оборудование (каскад)
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл — Химки' }));
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Морозильный ларь (ALFA-001-RF-01)' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01-T1'), {
      target: { value: 'ALFA-001-RF-01-T9' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: TEMPERATURE'), {
      target: { value: 'TEMPERATURE' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(sensorCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(sensorCalls('post')[0].data))).toEqual({
      equipmentId: FIRST_EQUIP_ID,
      storeId: ALPHA_STORE_ID,
      code: 'ALFA-001-RF-01-T9',
      kind: 'TEMPERATURE',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Датчик создан'));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(listCalls()).toHaveLength(2);
  });

  it('пороги: max ≤ min — валидация «Максимум должен быть больше минимума», POST нет', async () => {
    installPageAdapter(sensorRoutes({ mutation: { method: 'post', url: '/api/sensors', responses: [LIST_OK] } }), seen);

    renderPage();
    await screen.findByText('ALFA-001-RF-01-T1');
    fireEvent.click(screen.getByRole('button', { name: '+ Датчик' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл — Химки' }));
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Морозильный ларь (ALFA-001-RF-01)' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01-T1'), {
      target: { value: 'X-T' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: TEMPERATURE'), {
      target: { value: 'TEMPERATURE' },
    });
    // min = 10, max = 5
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[0], { target: { value: '10' } });
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[1], { target: { value: '5' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Максимум должен быть больше минимума')).toBeInTheDocument();
    expect(sensorCalls('post')).toHaveLength(0);
  });

  it('живая 409-фикстура (дубликат кода) — тост problem+json, форма открыта', async () => {
    installPageAdapter(
      sensorRoutes({
        mutation: {
          method: 'post',
          url: '/api/sensors',
          responses: [{ ok: false, status: 409, body: sensors409 }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01-T1');
    fireEvent.click(screen.getByRole('button', { name: '+ Датчик' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл — Химки' }));
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Морозильный ларь (ALFA-001-RF-01)' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01-T1'), {
      target: { value: 'ALFA-001-RF-01-T1' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: TEMPERATURE'), {
      target: { value: 'TEMPERATURE' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(sensorCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('Датчик с кодом');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('живая 400-фикстура — инлайн-ошибки полей (errors[])', async () => {
    installPageAdapter(
      sensorRoutes({
        mutation: {
          method: 'post',
          url: '/api/sensors',
          responses: [{ ok: false, status: 400, body: sensors400 }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01-T1');
    fireEvent.click(screen.getByRole('button', { name: '+ Датчик' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл — Химки' }));
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Морозильный ларь (ALFA-001-RF-01)' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01-T1'), {
      target: { value: 'X' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: TEMPERATURE'), {
      target: { value: 'X' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(sensorCalls('post')).toHaveLength(1));
    await waitFor(() => expect(screen.getAllByText('must not be blank')).toHaveLength(2));
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

describe('SensorsPage: редактирование и архивация', () => {
  it('«Изменить» — форма предзаполнена, PATCH с полным телом, список перечитан', async () => {
    installPageAdapter(
      sensorRoutes({
        mutation: {
          method: 'patch',
          url: `/api/sensors/${FIRST_SENSOR_ID}`,
          responses: [
            { ok: true, data: { ...sensors200.content[0], code: 'ALFA-001-RF-01-T1-B' } },
          ],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01-T1');
    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01-T1')).toHaveValue('ALFA-001-RF-01-T1');
    expect(within(dialog).getByPlaceholderText('Например: TEMPERATURE')).toHaveValue('TEMPERATURE');
    // оборудование предзаполнено (каскад не чистит выбор при открытии)
    expect(await within(dialog).findByText('Морозильный ларь (ALFA-001-RF-01)')).toBeInTheDocument();

    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01-T1'), {
      target: { value: 'ALFA-001-RF-01-T1-B' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(sensorCalls('patch')).toHaveLength(1));
    expect(sensorCalls('patch')[0].url).toBe(`/api/sensors/${FIRST_SENSOR_ID}`);
    expect(JSON.parse(String(sensorCalls('patch')[0].data))).toEqual({
      equipmentId: FIRST_EQUIP_ID,
      storeId: ALPHA_STORE_ID,
      code: 'ALFA-001-RF-01-T1-B',
      kind: 'TEMPERATURE',
      unit: '°C',
      minValue: -20,
      maxValue: -16,
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Датчик изменён'));
    expect(listCalls()).toHaveLength(2);
  });

  it('архивация — POST archive, тост, статус «Архив» после перечитывания', async () => {
    const archivedPage = {
      ...sensors200,
      content: sensors200.content.map((sensor) =>
        sensor.id === FIRST_SENSOR_ID ? { ...sensor, status: 'ARCHIVED' } : sensor,
      ),
    };
    installPageAdapter(
      sensorRoutes({
        sensors: [LIST_OK, { ok: true, data: archivedPage }],
        mutation: {
          method: 'post',
          url: `/api/sensors/${FIRST_SENSOR_ID}/archive`,
          responses: [{ ok: true, data: { ...sensors200.content[0], status: 'ARCHIVED' } }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01-T1');
    fireEvent.click(screen.getByRole('button', { name: 'Архивировать датчик ALFA-001-RF-01-T1' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(sensorCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Датчик «ALFA-001-RF-01-T1» архивирован'),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(await screen.findByText('Архив')).toBeInTheDocument();
  });
});

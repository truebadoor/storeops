// Юнит-тесты страницы «Оборудование» (issue W3-5): рендер строк по живой фикстуре
// W3-2 (код/название/kind-тег/магазин/серийник/гарантия с меткой истёкшей/статус),
// фильтры storeId/status/q и URL-sync, серверная пагинация, форма (kind-enum, даты),
// архивация с предупреждением «датчики не архивируются каскадно», ветки 400/409.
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
import { EquipmentPage } from './EquipmentPage';
import equipment200 from '../api/fixtures/equipment-200.json';
import stores200 from '../api/fixtures/stores-200.json';
import equipment400 from '../api/fixtures/equipment-400-validation.json';
import equipment409 from '../api/fixtures/equipment-409-duplicate-code.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const ALPHA_STORE_ID = '30000000-0000-0000-0000-000000000001';
const FIRST_ID = '40000000-0000-0000-0000-000000000001';

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: equipment200 };
const STORES_OK: StubResponse = { ok: true, data: stores200 };

let seen: RecordedRequest[] = [];
let lastSearch = '';

function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher/equipment'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <EquipmentPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

/** Маршруты страницы: список оборудования + справочник магазинов. */
function eqRoutes(options: {
  equipment?: StubResponse | StubResponse[];
  mutation?: PageRoute;
}): PageRoute[] {
  const equipment = options.equipment ?? LIST_OK;
  const routes: PageRoute[] = [
    { method: 'get', url: '/api/equipment*', responses: Array.isArray(equipment) ? equipment : [equipment] },
    { method: 'get', url: '/api/stores*', responses: [STORES_OK] },
  ];
  if (options.mutation) {
    routes.push(options.mutation);
  }
  return routes;
}

function equipmentCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/equipment');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return equipmentCalls('get');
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

describe('EquipmentPage: рендер по фикстуре W3-2', () => {
  it('рендерит код, название, тип-тег, магазин, серийник, гарантию и статус; стартовый запрос — page=0&size=20', async () => {
    installPageAdapter(eqRoutes({}), seen);

    renderPage();

    expect(await screen.findByText('ALFA-001-RF-01')).toBeInTheDocument();
    expect(screen.getAllByText('Морозильный ларь').length).toBeGreaterThan(0);
    expect(screen.getByText('SN-ALFA001-RF01')).toBeInTheDocument();
    // тип-тег и статус
    expect(screen.getAllByText('Холодильное').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Эксплуатируется').length).toBeGreaterThan(0);
    // магазин резолвится по справочнику (id → имя)
    expect(screen.getAllByText('Альфа Ритейл — Химки').length).toBeGreaterThan(0);
    // гарантия истекла (первая позиция — 15.03.2026) → дата + метка
    expect(screen.getAllByText('15.03.2026').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Гарантия истекла').length).toBeGreaterThan(0);
    expect(screen.getByText('Всего единиц оборудования: 32')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Оборудование не найдено»', async () => {
    installPageAdapter(eqRoutes({ equipment: { ok: true, data: EMPTY_PAGE } }), seen);

    renderPage();

    expect(await screen.findByText('Оборудование не найдено')).toBeInTheDocument();
  });
});

describe('EquipmentPage: фильтры и URL-sync', () => {
  it('выбор магазина — запрос storeId, страница сбрасывается, фильтр в URL', async () => {
    installPageAdapter(eqRoutes({}), seen);

    renderPage();
    await screen.findByText('ALFA-001-RF-01');

    await selectOption(0, 'Альфа Ритейл — Химки');

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ storeId: ALPHA_STORE_ID, page: 0, size: 20 });
    });
    expect(lastSearch).toBe(`?storeId=${ALPHA_STORE_ID}`);
  });

  it('выбор статуса «Архив» — запрос status=ARCHIVED, фильтр в URL', async () => {
    installPageAdapter(eqRoutes({}), seen);

    renderPage();
    await screen.findByText('ALFA-001-RF-01');

    await selectOption(1, 'Архив');

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ status: 'ARCHIVED', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?status=ARCHIVED');
  });

  it('поиск по Enter — q в запросе и URL, страница сбрасывается', async () => {
    installPageAdapter(eqRoutes({}), seen);

    renderPage();
    await screen.findByText('ALFA-001-RF-01');

    const search = screen.getByPlaceholderText('Код, название, серийник или QR');
    fireEvent.change(search, { target: { value: 'lar' } });
    fireEvent.keyDown(search, { key: 'Enter', code: 'Enter' });

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ q: 'lar', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?q=lar');
  });

  it('deep-link с фильтрами — состояние применено при старте', async () => {
    installPageAdapter(eqRoutes({}), seen);

    renderPage(`/dispatcher/equipment?storeId=${ALPHA_STORE_ID}&status=ACTIVE&q=lar`);

    await screen.findByText('ALFA-001-RF-01');
    expect(listCalls()[0].params).toEqual({
      storeId: ALPHA_STORE_ID,
      status: 'ACTIVE',
      q: 'lar',
      page: 0,
      size: 20,
    });
    expect(screen.getByPlaceholderText('Код, название, серийник или QR')).toHaveValue('lar');
  });

  it('мусор в deep-link игнорируется — дефолтный запрос', async () => {
    installPageAdapter(eqRoutes({}), seen);

    renderPage('/dispatcher/equipment?storeId=garbage&status=GARBAGE&page=abc&size=999');

    await screen.findByText('ALFA-001-RF-01');
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });
});

describe('EquipmentPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(eqRoutes({}), seen);

    renderPage('/dispatcher/equipment?size=2');

    expect(await screen.findByText('Всего единиц оборудования: 32')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('EquipmentPage: создание оборудования', () => {
  it('пустой сабмит — валидация обязательных полей (магазин/код/название/тип), POST нет', async () => {
    installPageAdapter(eqRoutes({ mutation: { method: 'post', url: '/api/equipment', responses: [LIST_OK] } }), seen);

    renderPage();
    await screen.findByText('ALFA-001-RF-01');

    fireEvent.click(screen.getByRole('button', { name: '+ Оборудование' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Магазин обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Код обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Название обязательно')).toBeInTheDocument();
    expect(await within(dialog).findByText('Тип обязателен')).toBeInTheDocument();
    expect(equipmentCalls('post')).toHaveLength(0);
  });

  it('тип — 5 опций enum (kind)', async () => {
    installPageAdapter(eqRoutes({ mutation: { method: 'post', url: '/api/equipment', responses: [LIST_OK] } }), seen);

    renderPage();
    await screen.findByText('ALFA-001-RF-01');
    fireEvent.click(screen.getByRole('button', { name: '+ Оборудование' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    const options = await screen.findAllByRole('option');
    expect(options).toHaveLength(5);
    expect(options.map((option) => option.textContent)).toEqual(
      expect.arrayContaining(['Холодильное', 'Климатическое', 'Электрооборудование', 'Безопасность', 'Прочее']),
    );
  });

  it('успех — POST с телом контракта (обязательные поля), тост, список перечитан', async () => {
    const created = {
      id: '40000000-0000-0000-0000-0000000000ff',
      storeId: ALPHA_STORE_ID,
      code: 'ALFA-001-RF-99',
      name: 'Новое оборудование',
      kind: 'REFRIGERATION',
      status: 'ACTIVE',
    };
    installPageAdapter(
      eqRoutes({
        mutation: { method: 'post', url: '/api/equipment', responses: [{ ok: true, data: created }] },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01');
    fireEvent.click(screen.getByRole('button', { name: '+ Оборудование' }));
    const dialog = await screen.findByRole('dialog');
    // магазин
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл — Химки' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01'), {
      target: { value: 'ALFA-001-RF-99' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Морозильный ларь'), {
      target: { value: 'Новое оборудование' },
    });
    // тип
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Холодильное' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(equipmentCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(equipmentCalls('post')[0].data))).toEqual({
      storeId: ALPHA_STORE_ID,
      code: 'ALFA-001-RF-99',
      name: 'Новое оборудование',
      kind: 'REFRIGERATION',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Оборудование создано'));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 409-фикстура (дубликат кода) — тост problem+json, форма открыта', async () => {
    installPageAdapter(
      eqRoutes({
        mutation: {
          method: 'post',
          url: '/api/equipment',
          responses: [{ ok: false, status: 409, body: equipment409 }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01');
    fireEvent.click(screen.getByRole('button', { name: '+ Оборудование' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл — Химки' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01'), {
      target: { value: 'ALFA-001-RF-01' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Морозильный ларь'), {
      target: { value: 'Дубль' },
    });
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Холодильное' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(equipmentCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('Оборудование с кодом');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('живая 400-фикстура — инлайн-ошибки полей (errors[])', async () => {
    installPageAdapter(
      eqRoutes({
        mutation: {
          method: 'post',
          url: '/api/equipment',
          responses: [{ ok: false, status: 400, body: equipment400 }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01');
    fireEvent.click(screen.getByRole('button', { name: '+ Оборудование' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл — Химки' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01'), {
      target: { value: 'X' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Морозильный ларь'), {
      target: { value: 'X' },
    });
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Холодильное' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(equipmentCalls('post')).toHaveLength(1));
    await waitFor(() => expect(screen.getAllByText('must not be blank')).toHaveLength(2));
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

describe('EquipmentPage: редактирование и архивация', () => {
  it('«Изменить» — форма предзаполнена (вкл. даты), PATCH с полным телом, список перечитан', async () => {
    installPageAdapter(
      eqRoutes({
        mutation: {
          method: 'patch',
          url: `/api/equipment/${FIRST_ID}`,
          responses: [
            {
              ok: true,
              data: { ...equipment200.content[0], name: 'Морозильный ларь (2)' },
            },
          ],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01');
    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByPlaceholderText('Например: ALFA-001-RF-01')).toHaveValue('ALFA-001-RF-01');
    expect(within(dialog).getByPlaceholderText('Например: Морозильный ларь')).toHaveValue('Морозильный ларь');
    // магазин и тип предзаполнены (id → имя/подпись)
    expect(within(dialog).getByText('Альфа Ритейл — Химки')).toBeInTheDocument();
    expect(within(dialog).getByText('Холодильное')).toBeInTheDocument();

    fireEvent.change(within(dialog).getByPlaceholderText('Например: Морозильный ларь'), {
      target: { value: 'Морозильный ларь (2)' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(equipmentCalls('patch')).toHaveLength(1));
    expect(JSON.parse(String(equipmentCalls('patch')[0].data))).toEqual({
      storeId: ALPHA_STORE_ID,
      code: 'ALFA-001-RF-01',
      name: 'Морозильный ларь (2)',
      kind: 'REFRIGERATION',
      model: 'Polair МШ-150',
      serialNumber: 'SN-ALFA001-RF01',
      qrCode: 'QR-ALFA-001-RF-01',
      installedAt: '2024-03-15',
      warrantyUntil: '2026-03-15',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Оборудование изменено'));
    expect(listCalls()).toHaveLength(2);
  });

  it('архивация — предупреждение о каскаде на датчики, POST archive, тост, статус «Архив» после перечитывания', async () => {
    const archivedPage = {
      ...equipment200,
      content: equipment200.content.map((item) =>
        item.id === FIRST_ID ? { ...item, status: 'ARCHIVED' } : item,
      ),
    };
    installPageAdapter(
      eqRoutes({
        equipment: [LIST_OK, { ok: true, data: archivedPage }],
        mutation: {
          method: 'post',
          url: `/api/equipment/${FIRST_ID}/archive`,
          responses: [{ ok: true, data: { ...equipment200.content[0], status: 'ARCHIVED' } }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001-RF-01');
    fireEvent.click(screen.getByRole('button', { name: 'Архивировать оборудование ALFA-001-RF-01' }));
    // предупреждение: датчики НЕ архивируются каскадно (семантика core)
    expect(
      await screen.findByText(/Датчики оборудования не архивируются каскадно/i),
    ).toBeInTheDocument();
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(equipmentCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Оборудование «Морозильный ларь» архивировано'),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(await screen.findByText('Архив')).toBeInTheDocument();
  });
});

// Юнит-тесты страницы «Договоры» (issue W3-6): рендер по живой фикстуре W3-2
// (номер/подрядчик/сеть/срок/status-тег), серверная пагинация, форма (подрядчик*/
// сеть*/номер*/срок с проверкой until > from, зоны multi-select), PATCH полей +
// отдельный PUT набора зон, ЖЦ-гейтинг activate/terminate и ветки 409.
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { message as antdMessage, Modal, notification } from 'antd';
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
import { ContractsPage } from './ContractsPage';
import contracts200 from '../api/fixtures/contracts-200.json';
import contractors200 from '../api/fixtures/contractors-200.json';
import networks200 from '../api/fixtures/networks-200.json';
import zones200 from '../api/fixtures/service-zones-200.json';
import contracts409 from '../api/fixtures/contracts-409-activate-no-zones.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
// Статический Modal.confirm не рендерится в jsdom (как в W2-4) — подменяем и
// проверяем конфиг предупреждения; действие активации без зон не отправляется.
let lastConfirm: Parameters<typeof Modal.confirm>[0] | null = null;
vi.spyOn(Modal, 'confirm').mockImplementation((config) => {
  lastConfirm = config;
  return { destroy: () => undefined, update: () => undefined } as ReturnType<typeof Modal.confirm>;
});
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const FIRST_ID = '61000000-0000-0000-0000-000000000001';
const FIRST_CONTRACTOR_ID = '60000000-0000-0000-0000-000000000001';
const ALPHA_NETWORK_ID = '10000000-0000-0000-0000-000000000001';
const NORTH_ZONE_ID = '20000000-0000-0000-0000-000000000001';

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: contracts200 };
const CONTRACTORS_OK: StubResponse = { ok: true, data: contractors200 };
const NETWORKS_OK: StubResponse = { ok: true, data: networks200 };
const ZONES_OK: StubResponse = { ok: true, data: zones200 };

/** Черновик с зонами и без — для тестов ЖЦ. */
function draftContract(id: string, number: string, zoneIds: string[]) {
  return {
    id,
    contractorId: FIRST_CONTRACTOR_ID,
    networkId: ALPHA_NETWORK_ID,
    number,
    validFrom: '2026-11-01',
    validUntil: '2027-11-01',
    status: 'DRAFT',
    zoneIds,
  };
}
function pageOf(content: unknown[]): StubResponse {
  return { ok: true, data: { content, page: 0, size: 20, totalElements: content.length, totalPages: 1 } };
}

let seen: RecordedRequest[] = [];
let lastSearch = '';

function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher/contracts'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <ContractsPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

function contractRoutes(options: {
  contracts?: StubResponse | StubResponse[];
  mutations?: PageRoute[];
}): PageRoute[] {
  const contracts = options.contracts ?? LIST_OK;
  return [
    {
      method: 'get',
      url: '/api/contracts*',
      responses: Array.isArray(contracts) ? contracts : [contracts],
    },
    { method: 'get', url: '/api/contractors*', responses: [CONTRACTORS_OK] },
    { method: 'get', url: '/api/networks*', responses: [NETWORKS_OK] },
    { method: 'get', url: '/api/service-zones*', responses: [ZONES_OK] },
    ...(options.mutations ?? []),
  ];
}

function contractCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/contracts');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return contractCalls('get');
}

/** Ввести дату в DatePicker по индексу (0 — validFrom, 1 — validUntil). */
function setDate(dialog: HTMLElement, index: number, value: string): void {
  const input = within(dialog).getAllByPlaceholderText('дд.мм.гггг')[index];
  fireEvent.change(input, { target: { value } });
  fireEvent.keyDown(input, { key: 'Enter', code: 'Enter' });
}

beforeEach(() => {
  seen = [];
  lastSearch = '';
  lastConfirm = null;
  vi.clearAllMocks();
});

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('ContractsPage: рендер по фикстуре W3-2', () => {
  it('рендерит номер, подрядчика, сеть, срок и статус; «Активировать» у ACTIVE нет; старт — page=0&size=20', async () => {
    installPageAdapter(contractRoutes({}), seen);

    renderPage();

    expect(await screen.findByText('AL-2026/001')).toBeInTheDocument();
    // подрядчик/сеть резолвятся по справочникам
    expect(screen.getAllByText('ООО «СервисПро»').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Альфа Ритейл').length).toBeGreaterThan(0);
    expect(screen.getByText('16.09.2026 — 11.09.2027')).toBeInTheDocument();
    expect(screen.getAllByText('Активен')).toHaveLength(5);
    // у ACTIVE нет кнопки активации
    expect(screen.queryByRole('button', { name: 'Активировать' })).not.toBeInTheDocument();
    expect(screen.getByText('Всего договоров: 5')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Договоры не найдены»', async () => {
    installPageAdapter(contractRoutes({ contracts: { ok: true, data: EMPTY_PAGE } }), seen);

    renderPage();

    expect(await screen.findByText('Договоры не найдены')).toBeInTheDocument();
  });
});

describe('ContractsPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(contractRoutes({}), seen);

    renderPage('/dispatcher/contracts?size=2');

    expect(await screen.findByText('Всего договоров: 5')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('ContractsPage: создание договора', () => {
  it('пустой сабмит — валидация обязательных полей, POST нет', async () => {
    installPageAdapter(
      contractRoutes({ mutations: [{ method: 'post', url: '/api/contracts', responses: [LIST_OK] }] }),
      seen,
    );

    renderPage();
    await screen.findByText('AL-2026/001');
    fireEvent.click(screen.getByRole('button', { name: '+ Договор' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Подрядчик обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Сеть обязательна')).toBeInTheDocument();
    expect(await within(dialog).findByText('Номер обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Дата начала обязательна')).toBeInTheDocument();
    expect(await within(dialog).findByText('Дата окончания обязательна')).toBeInTheDocument();
    expect(contractCalls('post')).toHaveLength(0);
  });

  it('окончание не позже начала — «Окончание должно быть позже начала», POST нет', async () => {
    installPageAdapter(
      contractRoutes({ mutations: [{ method: 'post', url: '/api/contracts', responses: [LIST_OK] }] }),
      seen,
    );

    renderPage();
    await screen.findByText('AL-2026/001');
    fireEvent.click(screen.getByRole('button', { name: '+ Договор' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'ООО «СервисПро»' }));
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: AL-2026/001'), {
      target: { value: 'AL-2026/077' },
    });
    setDate(dialog, 0, '2027-01-01');
    setDate(dialog, 1, '2026-01-01');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Окончание должно быть позже начала')).toBeInTheDocument();
    expect(contractCalls('post')).toHaveLength(0);
  });

  it('успех — POST с телом контракта (даты + зоны), тост, список перечитан', async () => {
    const created = draftContract('61000000-0000-0000-0000-0000000000ff', 'AL-2026/099', [NORTH_ZONE_ID]);
    installPageAdapter(
      contractRoutes({
        mutations: [{ method: 'post', url: '/api/contracts', responses: [{ ok: true, data: created }] }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('AL-2026/001');
    fireEvent.click(screen.getByRole('button', { name: '+ Договор' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'ООО «СервисПро»' }));
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: AL-2026/001'), {
      target: { value: 'AL-2026/099' },
    });
    setDate(dialog, 0, '2026-11-01');
    setDate(dialog, 1, '2027-11-01');
    // зона (multi-select)
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[2]);
    fireEvent.click(await screen.findByRole('option', { name: 'Север' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(contractCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(contractCalls('post')[0].data))).toEqual({
      contractorId: FIRST_CONTRACTOR_ID,
      networkId: ALPHA_NETWORK_ID,
      number: 'AL-2026/099',
      validFrom: '2026-11-01',
      validUntil: '2027-11-01',
      zoneIds: [NORTH_ZONE_ID],
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Договор создан'));
    expect(listCalls()).toHaveLength(2);
  });
});

describe('ContractsPage: редактирование (PATCH полей + PUT зон)', () => {
  it('«Изменить» — форма предзаполнена (не-DRAFT: подрядчик/сеть заблокированы), PATCH + PUT, список перечитан', async () => {
    installPageAdapter(
      contractRoutes({
        mutations: [
          {
            method: 'patch',
            url: `/api/contracts/${FIRST_ID}`,
            responses: [{ ok: true, data: { ...contracts200.content[0], number: 'AL-2026/001-A' } }],
          },
          {
            method: 'put',
            url: `/api/contracts/${FIRST_ID}/zones`,
            responses: [{ ok: true, data: { ...contracts200.content[0], number: 'AL-2026/001-A' } }],
          },
        ],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('AL-2026/001');
    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByPlaceholderText('Например: AL-2026/001')).toHaveValue('AL-2026/001');
    // подрядчик/сеть предзаполнены и заблокированы (статус ACTIVE)
    expect(within(dialog).getByText('ООО «СервисПро»')).toBeInTheDocument();

    fireEvent.change(within(dialog).getByPlaceholderText('Например: AL-2026/001'), {
      target: { value: 'AL-2026/001-A' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    // PATCH скалярных полей
    await waitFor(() => expect(contractCalls('patch')).toHaveLength(1));
    expect(contractCalls('patch')[0].url).toBe(`/api/contracts/${FIRST_ID}`);
    expect(JSON.parse(String(contractCalls('patch')[0].data))).toEqual({
      contractorId: FIRST_CONTRACTOR_ID,
      networkId: ALPHA_NETWORK_ID,
      number: 'AL-2026/001-A',
      validFrom: '2026-09-16',
      validUntil: '2027-09-11',
    });
    // отдельный PUT набора зон
    await waitFor(() => expect(contractCalls('put')).toHaveLength(1));
    expect(contractCalls('put')[0].url).toBe(`/api/contracts/${FIRST_ID}/zones`);
    expect(JSON.parse(String(contractCalls('put')[0].data))).toEqual({ zoneIds: contracts200.content[0].zoneIds });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Договор изменён'));
    expect(listCalls()).toHaveLength(2);
  });
});

describe('ContractsPage: ЖЦ (activate / terminate)', () => {
  it('активация DRAFT без зон — предупреждение до отправки, POST нет', async () => {
    const draft = draftContract('61000000-0000-0000-0000-0000000000d1', 'DRAFT-NO-ZONES', []);
    installPageAdapter(contractRoutes({ contracts: pageOf([draft]) }), seen);

    renderPage();
    await screen.findByText('DRAFT-NO-ZONES');

    fireEvent.click(screen.getByRole('button', { name: 'Активировать' }));

    // предупреждение до отправки (Modal.confirm подменён): текст проверяем в конфиге
    expect(lastConfirm).not.toBeNull();
    expect(String(lastConfirm?.title)).toContain('Активация невозможна');
    expect(String(lastConfirm?.content)).toContain('не назначены зоны');
    expect(contractCalls('post')).toHaveLength(0);
  });

  it('активация DRAFT с зонами — POST activate, тост, список перечитан', async () => {
    const draft = draftContract('61000000-0000-0000-0000-0000000000d2', 'DRAFT-ZONES', [NORTH_ZONE_ID]);
    const activated = { ...draft, status: 'ACTIVE' };
    installPageAdapter(
      contractRoutes({
        contracts: [pageOf([draft]), pageOf([activated])],
        mutations: [
          {
            method: 'post',
            url: `/api/contracts/${draft.id}/activate`,
            responses: [{ ok: true, data: activated }],
          },
        ],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('DRAFT-ZONES');
    fireEvent.click(screen.getByRole('button', { name: 'Активировать' }));

    await waitFor(() => expect(contractCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Договор «DRAFT-ZONES» активирован'),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
  });

  it('живая 409-фикстура активации — тост problem+json', async () => {
    const draft = draftContract('61000000-0000-0000-0000-000000000d3', 'DRAFT-409', [NORTH_ZONE_ID]);
    installPageAdapter(
      contractRoutes({
        contracts: pageOf([draft]),
        mutations: [
          {
            method: 'post',
            url: `/api/contracts/${draft.id}/activate`,
            responses: [{ ok: false, status: 409, body: contracts409 }],
          },
        ],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('DRAFT-409');
    fireEvent.click(screen.getByRole('button', { name: 'Активировать' }));

    await waitFor(() => expect(contractCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('хотя бы одну зону');
  });

  it('расторжение ACTIVE — Popconfirm, POST terminate, тост', async () => {
    installPageAdapter(
      contractRoutes({
        mutations: [
          {
            method: 'post',
            url: `/api/contracts/${FIRST_ID}/terminate`,
            responses: [{ ok: true, data: { ...contracts200.content[0], status: 'TERMINATED' } }],
          },
        ],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('AL-2026/001');
    fireEvent.click(screen.getByRole('button', { name: 'Расторгнуть договор AL-2026/001' }));
    expect(await screen.findByText(`Расторгнуть договор «AL-2026/001»`)).toBeInTheDocument();
    fireEvent.click(await screen.findByRole('button', { name: 'Расторгнуть' }));

    await waitFor(() => expect(contractCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Договор «AL-2026/001» расторгнут'),
    );
  });
});

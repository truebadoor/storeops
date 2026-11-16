// Юнит-тесты страницы «Магазины» (issue W3-4): рендер строк по живой фикстуре W3-2
// (код/название/сеть/зона/адрес/статус), независимые фильтры networkId/zoneId/status/q
// и URL-sync, серверная пагинация 20/50, создание/редактирование (Modal+Form: сеть*,
// код* ≤32, имя*, зона?, адрес, координаты, таймзона), архивация через Popconfirm с
// предупреждением о каскаде на оборудование и скоуп NETWORK_MANAGER (одна сеть в
// селекте, честный пустой список при пересечении скоупа и фильтра — прецедент #80).
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { message as antdMessage, notification } from 'antd';
import { MemoryRouter, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import type { CurrentUserView } from '../api';
import { AuthContext, type AuthContextValue } from '../app/authContext';
import {
  callsTo,
  installPageAdapter,
  type PageRoute,
  type RecordedRequest,
  type StubResponse,
} from '../test/pageAdapter';
import { StoresPage } from './StoresPage';
import stores200 from '../api/fixtures/stores-200.json';
import networks200 from '../api/fixtures/networks-200.json';
import zones200 from '../api/fixtures/service-zones-200.json';
import stores400 from '../api/fixtures/stores-400-validation.json';
import stores403 from '../api/fixtures/stores-403-forbidden.json';
import stores409 from '../api/fixtures/stores-409-duplicate-code.json';

// Статические тосты AntD в тестах не рендерятся — проверяется сам факт вызова.
vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const ALPHA_ID = '10000000-0000-0000-0000-000000000001';
const BETA_ID = '10000000-0000-0000-0000-000000000002';
const NORTH_ID = '20000000-0000-0000-0000-000000000001';
const ALFA_001_ID = '30000000-0000-0000-0000-000000000001';

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: stores200 };
const NETWORKS_OK: StubResponse = { ok: true, data: networks200 };
const ZONES_OK: StubResponse = { ok: true, data: zones200 };
const NETWORKS_ALPHA_ONLY: StubResponse = {
  ok: true,
  data: { ...networks200, content: [networks200.content[0]], totalElements: 1, totalPages: 1 },
};

const ADMIN: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000001',
  username: 'admin',
  fullName: 'Администратор',
  roles: ['ADMIN'],
  networkId: null,
  storeId: null,
  contractorId: null,
};
const MANAGER_ALPHA: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000004',
  username: 'manager-alpha',
  fullName: 'Марина Орлова',
  roles: ['NETWORK_MANAGER'],
  networkId: ALPHA_ID,
  storeId: null,
  contractorId: null,
};
const DISPATCHER: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000002',
  username: 'dispatcher',
  fullName: 'Диспетчер',
  roles: ['DISPATCHER'],
  networkId: null,
  storeId: null,
  contractorId: null,
};

let seen: RecordedRequest[] = [];
let lastSearch = '';

/** Зонд адреса: URL-sync проверяется по query текущего location. */
function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function authValue(user: CurrentUserView): AuthContextValue {
  return {
    status: 'authenticated',
    user,
    login: () => Promise.resolve(),
    logout: () => undefined,
  };
}

function renderPage(initialEntry = '/dispatcher/stores', user: CurrentUserView = ADMIN): void {
  render(
    <AuthContext.Provider value={authValue(user)}>
      <MemoryRouter initialEntries={[initialEntry]}>
        <StoresPage />
        <LocationProbe />
      </MemoryRouter>
    </AuthContext.Provider>,
  );
}

/** Маршруты страницы: список магазинов + справочники сетей/зон для селектов. */
function pageRoutes(options: {
  stores?: StubResponse | StubResponse[];
  networks?: StubResponse;
  zones?: StubResponse;
  mutation?: PageRoute;
}): PageRoute[] {
  const stores = options.stores ?? LIST_OK;
  const routes: PageRoute[] = [
    {
      method: 'get',
      url: '/api/stores*',
      responses: Array.isArray(stores) ? stores : [stores],
    },
    { method: 'get', url: '/api/networks*', responses: [options.networks ?? NETWORKS_OK] },
    { method: 'get', url: '/api/service-zones*', responses: [options.zones ?? ZONES_OK] },
  ];
  if (options.mutation) {
    routes.push(options.mutation);
  }
  return routes;
}

function storeCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/stores');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return storeCalls('get');
}

/** Открыть селект фильтра (по индексу в строке фильтров) и выбрать опцию. */
async function selectOption(comboboxIndex: number, optionName: string): Promise<void> {
  fireEvent.mouseDown(screen.getAllByRole('combobox')[comboboxIndex]);
  fireEvent.click(await screen.findByRole('option', { name: optionName }));
}

/** Заполнить форму создания: сеть (селект) + код + имя; опциональные не трогаем. */
async function fillCreateForm(
  dialog: HTMLElement,
  networkName: string,
  code: string,
  name: string,
): Promise<void> {
  fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
  fireEvent.click(await screen.findByRole('option', { name: networkName }));
  fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-005'), {
    target: { value: code },
  });
  fireEvent.change(within(dialog).getByPlaceholderText('Например: Альфа Ритейл — Пушкино'), {
    target: { value: name },
  });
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

describe('StoresPage: рендер по фикстуре W3-2', () => {
  it('рендерит код, название, сеть, зону, адрес и статус; стартовый запрос — page=0&size=20 без сети', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage();

    expect(await screen.findByText('ALFA-001')).toBeInTheDocument();
    expect(screen.getByText('Альфа Ритейл — Химки')).toBeInTheDocument();
    expect(screen.getByText('г. Химки, ул. Молодёжная, 12')).toBeInTheDocument();
    // сеть/зона — по справочникам (id → имя)
    expect(screen.getAllByText('Альфа Ритейл')).toHaveLength(4);
    expect(screen.getAllByText('Север')).toHaveLength(4);
    // все 12 сид-магазинов активны
    expect(screen.getAllByText('Активна')).toHaveLength(12);
    expect(screen.getByText('Всего магазинов: 12')).toBeInTheDocument();
    // ADMIN — без скоупа: сеть в запросе не форсируется
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Магазины не найдены»', async () => {
    installPageAdapter(
      pageRoutes({ stores: { ok: true, data: EMPTY_PAGE } }),
      seen,
    );

    renderPage();

    expect(await screen.findByText('Магазины не найдены')).toBeInTheDocument();
  });
});

describe('StoresPage: фильтры и URL-sync', () => {
  it('выбор сети — запрос networkId, страница сбрасывается, фильтр в URL', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage();
    await screen.findByText('ALFA-001');

    await selectOption(0, 'Альфа Ритейл');

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ networkId: ALPHA_ID, page: 0, size: 20 });
    });
    expect(lastSearch).toBe(`?networkId=${ALPHA_ID}`);
  });

  it('выбор зоны — запрос zoneId, фильтр в URL', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage();
    await screen.findByText('ALFA-001');

    await selectOption(1, 'Север');

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ zoneId: NORTH_ID, page: 0, size: 20 });
    });
    expect(lastSearch).toBe(`?zoneId=${NORTH_ID}`);
  });

  it('выбор статуса «Архив» — запрос status=ARCHIVED, фильтр в URL', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage();
    await screen.findByText('ALFA-001');

    await selectOption(2, 'Архив');

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ status: 'ARCHIVED', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?status=ARCHIVED');
  });

  it('поиск по Enter — q в запросе и URL, страница сбрасывается', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage();
    await screen.findByText('ALFA-001');

    const search = screen.getByPlaceholderText('Код, название или адрес');
    fireEvent.change(search, { target: { value: 'beta' } });
    fireEvent.keyDown(search, { key: 'Enter', code: 'Enter' });

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ q: 'beta', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?q=beta');
  });

  it('deep-link со всеми фильтрами — состояние применено при старте', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage(
      `/dispatcher/stores?networkId=${ALPHA_ID}&zoneId=${NORTH_ID}&status=ARCHIVED&q=beta`,
    );

    await screen.findByText('ALFA-001');
    expect(listCalls()[0].params).toEqual({
      networkId: ALPHA_ID,
      zoneId: NORTH_ID,
      status: 'ARCHIVED',
      q: 'beta',
      page: 0,
      size: 20,
    });
    // контролы отражают состояние из URL
    expect(screen.getByPlaceholderText('Код, название или адрес')).toHaveValue('beta');
    expect(screen.getByText('Архив')).toBeInTheDocument();
  });

  it('мусор в deep-link игнорируется — дефолтный запрос', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage(
      `/dispatcher/stores?networkId=garbage&zoneId=42&status=GARBAGE&page=abc&size=999`,
    );

    await screen.findByText('ALFA-001');
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });
});

describe('StoresPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage('/dispatcher/stores?size=2');

    expect(await screen.findByText('Всего магазинов: 12')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('StoresPage: создание магазина', () => {
  it('пустой сабмит — валидация обязательных полей (сеть/код/имя), POST нет', async () => {
    installPageAdapter(pageRoutes({ mutation: { method: 'post', url: '/api/stores', responses: [LIST_OK] } }), seen);

    renderPage();
    await screen.findByText('ALFA-001');

    fireEvent.click(screen.getByRole('button', { name: '+ Магазин' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Новый магазин')).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Сеть обязательна')).toBeInTheDocument();
    expect(await within(dialog).findByText('Код обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Название обязательно')).toBeInTheDocument();
    expect(storeCalls('post')).toHaveLength(0);
  });

  it('код длиннее 32 символов — клиентская валидация, POST нет', async () => {
    installPageAdapter(
      pageRoutes({ mutation: { method: 'post', url: '/api/stores', responses: [LIST_OK] } }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001');

    fireEvent.click(screen.getByRole('button', { name: '+ Магазин' }));
    const dialog = await screen.findByRole('dialog');
    await fillCreateForm(dialog, 'Альфа Ритейл', 'X'.repeat(33), 'Длинный код');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Код — не больше 32 символов')).toBeInTheDocument();
    expect(storeCalls('post')).toHaveLength(0);
  });

  it('успех — POST с телом контракта (таймзона по умолчанию), тост, список перечитан', async () => {
    const created = {
      id: '30000000-0000-0000-0000-000000000099',
      networkId: ALPHA_ID,
      code: 'ALFA-099',
      name: 'Альфа Ритейл — Пушкино',
      timezone: 'Europe/Moscow',
      status: 'ACTIVE',
    };
    installPageAdapter(
      pageRoutes({
        mutation: { method: 'post', url: '/api/stores', responses: [{ ok: true, data: created }] },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001');

    fireEvent.click(screen.getByRole('button', { name: '+ Магазин' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ALFA-005'), {
      target: { value: 'ALFA-099' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Альфа Ритейл — Пушкино'), {
      target: { value: 'Альфа Ритейл — Пушкино' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(storeCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(storeCalls('post')[0].data))).toEqual({
      networkId: ALPHA_ID,
      code: 'ALFA-099',
      name: 'Альфа Ритейл — Пушкино',
      timezone: 'Europe/Moscow',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Магазин создан'));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(listCalls()).toHaveLength(2);
  });
});

describe('StoresPage: ветки ошибок создания (problem+json)', () => {
  it('живая 400-фикстура — инлайн-ошибки полей (errors[]), тоста нет, форма открыта', async () => {
    installPageAdapter(
      pageRoutes({
        mutation: {
          method: 'post',
          url: '/api/stores',
          responses: [{ ok: false, status: 400, body: stores400 }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001');

    fireEvent.click(screen.getByRole('button', { name: '+ Магазин' }));
    const dialog = await screen.findByRole('dialog');
    await fillCreateForm(dialog, 'Альфа Ритейл', 'ALFA-077', 'Пушкино');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(storeCalls('post')).toHaveLength(1));
    // code/name → «must not be blank», networkId → «must not be null» из errors[]
    await waitFor(() => expect(screen.getAllByText('must not be blank')).toHaveLength(2));
    expect(screen.getByText('must not be null')).toBeInTheDocument();
    expect(notification.error).not.toHaveBeenCalled();
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('живая 409-фикстура (дубликат кода) — тост problem+json, форма открыта', async () => {
    installPageAdapter(
      pageRoutes({
        mutation: {
          method: 'post',
          url: '/api/stores',
          responses: [{ ok: false, status: 409, body: stores409 }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001');

    fireEvent.click(screen.getByRole('button', { name: '+ Магазин' }));
    const dialog = await screen.findByRole('dialog');
    await fillCreateForm(dialog, 'Альфа Ритейл', 'ALFA-001', 'Дубль');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(storeCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain("Магазин с кодом 'ALFA-001' уже существует");
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('живая 403-фикстура (нет роли) — тост problem+json, форма открыта (кнопки не гейтятся)', async () => {
    installPageAdapter(
      pageRoutes({
        mutation: {
          method: 'post',
          url: '/api/stores',
          responses: [{ ok: false, status: 403, body: stores403 }],
        },
      }),
      seen,
    );

    renderPage('/dispatcher/stores', DISPATCHER);
    await screen.findByText('ALFA-001');

    fireEvent.click(screen.getByRole('button', { name: '+ Магазин' }));
    const dialog = await screen.findByRole('dialog');
    await fillCreateForm(dialog, 'Альфа Ритейл', 'ALFA-050', 'Новый');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(storeCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain(
      'Требуется одна из ролей: ADMIN, NETWORK_MANAGER',
    );
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

describe('StoresPage: редактирование и архивация', () => {
  it('«Изменить» — форма предзаполнена (сеть/зона/код/имя), PATCH с полным телом, список перечитан', async () => {
    installPageAdapter(
      pageRoutes({
        mutation: {
          method: 'patch',
          url: `/api/stores/${ALFA_001_ID}`,
          responses: [
            {
              ok: true,
              data: { ...stores200.content[0], name: 'Альфа Ритейл — Химки (Центральный)' },
            },
          ],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001');

    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Изменить магазин')).toBeInTheDocument();
    // селекты предзаполнены сетью и зоной магазина (id → имя из справочников)
    expect(within(dialog).getByText('Альфа Ритейл')).toBeInTheDocument();
    expect(within(dialog).getByText('Север')).toBeInTheDocument();
    expect(within(dialog).getByPlaceholderText('Например: ALFA-005')).toHaveValue('ALFA-001');
    expect(within(dialog).getByPlaceholderText('Например: Альфа Ритейл — Пушкино')).toHaveValue(
      'Альфа Ритейл — Химки',
    );

    fireEvent.change(within(dialog).getByPlaceholderText('Например: Альфа Ритейл — Пушкино'), {
      target: { value: 'Альфа Ритейл — Химки (Центральный)' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(storeCalls('patch')).toHaveLength(1));
    expect(storeCalls('patch')[0].url).toBe(`/api/stores/${ALFA_001_ID}`);
    expect(JSON.parse(String(storeCalls('patch')[0].data))).toEqual({
      networkId: ALPHA_ID,
      serviceZoneId: NORTH_ID,
      code: 'ALFA-001',
      name: 'Альфа Ритейл — Химки (Центральный)',
      address: 'г. Химки, ул. Молодёжная, 12',
      latitude: 55.897,
      longitude: 37.429,
      timezone: 'Europe/Moscow',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Магазин изменён'));
    expect(listCalls()).toHaveLength(2);
  });

  it('архивация — предупреждение о каскаде, POST archive, тост, строка с тегом «Архив» после перечитывания', async () => {
    const archivedPage = {
      ...stores200,
      content: stores200.content.map((store) =>
        store.id === ALFA_001_ID ? { ...store, status: 'ARCHIVED' } : store,
      ),
    };
    installPageAdapter(
      pageRoutes({
        stores: [LIST_OK, { ok: true, data: archivedPage }],
        mutation: {
          method: 'post',
          url: `/api/stores/${ALFA_001_ID}/archive`,
          responses: [{ ok: true, data: { ...stores200.content[0], status: 'ARCHIVED' } }],
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ALFA-001');

    fireEvent.click(screen.getByRole('button', { name: 'Архивировать магазин ALFA-001' }));
    // Popconfirm явно предупреждает о каскаде на оборудование
    expect(
      await screen.findByText(/Активное оборудование магазина будет заархивировано каскадно/i),
    ).toBeInTheDocument();
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(storeCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith(
        'Магазин «Альфа Ритейл — Химки» архивирован',
      ),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(await screen.findByText('Архив')).toBeInTheDocument();
  });
});

describe('StoresPage: скоуп NETWORK_MANAGER', () => {
  it('менеджер сети: в селекте одна сеть, список уходит с networkId своей сети', async () => {
    installPageAdapter(pageRoutes({ networks: NETWORKS_ALPHA_ONLY }), seen);

    renderPage('/dispatcher/stores', MANAGER_ALPHA);

    expect(await screen.findByText('ALFA-001')).toBeInTheDocument();
    // без фильтра в URL запрос уже несёт скоуп сети
    expect(listCalls()[0].params).toEqual({ networkId: ALPHA_ID, page: 0, size: 20 });
    // в селекте сетей — одна опция (своя сеть)
    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]);
    expect(await screen.findByRole('option', { name: 'Альфа Ритейл' })).toBeInTheDocument();
    expect(screen.getAllByRole('option')).toHaveLength(1);
  });

  it('пересечение скоупа и фильтра (чужой networkId в URL) — честный пустой список, не подмена', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage(`/dispatcher/stores?networkId=${BETA_ID}`, MANAGER_ALPHA);

    // запрос ушёл со скоупом (Alpha), а не с чужой сетью
    await waitFor(() =>
      expect(listCalls()[0]?.params).toEqual({ networkId: ALPHA_ID, page: 0, size: 20 }),
    );
    // но данные не подменяются: список пуст, строк нет
    expect(await screen.findByText('Магазины не найдены')).toBeInTheDocument();
    expect(screen.queryByText('ALFA-001')).not.toBeInTheDocument();
  });
});

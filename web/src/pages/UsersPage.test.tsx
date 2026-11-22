// Юнит-тесты страницы «Пользователи» кабинета /admin (issue W8-2): рендер по живой
// фикстуре W8-1 (сид-пользователи, скоуп-названия по словарям), фильтры role/isActive
// с URL-sync, пагинация, форма создания/правки (инварианты ролей, пароль «не менять»),
// блокировка/разблокировка (PATCH isActive), своя строка без кнопки блокировки,
// 409 дубликата — тост problem+json.
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { message as antdMessage, notification } from 'antd';
import { MemoryRouter, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { CurrentUserView, UserView } from '../api';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import {
  callsTo,
  installPageAdapter,
  type PageRoute,
  type RecordedRequest,
  type StubResponse,
} from '../test/pageAdapter';
import { AuthContext, type AuthContextValue } from '../app/authContext';
import { UsersPage } from './UsersPage';
import users200 from '../api/fixtures/users-200.json';
import duplicate409 from '../api/fixtures/users-409-duplicate.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const ADMIN = users200.content.find((u) => u.username === 'admin') as UserView;
const TECH = users200.content.find((u) => u.username === 'tech-servis-1') as UserView;
const MANAGER = users200.content.find((u) => u.username === 'manager-alpha') as UserView;
const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: users200 };

// Словари скоупов: записи, встречающиеся в сид-фикстуре (названия — в колонке «Скоуп»).
const NETWORKS_PAGE = {
  content: [
    { id: '10000000-0000-0000-0000-000000000001', code: 'ALFA', name: 'Альфа' },
    { id: '10000000-0000-0000-0000-000000000002', code: 'BETA', name: 'Бета' },
    { id: '10000000-0000-0000-0000-000000000003', code: 'GAMMA', name: 'Гамма' },
  ],
  page: 0,
  size: 100,
  totalElements: 3,
  totalPages: 1,
};
const STORES_PAGE = {
  content: [{ id: '30000000-0000-0000-0000-000000000001', code: 'ALFA-001', name: 'Альфа 001' }],
  page: 0,
  size: 100,
  totalElements: 1,
  totalPages: 1,
};
const CONTRACTORS_PAGE = {
  content: [
    { id: '60000000-0000-0000-0000-000000000001', inn: '7712345678', name: 'СервисПро' },
    { id: '60000000-0000-0000-0000-000000000002', inn: '7712345679', name: 'ТеплоСервис' },
    { id: '60000000-0000-0000-0000-000000000003', inn: '7712345680', name: 'КлиматПлюс' },
  ],
  page: 0,
  size: 100,
  totalElements: 3,
  totalPages: 1,
};

let seen: RecordedRequest[] = [];
let lastSearch = '';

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

function renderPage(initialEntry = '/admin/users', currentUser: CurrentUserView = ADMIN): void {
  render(
    <AuthContext.Provider value={authValue(currentUser)}>
      <MemoryRouter initialEntries={[initialEntry]}>
        <UsersPage />
        <LocationProbe />
      </MemoryRouter>
    </AuthContext.Provider>,
  );
}

function baseRoutes(extra: PageRoute[] = []): PageRoute[] {
  return [
    { method: 'get', url: '/api/users*', responses: [LIST_OK] },
    { method: 'get', url: '/api/networks*', responses: [{ ok: true, data: NETWORKS_PAGE }] },
    { method: 'get', url: '/api/stores*', responses: [{ ok: true, data: STORES_PAGE }] },
    { method: 'get', url: '/api/contractors*', responses: [{ ok: true, data: CONTRACTORS_PAGE }] },
    ...extra,
  ];
}

/** GET-списки пользователей (без словарей). */
function listCalls(): RecordedRequest[] {
  return callsTo(seen, '/api/users').filter((call) => call.method === 'get');
}

/** PATCH /api/users/{id} (блокировка/правка). */
function patchCalls(): RecordedRequest[] {
  return callsTo(seen, '/api/users/').filter((call) => call.method === 'patch');
}

/** POST /api/users (создание). */
function postCalls(): RecordedRequest[] {
  return callsTo(seen, '/api/users').filter((call) => call.method === 'post');
}

/** Строка таблицы пользователя по логину. */
function rowOf(username: string): HTMLElement {
  return screen.getByText(username).closest('tr') as HTMLElement;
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

describe('UsersPage: рендер по фикстуре W8-1', () => {
  it('логин, ФИО, роли (русские теги), скоуп-названия по словарям; старт — page=0&size=20', async () => {
    installPageAdapter(baseRoutes(), seen);

    renderPage();

    expect(await screen.findByText('admin')).toBeInTheDocument();
    expect(screen.getByText('Системный администратор')).toBeInTheDocument();
    // роли — русские теги (техников в сид-карте 4)
    expect(screen.getAllByText('Техник')).toHaveLength(4);
    expect(screen.getByText('Диспетчер')).toBeInTheDocument();
    // скоуп: сеть/магазин/подрядчик по словарям
    expect(screen.getByText('Сеть: Альфа')).toBeInTheDocument(); // manager-alpha
    expect(screen.getByText('Магазин: Альфа 001')).toBeInTheDocument(); // director-alfa-001
    expect(screen.getAllByText('Подрядчик: СервисПро')).toHaveLength(3); // cm-servis + 2 техника СервисПро
    // активность — тег на каждой строке
    expect(screen.getAllByText('Активен')).toHaveLength(users200.content.length);
    expect(screen.getByText('Всего пользователей: 20')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Пользователи не найдены»', async () => {
    installPageAdapter(
      [
        { method: 'get', url: '/api/users*', responses: [{ ok: true, data: EMPTY_PAGE }] },
        { method: 'get', url: '/api/networks*', responses: [{ ok: true, data: NETWORKS_PAGE }] },
        { method: 'get', url: '/api/stores*', responses: [{ ok: true, data: STORES_PAGE }] },
        { method: 'get', url: '/api/contractors*', responses: [{ ok: true, data: CONTRACTORS_PAGE }] },
      ],
      seen,
    );

    renderPage('/admin/users');

    expect(await screen.findByText('Пользователи не найдены')).toBeInTheDocument();
  });
});

describe('UsersPage: фильтры и пагинация (URL-sync)', () => {
  it('deep-link ?role=TECHNICIAN уходит в первый GET; isActive добавляется в URL и GET', async () => {
    installPageAdapter(baseRoutes(), seen);

    renderPage('/admin/users?role=TECHNICIAN');
    expect(await screen.findByText('admin')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ role: 'TECHNICIAN', page: 0, size: 20 });

    // второй фильтр — активность
    fireEvent.mouseDown(screen.getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Заблокирован' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({
        role: 'TECHNICIAN',
        isActive: false,
        page: 0,
        size: 20,
      });
    });
    expect(lastSearch).toBe('?role=TECHNICIAN&isActive=false');
  });

  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(baseRoutes(), seen);

    renderPage('/admin/users?size=2');

    expect(await screen.findByText('admin')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });

  it('«Сбросить» очищает фильтры из URL и перечитывает без них', async () => {
    installPageAdapter(baseRoutes(), seen);

    renderPage('/admin/users?role=TECHNICIAN');
    expect(await screen.findByText('admin')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Сбросить' }));

    await waitFor(() => {
      expect(lastSearch).toBe('');
    });
    expect(listCalls()[1]?.params).toEqual({ page: 0, size: 20 });
  });
});

describe('UsersPage: создание пользователя', () => {
  async function openAndFill(dialog: HTMLElement, username: string): Promise<void> {
    fireEvent.change(within(dialog).getByPlaceholderText('Логин'), { target: { value: username } });
    fireEvent.change(within(dialog).getByPlaceholderText('Пароль (минимум 8 символов)'), {
      target: { value: 'Demo1234!' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Фамилия Имя'), {
      target: { value: 'Новый Техник' },
    });
    // роли — первый combobox формы
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Техник' }));
  }

  it('пустой сабмит — валидация обязательных полей, POST нет', async () => {
    installPageAdapter(baseRoutes(), seen);

    renderPage();
    await screen.findByText('admin');
    fireEvent.click(screen.getByRole('button', { name: '+ Пользователь' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Логин обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Пароль обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('ФИО обязательно')).toBeInTheDocument();
    expect(await within(dialog).findByText('Минимум одна роль')).toBeInTheDocument();
    expect(postCalls()).toHaveLength(0);
  });

  it('техник без подрядчика — инвариант ролей: ошибка поля, POST нет', async () => {
    installPageAdapter(baseRoutes(), seen);

    renderPage();
    await screen.findByText('admin');
    fireEvent.click(screen.getByRole('button', { name: '+ Пользователь' }));
    const dialog = await screen.findByRole('dialog');
    await openAndFill(dialog, 'tech-new');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText(/требует привязки к подрядчику/)).toBeInTheDocument();
    expect(postCalls()).toHaveLength(0);
  });

  it('успех — POST с телом контракта (пароль, роли, скоуп), тост, список перечитан', async () => {
    installPageAdapter(
      baseRoutes([{ method: 'post', url: '/api/users', responses: [{ ok: true, data: TECH }] }]),
      seen,
    );

    renderPage();
    await screen.findByText('admin');
    fireEvent.click(screen.getByRole('button', { name: '+ Пользователь' }));
    const dialog = await screen.findByRole('dialog');
    await openAndFill(dialog, 'tech-new');
    // скоуп «Подрядчик» — четвёртый combobox формы (роли, сеть, магазин, подрядчик)
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[3]);
    fireEvent.click(await screen.findByRole('option', { name: 'СервисПро' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(postCalls()).toHaveLength(1));
    expect(JSON.parse(String(postCalls()[0].data))).toEqual({
      username: 'tech-new',
      password: 'Demo1234!',
      fullName: 'Новый Техник',
      roles: ['TECHNICIAN'],
      contractorId: '60000000-0000-0000-0000-000000000001',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Пользователь создан'));
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 409-фикстура (дубликат username) — тост problem+json, модалка остаётся', async () => {
    installPageAdapter(
      baseRoutes([
        { method: 'post', url: '/api/users', responses: [{ ok: false, status: 409, body: duplicate409 }] },
      ]),
      seen,
    );

    renderPage();
    await screen.findByText('admin');
    fireEvent.click(screen.getByRole('button', { name: '+ Пользователь' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Логин'), { target: { value: 'admin' } });
    fireEvent.change(within(dialog).getByPlaceholderText('Пароль (минимум 8 символов)'), {
      target: { value: 'Demo1234!' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Фамилия Имя'), { target: { value: 'Дубль' } });
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Администратор' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(postCalls()).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('уже существует');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(1); // список не перечитывается
  });
});

describe('UsersPage: редактирование (PATCH аддитивный)', () => {
  function patchRoute(data: unknown): PageRoute[] {
    return [
      { method: 'patch', url: `/api/users/${MANAGER.id}`, responses: [{ ok: true, data }] },
    ];
  }

  it('форма предзаполнена (username заблокирован), PATCH без password — ключ отсутствует', async () => {
    installPageAdapter(baseRoutes(patchRoute({ ...MANAGER, fullName: 'Марина Орлова-П' })), seen);

    renderPage();
    await screen.findByText('manager-alpha');
    fireEvent.click(within(rowOf('manager-alpha')).getByRole('button', { name: 'Изменить' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByPlaceholderText('Логин')).toHaveValue('manager-alpha');
    expect(within(dialog).getByPlaceholderText('Логин')).toBeDisabled();
    expect(within(dialog).getByPlaceholderText('Оставить без изменений')).toHaveValue('');

    fireEvent.change(within(dialog).getByPlaceholderText('Фамилия Имя'), {
      target: { value: 'Марина Орлова-П' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(patchCalls()).toHaveLength(1));
    expect(JSON.parse(String(patchCalls()[0].data))).toEqual({
      fullName: 'Марина Орлова-П',
      email: MANAGER.email,
      phone: MANAGER.phone,
      roles: ['NETWORK_MANAGER'],
      networkId: MANAGER.networkId,
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Пользователь изменён'));
    expect(listCalls()).toHaveLength(2);
  });

  it('введённый пароль уходит в PATCH (сброс пароля)', async () => {
    installPageAdapter(baseRoutes(patchRoute(MANAGER)), seen);

    renderPage();
    await screen.findByText('manager-alpha');
    fireEvent.click(within(rowOf('manager-alpha')).getByRole('button', { name: 'Изменить' }));

    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Оставить без изменений'), {
      target: { value: 'NewPass123' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(patchCalls()).toHaveLength(1));
    expect(JSON.parse(String(patchCalls()[0].data)).password).toBe('NewPass123');
  });
});

describe('UsersPage: блокировка и разблокировка', () => {
  const BLOCKED_PAGE = {
    ...users200,
    content: users200.content.map((u) => (u.id === TECH.id ? { ...u, isActive: false } : u)),
  };

  it('Заблокировать — Popconfirm → PATCH isActive=false, список перечитан (тег «Заблокирован»)', async () => {
    // второй GET списка после мутации отвечает заблокированной страницей
    const routes: PageRoute[] = [
      {
        method: 'get',
        url: '/api/users*',
        responses: [LIST_OK, { ok: true, data: BLOCKED_PAGE }],
      },
      { method: 'get', url: '/api/networks*', responses: [{ ok: true, data: NETWORKS_PAGE }] },
      { method: 'get', url: '/api/stores*', responses: [{ ok: true, data: STORES_PAGE }] },
      { method: 'get', url: '/api/contractors*', responses: [{ ok: true, data: CONTRACTORS_PAGE }] },
      {
        method: 'patch',
        url: `/api/users/${TECH.id}`,
        responses: [{ ok: true, data: { ...TECH, isActive: false } }],
      },
    ];
    installPageAdapter(routes, seen);

    renderPage();
    await screen.findByText('tech-servis-1');
    fireEvent.click(screen.getByRole('button', { name: `Заблокировать ${TECH.username}` }));
    fireEvent.click(await screen.findByRole('button', { name: 'Заблокировать' }));

    await waitFor(() => expect(patchCalls()).toHaveLength(1));
    expect(JSON.parse(String(patchCalls()[0].data))).toEqual({ isActive: false });
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Пользователь «tech-servis-1» заблокирован'),
    );
    await waitFor(() => expect(screen.getByText('Заблокирован')).toBeInTheDocument());
  });

  it('своя строка — кнопки блокировки нет (защита от само-блокировки)', async () => {
    installPageAdapter(baseRoutes(), seen);

    renderPage('/admin/users', ADMIN);

    expect(await screen.findByText('admin')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: `Заблокировать ${ADMIN.username}` })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: `Заблокировать ${TECH.username}` })).toBeInTheDocument();
  });

  it('Разблокировать — PATCH isActive=true без Popconfirm', async () => {
    const routes: PageRoute[] = [
      {
        method: 'get',
        url: '/api/users*',
        responses: [{ ok: true, data: BLOCKED_PAGE }],
      },
      { method: 'get', url: '/api/networks*', responses: [{ ok: true, data: NETWORKS_PAGE }] },
      { method: 'get', url: '/api/stores*', responses: [{ ok: true, data: STORES_PAGE }] },
      { method: 'get', url: '/api/contractors*', responses: [{ ok: true, data: CONTRACTORS_PAGE }] },
      {
        method: 'patch',
        url: `/api/users/${TECH.id}`,
        responses: [{ ok: true, data: { ...TECH, isActive: true } }],
      },
    ];
    installPageAdapter(routes, seen);

    renderPage();
    await screen.findByText('tech-servis-1');
    fireEvent.click(screen.getByRole('button', { name: `Разблокировать ${TECH.username}` }));

    await waitFor(() => expect(patchCalls()).toHaveLength(1));
    expect(JSON.parse(String(patchCalls()[0].data))).toEqual({ isActive: true });
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Пользователь «tech-servis-1» разблокирован'),
    );
  });
});

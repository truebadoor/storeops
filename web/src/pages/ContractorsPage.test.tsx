// Юнит-тесты страницы «Подрядчики» (issue W3-6): рендер строк по живой фикстуре W3-2,
// серверная пагинация, форма (ИНН по паттерну ^[0-9]{10,12}$), создание/редактирование,
// архивация с веткой 409 (активные договоры) и 400 (валидация).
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
import { ContractorsPage } from './ContractorsPage';
import contractors200 from '../api/fixtures/contractors-200.json';
import contractors400 from '../api/fixtures/contractors-400-validation.json';
import contractors409 from '../api/fixtures/contractors-409-active-contracts.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const FIRST_ID = '60000000-0000-0000-0000-000000000001';
const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: contractors200 };

let seen: RecordedRequest[] = [];
let lastSearch = '';

function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher/contractors'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <ContractorsPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

function routesWith(mutation?: PageRoute): PageRoute[] {
  const routes: PageRoute[] = [{ method: 'get', url: '/api/contractors*', responses: [LIST_OK] }];
  if (mutation) {
    routes.push(mutation);
  }
  return routes;
}

function contractorCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/contractors');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return contractorCalls('get');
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

describe('ContractorsPage: рендер по фикстуре W3-2', () => {
  it('рендерит название, ИНН, телефон, email, контактное лицо и статус; старт — page=0&size=20', async () => {
    installPageAdapter(routesWith(), seen);

    renderPage();

    expect(await screen.findByText('ООО «СервисПро»')).toBeInTheDocument();
    expect(screen.getByText('7710123456')).toBeInTheDocument();
    expect(screen.getByText('+7 (495) 120-45-67')).toBeInTheDocument();
    expect(screen.getByText('info@servispro.ru')).toBeInTheDocument();
    expect(screen.getByText('Прохоров Николай Игоревич')).toBeInTheDocument();
    expect(screen.getAllByText('Активна')).toHaveLength(3);
    expect(screen.getByText('Всего подрядчиков: 3')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Подрядчики не найдены»', async () => {
    installPageAdapter(
      [{ method: 'get', url: '/api/contractors*', responses: [{ ok: true, data: EMPTY_PAGE }] }],
      seen,
    );

    renderPage();

    expect(await screen.findByText('Подрядчики не найдены')).toBeInTheDocument();
  });
});

describe('ContractorsPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(
      [{ method: 'get', url: '/api/contractors*', responses: [LIST_OK, LIST_OK] }],
      seen,
    );

    renderPage('/dispatcher/contractors?size=2');

    expect(await screen.findByText('Всего подрядчиков: 3')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('ContractorsPage: создание подрядчика', () => {
  it('пустой сабмит — валидация (название/ИНН), POST нет', async () => {
    installPageAdapter(
      routesWith({ method: 'post', url: '/api/contractors', responses: [LIST_OK] }),
      seen,
    );

    renderPage();
    await screen.findByText('ООО «СервисПро»');
    fireEvent.click(screen.getByRole('button', { name: '+ Подрядчик' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Название обязательно')).toBeInTheDocument();
    expect(await within(dialog).findByText('ИНН обязателен')).toBeInTheDocument();
    expect(contractorCalls('post')).toHaveLength(0);
  });

  it('ИНН не по паттерну — «ИНН — 10 или 12 цифр», POST нет', async () => {
    installPageAdapter(
      routesWith({ method: 'post', url: '/api/contractors', responses: [LIST_OK] }),
      seen,
    );

    renderPage();
    await screen.findByText('ООО «СервисПро»');
    fireEvent.click(screen.getByRole('button', { name: '+ Подрядчик' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ООО «СервисПро»'), {
      target: { value: 'ООО «Тест»' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: 7710123456'), {
      target: { value: '123' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('ИНН — 10 или 12 цифр')).toBeInTheDocument();
    expect(contractorCalls('post')).toHaveLength(0);
  });

  it('успех — POST с телом контракта, тост, список перечитан', async () => {
    const created = {
      id: '60000000-0000-0000-0000-0000000000ff',
      name: 'ООО «Новый»',
      inn: '7700000000',
      status: 'ACTIVE',
    };
    installPageAdapter(
      routesWith({
        method: 'post',
        url: '/api/contractors',
        responses: [{ ok: true, data: created }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ООО «СервисПро»');
    fireEvent.click(screen.getByRole('button', { name: '+ Подрядчик' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ООО «СервисПро»'), {
      target: { value: 'ООО «Новый»' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: 7710123456'), {
      target: { value: '7700000000' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(contractorCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(contractorCalls('post')[0].data))).toEqual({
      name: 'ООО «Новый»',
      inn: '7700000000',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Подрядчик создан'));
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 400-фикстура — инлайн-ошибки полей (errors[])', async () => {
    installPageAdapter(
      routesWith({
        method: 'post',
        url: '/api/contractors',
        responses: [{ ok: false, status: 400, body: contractors400 }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ООО «СервисПро»');
    fireEvent.click(screen.getByRole('button', { name: '+ Подрядчик' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Например: ООО «СервисПро»'), {
      target: { value: 'X' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: 7710123456'), {
      target: { value: '7700000000' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(contractorCalls('post')).toHaveLength(1));
    await waitFor(() => expect(screen.getAllByText('must not be blank')).toHaveLength(1));
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

describe('ContractorsPage: редактирование и архивация', () => {
  it('«Изменить» — форма предзаполнена, PATCH с полным телом, список перечитан', async () => {
    installPageAdapter(
      routesWith({
        method: 'patch',
        url: `/api/contractors/${FIRST_ID}`,
        responses: [{ ok: true, data: { ...contractors200.content[0], name: 'ООО «СервисПро» Групп' } }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ООО «СервисПро»');
    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByPlaceholderText('Например: ООО «СервисПро»')).toHaveValue('ООО «СервисПро»');
    expect(within(dialog).getByPlaceholderText('Например: 7710123456')).toHaveValue('7710123456');

    fireEvent.change(within(dialog).getByPlaceholderText('Например: ООО «СервисПро»'), {
      target: { value: 'ООО «СервисПро» Групп' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(contractorCalls('patch')).toHaveLength(1));
    expect(contractorCalls('patch')[0].url).toBe(`/api/contractors/${FIRST_ID}`);
    expect(JSON.parse(String(contractorCalls('patch')[0].data))).toEqual({
      name: 'ООО «СервисПро» Групп',
      inn: '7710123456',
      phone: '+7 (495) 120-45-67',
      email: 'info@servispro.ru',
      contactPerson: 'Прохоров Николай Игоревич',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Подрядчик изменён'));
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 409-фикстура (активные договоры) — тост problem+json, список не перечитывается', async () => {
    installPageAdapter(
      routesWith({
        method: 'post',
        url: `/api/contractors/${FIRST_ID}/archive`,
        responses: [{ ok: false, status: 409, body: contractors409 }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('ООО «СервисПро»');
    fireEvent.click(screen.getByRole('button', { name: 'Архивировать подрядчика ООО «СервисПро»' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(contractorCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('незавершённый договор');
    expect(listCalls()).toHaveLength(1);
  });

  it('успешная архивация — POST archive, тост, статус «Архив» после перечитывания', async () => {
    const archivedPage = {
      ...contractors200,
      content: contractors200.content.map((c) =>
        c.id === FIRST_ID ? { ...c, status: 'ARCHIVED' } : c,
      ),
    };
    installPageAdapter(
      [
        { method: 'get', url: '/api/contractors*', responses: [LIST_OK, { ok: true, data: archivedPage }] },
        {
          method: 'post',
          url: `/api/contractors/${FIRST_ID}/archive`,
          responses: [{ ok: true, data: { ...contractors200.content[0], status: 'ARCHIVED' } }],
        },
      ],
      seen,
    );

    renderPage();
    await screen.findByText('ООО «СервисПро»');
    fireEvent.click(screen.getByRole('button', { name: 'Архивировать подрядчика ООО «СервисПро»' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(contractorCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Подрядчик «ООО «СервисПро»» архивирован'),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(await screen.findByText('Архив')).toBeInTheDocument();
  });
});

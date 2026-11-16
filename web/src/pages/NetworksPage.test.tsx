// Юнит-тесты страницы «Сети» (issue W3-3): рендер строк по живой фикстуре W3-2,
// фильтры status/q и URL-sync, серверная пагинация 20/50, создание/редактирование
// (Modal+Form), архивация через Popconfirm и ветки ошибок 400/403/409 (problem+json).
// Сеть не используется — адаптер axios маршрутизирует по методу и URL.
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
import { NetworksPage } from './NetworksPage';
import networks200 from '../api/fixtures/networks-200.json';
import networks400 from '../api/fixtures/networks-400-validation.json';
import networks403 from '../api/fixtures/networks-403-forbidden.json';
import networks409 from '../api/fixtures/networks-409-active-stores.json';

// Статические тосты AntD в тестах не рендерятся — проверяется сам факт вызова
// (конвенция notifications.test.ts).
vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const ALPHA_ID = '10000000-0000-0000-0000-000000000001';

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: networks200 };

let seen: RecordedRequest[] = [];
let lastSearch = '';

/** Зонд адреса: URL-sync проверяется по query текущего location. */
function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher/networks'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <NetworksPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

function networkCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/networks');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return networkCalls('get');
}

/** Список + ответ на мутацию: типовой набор маршрутов страницы. */
function routesWith(mutation: { method: string; url: string; response: StubResponse }): PageRoute[] {
  return [
    { method: 'get', url: '/api/networks*', responses: [LIST_OK, LIST_OK] },
    { method: mutation.method, url: mutation.url, responses: [mutation.response] },
  ];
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

describe('NetworksPage: рендер по фикстуре W3-2', () => {
  it('рендерит коды, названия, статус-теги и дату создания; стартовый запрос — page=0&size=20', async () => {
    installPageAdapter([{ method: 'get', url: '/api/networks*', responses: [LIST_OK] }], seen);

    renderPage();

    expect(await screen.findByText('NET-ALPHA')).toBeInTheDocument();
    expect(screen.getByText('Альфа Ритейл')).toBeInTheDocument();
    expect(screen.getByText('NET-BETA')).toBeInTheDocument();
    expect(screen.getByText('Бета Март')).toBeInTheDocument();
    // все три сид-сети активны
    expect(screen.getAllByText('Активна')).toHaveLength(3);
    // createdAt из фикстуры (2026-11-15T19:00:18Z) — формат DD.MM.YYYY
    expect(screen.getAllByText(/15\.11\.2026/).length).toBe(3);
    expect(screen.getByText('Всего сетей: 3')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Сети не найдены»', async () => {
    installPageAdapter(
      [{ method: 'get', url: '/api/networks*', responses: [{ ok: true, data: EMPTY_PAGE }] }],
      seen,
    );

    renderPage();

    expect(await screen.findByText('Сети не найдены')).toBeInTheDocument();
  });
});

describe('NetworksPage: фильтры и URL-sync', () => {
  it('выбор статуса «Архив» — запрос status=ARCHIVED, страница сбрасывается, фильтр в URL', async () => {
    installPageAdapter(
      [
        {
          method: 'get',
          url: '/api/networks*',
          responses: [LIST_OK, { ok: true, data: EMPTY_PAGE }],
        },
      ],
      seen,
    );

    renderPage();
    await screen.findByText('NET-ALPHA');

    // AntD Select открывается по mousedown; на странице он один — фильтр статуса.
    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Архив' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ status: 'ARCHIVED', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?status=ARCHIVED');
    expect(await screen.findByText('Сети не найдены')).toBeInTheDocument();
  });

  it('поиск по Enter — q в запросе и URL, страница сбрасывается', async () => {
    installPageAdapter([{ method: 'get', url: '/api/networks*', responses: [LIST_OK, LIST_OK] }], seen);

    renderPage();
    await screen.findByText('NET-ALPHA');

    const search = screen.getByPlaceholderText('Код или название');
    fireEvent.change(search, { target: { value: 'beta' } });
    fireEvent.keyDown(search, { key: 'Enter', code: 'Enter' });

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ q: 'beta', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?q=beta');
  });

  it('deep-link с фильтрами и страницей — состояние применено при старте', async () => {
    // Для page=1&size=2 мок отдаёт ровно эту страницу (2 записи): AntD Table
    // слайсит dataSource локально, если он длиннее pageSize.
    const secondPage = {
      ...networks200,
      content: networks200.content.slice(1),
      page: 1,
      size: 2,
    };
    installPageAdapter(
      [{ method: 'get', url: '/api/networks*', responses: [{ ok: true, data: secondPage }] }],
      seen,
    );

    renderPage('/dispatcher/networks?status=ARCHIVED&q=beta&page=1&size=2');

    await screen.findByText('NET-BETA');
    expect(listCalls()[0].params).toEqual({ status: 'ARCHIVED', q: 'beta', page: 1, size: 2 });
    // контролы отражают состояние из URL (в таблице на этой странице архивных строк нет)
    expect(screen.getByPlaceholderText('Код или название')).toHaveValue('beta');
    expect(screen.getByText('Архив')).toBeInTheDocument();
  });

  it('мусор в deep-link игнорируется — дефолтный запрос', async () => {
    installPageAdapter([{ method: 'get', url: '/api/networks*', responses: [LIST_OK] }], seen);

    renderPage('/dispatcher/networks?status=GARBAGE&page=abc&size=999');

    await screen.findByText('NET-ALPHA');
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
    expect(screen.getByPlaceholderText('Код или название')).toHaveValue('');
    expect(screen.queryByText('Архив')).not.toBeInTheDocument();
  });
});

describe('NetworksPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1, total в подписи', async () => {
    installPageAdapter([{ method: 'get', url: '/api/networks*', responses: [LIST_OK, LIST_OK] }], seen);

    renderPage('/dispatcher/networks?size=2');

    expect(await screen.findByText('Всего сетей: 3')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('NetworksPage: создание сети', () => {
  it('пустой сабмит — валидация обязательных полей, POST нет', async () => {
    installPageAdapter(routesWith({ method: 'post', url: '/api/networks', response: LIST_OK }), seen);

    renderPage();
    await screen.findByText('NET-ALPHA');

    fireEvent.click(screen.getByRole('button', { name: '+ Сеть' }));

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Новая сеть')).toBeInTheDocument();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Код обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Название обязательно')).toBeInTheDocument();
    expect(networkCalls('post')).toHaveLength(0);
  });

  it('успех — POST с телом контракта, тост, список перечитан', async () => {
    installPageAdapter(
      routesWith({
        method: 'post',
        url: '/api/networks',
        response: {
          ok: true,
          data: {
            id: 'n-new',
            code: 'NET-DELTA',
            name: 'Дельта',
            status: 'ACTIVE',
            createdAt: '2026-11-16T10:00:00Z',
          },
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('NET-ALPHA');

    fireEvent.click(screen.getByRole('button', { name: '+ Сеть' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Например: NET-ALPHA'), {
      target: { value: 'NET-DELTA' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Альфа Ритейл'), {
      target: { value: 'Дельта' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(networkCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(networkCalls('post')[0].data))).toEqual({
      code: 'NET-DELTA',
      name: 'Дельта',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Сеть создана'));
    // модал закрыт, список перечитан с сервера (не локальной правкой)
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 400-фикстура — инлайн-ошибки полей (errors[]), тоста нет, форма открыта', async () => {
    installPageAdapter(
      routesWith({
        method: 'post',
        url: '/api/networks',
        response: { ok: false, status: 400, body: networks400 },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('NET-ALPHA');

    fireEvent.click(screen.getByRole('button', { name: '+ Сеть' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Например: NET-ALPHA'), {
      target: { value: 'NET-EMPTY' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Альфа Ритейл'), {
      target: { value: 'Без имени' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(networkCalls('post')).toHaveLength(1));
    // оба поля получили по «must not be blank» из errors[] (массив строк «поле: сообщение»)
    await waitFor(() => {
      expect(screen.getAllByText('must not be blank')).toHaveLength(2);
    });
    expect(notification.error).not.toHaveBeenCalled();
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('живая 403-фикстура — тост problem+json, форма остаётся открытой', async () => {
    installPageAdapter(
      routesWith({
        method: 'post',
        url: '/api/networks',
        response: { ok: false, status: 403, body: networks403 },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('NET-ALPHA');

    fireEvent.click(screen.getByRole('button', { name: '+ Сеть' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Например: NET-ALPHA'), {
      target: { value: 'NET-NEW' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Альфа Ритейл'), {
      target: { value: 'Новая сеть' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('Требуется одна из ролей: ADMIN');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

describe('NetworksPage: редактирование и архивация', () => {
  it('«Изменить» — форма предзаполнена, PATCH с полным телом, список перечитан', async () => {
    installPageAdapter(
      routesWith({
        method: 'patch',
        url: `/api/networks/${ALPHA_ID}`,
        response: {
          ok: true,
          data: { ...networks200.content[0], name: 'Альфа Ритейл Групп' },
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('NET-ALPHA');

    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Изменить сеть')).toBeInTheDocument();
    expect(within(dialog).getByPlaceholderText('Например: NET-ALPHA')).toHaveValue('NET-ALPHA');
    expect(within(dialog).getByPlaceholderText('Например: Альфа Ритейл')).toHaveValue('Альфа Ритейл');

    fireEvent.change(within(dialog).getByPlaceholderText('Например: Альфа Ритейл'), {
      target: { value: 'Альфа Ритейл Групп' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(networkCalls('patch')).toHaveLength(1));
    expect(networkCalls('patch')[0].url).toBe(`/api/networks/${ALPHA_ID}`);
    expect(JSON.parse(String(networkCalls('patch')[0].data))).toEqual({
      code: 'NET-ALPHA',
      name: 'Альфа Ритейл Групп',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Сеть изменена'));
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 409-фикстура архивации — тост «есть активные магазины», список не перечитывается', async () => {
    installPageAdapter(
      routesWith({
        method: 'post',
        url: `/api/networks/${ALPHA_ID}/archive`,
        response: { ok: false, status: 409, body: networks409 },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('NET-ALPHA');

    fireEvent.click(screen.getByRole('button', { name: 'Архивировать сеть NET-ALPHA' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(networkCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('Сеть содержит 4 активных магазинов');
    // мутации не было — список не перечитывали
    expect(listCalls()).toHaveLength(1);
  });

  it('успешная архивация — POST archive, тост, строка с тегом «Архив» после перечитывания', async () => {
    const archivedPage = {
      ...networks200,
      content: networks200.content.map((network) =>
        network.id === ALPHA_ID ? { ...network, status: 'ARCHIVED' } : network,
      ),
    };
    installPageAdapter(
      [
        { method: 'get', url: '/api/networks*', responses: [LIST_OK, { ok: true, data: archivedPage }] },
        {
          method: 'post',
          url: `/api/networks/${ALPHA_ID}/archive`,
          responses: [{ ok: true, data: { ...networks200.content[0], status: 'ARCHIVED' } }],
        },
      ],
      seen,
    );

    renderPage();
    await screen.findByText('NET-ALPHA');

    fireEvent.click(screen.getByRole('button', { name: 'Архивировать сеть NET-ALPHA' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(networkCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Сеть «Альфа Ритейл» архивирована'),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    // архивная строка видна в списке с тегом
    expect(await screen.findByText('Архив')).toBeInTheDocument();
  });
});

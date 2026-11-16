// Юнит-тесты страницы «Зоны обслуживания» (issue W3-3): рендер по живой фикстуре
// W3-2, фильтр статуса и URL-sync, серверная пагинация 20/50, создание/редактирование
// (name + description), архивация через Popconfirm и 409-ветка (активные магазины).
// Контракт зон не имеет параметра q — поиск на странице не показывается.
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
import { ServiceZonesPage } from './ServiceZonesPage';
import zones200 from '../api/fixtures/service-zones-200.json';
import zones409 from '../api/fixtures/service-zones-409-active-stores.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const NORTH_ID = '20000000-0000-0000-0000-000000000001';

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: zones200 };

let seen: RecordedRequest[] = [];
let lastSearch = '';

function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher/service-zones'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <ServiceZonesPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

function zoneCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/service-zones');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return zoneCalls('get');
}

function routesWith(mutation: { method: string; url: string; response: StubResponse }): PageRoute[] {
  return [
    { method: 'get', url: '/api/service-zones*', responses: [LIST_OK, LIST_OK] },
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

describe('ServiceZonesPage: рендер по фикстуре W3-2', () => {
  it('рендерит названия, описания и статус-теги; стартовый запрос — page=0&size=20', async () => {
    installPageAdapter([{ method: 'get', url: '/api/service-zones*', responses: [LIST_OK] }], seen);

    renderPage();

    expect(await screen.findByText('Север')).toBeInTheDocument();
    expect(screen.getByText('Центр')).toBeInTheDocument();
    expect(screen.getByText('Юг')).toBeInTheDocument();
    expect(screen.getByText('Москва в пределах ЦКАД')).toBeInTheDocument();
    expect(screen.getAllByText('Активна')).toHaveLength(3);
    expect(screen.getByText('Всего зон: 3')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
    // контракт зон не поддерживает q — поля поиска на странице нет
    expect(screen.queryByPlaceholderText('Код или название')).not.toBeInTheDocument();
  });

  it('пустой результат — AntD Empty «Зоны обслуживания не найдены»', async () => {
    installPageAdapter(
      [{ method: 'get', url: '/api/service-zones*', responses: [{ ok: true, data: EMPTY_PAGE }] }],
      seen,
    );

    renderPage();

    expect(await screen.findByText('Зоны обслуживания не найдены')).toBeInTheDocument();
  });
});

describe('ServiceZonesPage: фильтр, URL-sync, пагинация', () => {
  it('выбор статуса «Архив» — запрос status=ARCHIVED, фильтр в URL', async () => {
    installPageAdapter(
      [
        {
          method: 'get',
          url: '/api/service-zones*',
          responses: [LIST_OK, { ok: true, data: EMPTY_PAGE }],
        },
      ],
      seen,
    );

    renderPage();
    await screen.findByText('Север');

    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Архив' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ status: 'ARCHIVED', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?status=ARCHIVED');
  });

  it('deep-link с фильтром и страницей — состояние применено при старте', async () => {
    // Для page=1&size=2 мок отдаёт ровно эту страницу (2 записи): AntD Table
    // слайсит dataSource локально, если он длиннее pageSize.
    const secondPage = {
      ...zones200,
      content: zones200.content.slice(1),
      page: 1,
      size: 2,
    };
    installPageAdapter(
      [{ method: 'get', url: '/api/service-zones*', responses: [{ ok: true, data: secondPage }] }],
      seen,
    );

    renderPage('/dispatcher/service-zones?status=ARCHIVED&page=1&size=2');

    await screen.findByText('Центр');
    expect(listCalls()[0].params).toEqual({ status: 'ARCHIVED', page: 1, size: 2 });
    // контрол отражает состояние из URL (архивных строк на этой странице нет)
    expect(screen.getByText('Архив')).toBeInTheDocument();
  });

  it('мусор в deep-link игнорируется — дефолтный запрос', async () => {
    installPageAdapter([{ method: 'get', url: '/api/service-zones*', responses: [LIST_OK] }], seen);

    renderPage('/dispatcher/service-zones?status=GARBAGE&page=abc&size=999');

    await screen.findByText('Север');
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(
      [{ method: 'get', url: '/api/service-zones*', responses: [LIST_OK, LIST_OK] }],
      seen,
    );

    renderPage('/dispatcher/service-zones?size=2');

    expect(await screen.findByText('Всего зон: 3')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('ServiceZonesPage: создание, редактирование, архивация', () => {
  it('создание — POST с name/description, тост, список перечитан', async () => {
    installPageAdapter(
      routesWith({
        method: 'post',
        url: '/api/service-zones',
        response: {
          ok: true,
          data: {
            id: 'z-new',
            name: 'Северо-Запад',
            description: 'Санкт-Петербург и область',
            status: 'ACTIVE',
          },
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('Север');

    fireEvent.click(screen.getByRole('button', { name: '+ Зона' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Новая зона')).toBeInTheDocument();
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Север'), {
      target: { value: 'Северо-Запад' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Химки, Мытищи, Зеленоград'), {
      target: { value: 'Санкт-Петербург и область' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(zoneCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(zoneCalls('post')[0].data))).toEqual({
      name: 'Северо-Запад',
      description: 'Санкт-Петербург и область',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Зона создана'));
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    expect(listCalls()).toHaveLength(2);
  });

  it('редактирование — форма предзаполнена, PATCH с name/description, список перечитан', async () => {
    installPageAdapter(
      routesWith({
        method: 'patch',
        url: `/api/service-zones/${NORTH_ID}`,
        response: {
          ok: true,
          data: { ...zones200.content[0], name: 'Северо-Запад', description: 'Новое описание' },
        },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('Север');

    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText('Изменить зону')).toBeInTheDocument();
    expect(within(dialog).getByPlaceholderText('Например: Север')).toHaveValue('Север');
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Север'), {
      target: { value: 'Северо-Запад' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Например: Химки, Мытищи, Зеленоград'), {
      target: { value: 'Новое описание' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(zoneCalls('patch')).toHaveLength(1));
    expect(zoneCalls('patch')[0].url).toBe(`/api/service-zones/${NORTH_ID}`);
    expect(JSON.parse(String(zoneCalls('patch')[0].data))).toEqual({
      name: 'Северо-Запад',
      description: 'Новое описание',
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('Зона изменена'));
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 409-фикстура архивации — тост «есть активные магазины», список не перечитывается', async () => {
    installPageAdapter(
      routesWith({
        method: 'post',
        url: `/api/service-zones/${NORTH_ID}/archive`,
        response: { ok: false, status: 409, body: zones409 },
      }),
      seen,
    );

    renderPage();
    await screen.findByText('Север');

    fireEvent.click(screen.getByRole('button', { name: 'Архивировать зону Север' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(zoneCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('Сервисная зона содержит 4 активных магазинов');
    expect(listCalls()).toHaveLength(1);
  });

  it('успешная архивация — тост, строка с тегом «Архив» после перечитывания', async () => {
    const archivedPage = {
      ...zones200,
      content: zones200.content.map((zone) =>
        zone.id === NORTH_ID ? { ...zone, status: 'ARCHIVED' } : zone,
      ),
    };
    installPageAdapter(
      [
        {
          method: 'get',
          url: '/api/service-zones*',
          responses: [LIST_OK, { ok: true, data: archivedPage }],
        },
        {
          method: 'post',
          url: `/api/service-zones/${NORTH_ID}/archive`,
          responses: [{ ok: true, data: { ...zones200.content[0], status: 'ARCHIVED' } }],
        },
      ],
      seen,
    );

    renderPage();
    await screen.findByText('Север');

    fireEvent.click(screen.getByRole('button', { name: 'Архивировать зону Север' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(zoneCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith('Зона «Север» архивирована'),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(await screen.findByText('Архив')).toBeInTheDocument();
  });
});

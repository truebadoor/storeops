// Юнит-тесты экрана «Список нарядов» (issue W2-2): рендер строк по живой фикстуре
// W2-1, фильтр → запрос с параметром и URL-sync, пагинация при size=2 из URL,
// deep-link состояния, пустой результат, ошибка → «Повторить». Сеть не используется —
// адаптер axios маршрутизирует по URL (список — по очереди ответов, справочники — конверты).
import { render, screen, waitFor } from '@testing-library/react';
import { fireEvent } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { notification } from 'antd';
import { MemoryRouter, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import { WorkOrdersPage } from './WorkOrdersPage';
import list200 from '../api/fixtures/work-orders-200.json';

// showProblem зовёт статический notification.error — рендер тостов в тестах не нужен,
// проверяется только сам факт (конвенция notifications.test.ts).
vi.spyOn(notification, 'error').mockImplementation(() => undefined);

interface SeenRequest {
  url?: string;
  params: unknown;
}

type ListResponse =
  | { ok: true; data: unknown }
  | { ok: false; status: number; body: unknown };

// Справочники — минимальные конверты для селектов фильтров.
const NETWORKS_PAGE = {
  content: [
    { id: 'n-1', code: 'ALFA', name: 'Альфа Ритейл', status: 'ACTIVE', createdAt: '2026-11-09T00:00:00Z' },
  ],
  page: 0,
  size: 200,
  totalElements: 1,
  totalPages: 1,
};
const STORES_PAGE = {
  content: [
    {
      id: 's-1',
      networkId: 'n-1',
      code: 'ALFA-001',
      name: 'Альфа Ритейл — Химки',
      timezone: 'Europe/Moscow',
      status: 'ACTIVE',
    },
  ],
  page: 0,
  size: 200,
  totalElements: 1,
  totalPages: 1,
};
const CONTRACTORS_PAGE = {
  content: [{ id: 'c-1', name: 'ХолодСервис', status: 'ACTIVE' }],
  page: 0,
  size: 200,
  totalElements: 1,
  totalPages: 1,
};

let seen: SeenRequest[] = [];

/** Адаптер: справочники отвечают всегда, /api/work-orders — по очереди ответов
 *  (последний повторяется), что даёт сценарий «ошибка → повтор». */
function installAdapter(listResponses: ListResponse[]): void {
  let listCall = 0;
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    seen.push({ url: config.url, params: config.params });
    const url = config.url ?? '';
    if (url.startsWith('/api/networks')) {
      return resolveWith(config, NETWORKS_PAGE);
    }
    if (url.startsWith('/api/stores')) {
      return resolveWith(config, STORES_PAGE);
    }
    if (url.startsWith('/api/contractors')) {
      return resolveWith(config, CONTRACTORS_PAGE);
    }
    const response = listResponses[Math.min(listCall, listResponses.length - 1)];
    listCall += 1;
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
  };
}

function resolveWith(
  config: InternalAxiosRequestConfig | undefined,
  data: unknown,
): Promise<AxiosResponse> {
  return Promise.resolve({ status: 200, statusText: '', headers: {}, data, config } as AxiosResponse);
}

function listCalls(): SeenRequest[] {
  return seen.filter((r) => r.url === '/api/work-orders');
}

// Зонд адреса: URL-sync проверяется по строке query текущего location.
let lastSearch = '';
function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <WorkOrdersPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

beforeEach(() => {
  seen = [];
  lastSearch = '';
});

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('WorkOrdersPage: рендер по фикстуре W2-1', () => {
  it('рендерит строки: номера, origin-теги, приоритеты, статусы, исполнители, SLA-метка', async () => {
    installAdapter([{ ok: true, data: list200 }]);

    renderPage();

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(screen.getByText('WO-2026-000001')).toBeInTheDocument();
    // origin-теги обеих строк
    expect(screen.getByText('Инцидент')).toBeInTheDocument();
    expect(screen.getByText('ППР')).toBeInTheDocument();
    // приоритеты: HIGH → «Высокий», MEDIUM → «Средний»
    expect(screen.getByText('Высокий')).toBeInTheDocument();
    expect(screen.getByText('Средний')).toBeInTheDocument();
    // статусы: ASSIGNED → «Назначен», NEW → «Новый»
    expect(screen.getByText('Назначен')).toBeInTheDocument();
    expect(screen.getByText('Новый')).toBeInTheDocument();
    // магазин и техник
    expect(screen.getByText('Альфа Ритейл — Тверская')).toBeInTheDocument();
    expect(screen.getByText('Алексей Морозов')).toBeInTheDocument();
    // у 000002 все три SLA-таймера нарушены — красная метка
    expect(screen.getByText('SLA')).toBeInTheDocument();
    // стартовый запрос — дефолтные страница/размер
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Наряды не найдены»', async () => {
    installAdapter([{ ok: true, data: { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 } }]);

    renderPage();

    expect(await screen.findByText('Наряды не найдены')).toBeInTheDocument();
  });
});

describe('WorkOrdersPage: фильтры и URL-sync', () => {
  it('выбор статуса — запрос со status=NEW, сброс страницы, фильтр в URL', async () => {
    installAdapter([{ ok: true, data: list200 }]);

    renderPage();

    await screen.findByText('WO-2026-000002');

    // AntD Select открывается по mousedown; первый combobox панели — «Статус» (порядок рендера).
    // Опция выбирается по click (rc-select OptionList); реальную опцию даёт virtual={false}.
    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Новый' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ status: 'NEW', page: 0, size: 20 });
    });
    // страница 0 в URL не пишется, фильтр — пишется
    expect(lastSearch).toBe('?status=NEW');
  });

  it('deep-link с фильтрами и страницей — состояние применено при старте', async () => {
    installAdapter([{ ok: true, data: list200 }]);

    renderPage('/dispatcher?status=NEW&priority=HIGH&overdueOnly=true&q=ларь&page=1&size=2');

    await screen.findByText('WO-2026-000002');

    expect(listCalls()[0].params).toEqual({
      status: 'NEW',
      priority: 'HIGH',
      overdueOnly: true,
      q: 'ларь',
      page: 1,
      size: 2,
    });
    // контролы отражают состояние из URL
    expect(screen.getByRole('switch')).toBeChecked();
    expect(screen.getByPlaceholderText('Номер или название')).toHaveValue('ларь');
  });

  it('мусор в deep-link игнорируется — дефолтный запрос', async () => {
    installAdapter([{ ok: true, data: list200 }]);

    renderPage('/dispatcher?status=GARBAGE&page=abc&size=999');

    await screen.findByText('WO-2026-000002');

    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
    expect(screen.getByRole('switch')).not.toBeChecked();
  });
});

describe('WorkOrdersPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1, total в подписи', async () => {
    installAdapter([{ ok: true, data: list200 }]);

    renderPage('/dispatcher?size=2');

    expect(await screen.findByText('Всего нарядов: 13')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    // страница и размер синхронизированы в URL
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('WorkOrdersPage: ошибка загрузки', () => {
  it('problem+json — Result «Повторить»; повтор выдаёт новый запрос и рендерит данные', async () => {
    installAdapter([
      { ok: false, status: 500, body: { title: 'Internal Server Error', status: 500, detail: 'boom' } },
      { ok: true, data: list200 },
    ]);

    renderPage();

    expect(await screen.findByText('Не удалось загрузить наряды')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Повторить' }));

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(2);
    expect(listCalls()[1].params).toEqual({ page: 0, size: 20 });
  });

  it('#83: кнопка «Обновить» и возврат на вкладку перезапрашивают список', async () => {
    installAdapter([
      { ok: true, data: list200 },
      { ok: true, data: list200 },
      { ok: true, data: list200 },
    ]);

    renderPage();
    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(1);

    // «Обновить» — ручной повторный запрос того же URL-состояния
    fireEvent.click(screen.getByRole('button', { name: 'Обновить' }));
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(listCalls()[1].params).toEqual({ page: 0, size: 20 });

    // возврат на вкладку (visibilitychange → visible) — refetch по фокусу
    fireEvent(document, new Event('visibilitychange'));
    await waitFor(() => expect(listCalls()).toHaveLength(3));
    expect(listCalls()[2].params).toEqual({ page: 0, size: 20 });
  });
});

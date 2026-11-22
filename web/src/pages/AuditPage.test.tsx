// Юнит-тесты страницы «Журнал аудита» кабинета /admin (issue W8-3): рендер по живой
// фикстуре W8-1 (user.created/login_* на свежом томе), фильтры entityType/action с
// URL-sync, период from/to через deep-link (RangePicker сериализуется в ISO), пагинация;
// страница строго read-only — кнопок-мутаций в таблице нет.
import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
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
import { AuditPage } from './AuditPage';
import audit200 from '../api/fixtures/audit-200.json';

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: audit200 };

let seen: RecordedRequest[] = [];
let lastSearch = '';

function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/admin/audit'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <AuditPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

function listCalls(): RecordedRequest[] {
  return callsTo(seen, '/api/audit').filter((call) => call.method === 'get');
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

describe('AuditPage: рендер по фикстуре W8-1', () => {
  it('время/актор/действие/сущность/id/payload; старт — page=0&size=20; мутаций нет', async () => {
    const routes: PageRoute[] = [{ method: 'get', url: '/api/audit*', responses: [LIST_OK] }];
    installPageAdapter(routes, seen);

    renderPage();

    // последняя запись журнала (свежая) — user.created по tech-servis-w8
    expect(await screen.findByText('user.created')).toBeInTheDocument();
    expect(screen.getByText('user.updated')).toBeInTheDocument();
    expect(screen.getAllByText('admin')).toHaveLength(7); // actorUsername семи записей
    expect(screen.getByText('login_failure')).toBeInTheDocument();
    expect(screen.getAllByText('login_success')).toHaveLength(6);
    // entityType как значение (селект закрыт — только таблица)
    expect(screen.getAllByText('auth').length).toBeGreaterThan(0);
    // payload — компактный JSON с именем созданного пользователя
    expect(screen.getByText(/tech-servis-w8/)).toBeInTheDocument();
    expect(screen.getByText('Всего записей: 9')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
    // read-only: в таблице нет кнопок
    expect(screen.queryAllByRole('button').filter((b) => b.textContent === 'Удалить' || b.textContent === 'Изменить')).toHaveLength(0);
  });

  it('пустой результат — AntD Empty «Записи не найдены»', async () => {
    installPageAdapter(
      [{ method: 'get', url: '/api/audit*', responses: [{ ok: true, data: EMPTY_PAGE }] }],
      seen,
    );

    renderPage();

    expect(await screen.findByText('Записи не найдены')).toBeInTheDocument();
  });
});

describe('AuditPage: фильтры (URL-sync)', () => {
  it('deep-link ?entityType=auth&action=login_success уходит в первый GET', async () => {
    installPageAdapter([{ method: 'get', url: '/api/audit*', responses: [LIST_OK] }], seen);

    renderPage('/admin/audit?entityType=auth&action=login_success');

    expect(await screen.findByText('user.created')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({
      entityType: 'auth',
      action: 'login_success',
      page: 0,
      size: 20,
    });
  });

  it('deep-link ?from=&to= (ISO) уходит в первый GET', async () => {
    installPageAdapter([{ method: 'get', url: '/api/audit*', responses: [LIST_OK] }], seen);

    renderPage('/admin/audit?from=2026-11-22T00%3A00%3A00.000Z&to=2026-11-23T00%3A00%3A00.000Z');

    expect(await screen.findByText('user.created')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({
      from: '2026-11-22T00:00:00.000Z',
      to: '2026-11-23T00:00:00.000Z',
      page: 0,
      size: 20,
    });
  });

  it('выбор entityType «auth» — GET с фильтром и URL ?entityType=auth', async () => {
    installPageAdapter([{ method: 'get', url: '/api/audit*', responses: [LIST_OK, LIST_OK] }], seen);

    renderPage();
    await screen.findByText('user.created');
    // первый combobox — «Тип сущности» (AntD Select не даёт a11y-имя по placeholder)
    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'auth' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ entityType: 'auth', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?entityType=auth');
  });

  it('выбор action «login_failure» — GET с фильтром и URL ?action=login_failure', async () => {
    installPageAdapter([{ method: 'get', url: '/api/audit*', responses: [LIST_OK, LIST_OK] }], seen);

    renderPage();
    await screen.findByText('user.created');
    // второй combobox — «Действие»
    fireEvent.mouseDown(screen.getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'login_failure' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ action: 'login_failure', page: 0, size: 20 });
    });
    expect(lastSearch).toBe('?action=login_failure');
  });

  it('«Сбросить» очищает фильтры из URL и перечитывает без них', async () => {
    installPageAdapter([{ method: 'get', url: '/api/audit*', responses: [LIST_OK, LIST_OK] }], seen);

    renderPage('/admin/audit?entityType=auth');
    await screen.findByText('user.created');
    fireEvent.click(screen.getByRole('button', { name: 'Сбросить' }));

    await waitFor(() => {
      expect(lastSearch).toBe('');
    });
    expect(listCalls()[1]?.params).toEqual({ page: 0, size: 20 });
  });
});

describe('AuditPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter([{ method: 'get', url: '/api/audit*', responses: [LIST_OK, LIST_OK] }], seen);

    renderPage('/admin/audit?size=2');

    expect(await screen.findByText('Всего записей: 9')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

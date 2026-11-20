// Юнит-тесты экрана кабинета директора /store «Мой магазин» (issues #207, #208,
// итерация W5): обязательный фильтр storeId=user.storeId в каждом запросе (механика
// W4-2 — фронт ставит скоуп сам), рендер строк по живым фикстурам W2-1, подсветка
// SUBMITTED «Ждёт приёмки», фильтры status/overdueOnly с URL-sync, сброс, серверная
// пагинация 20/50, breach-метка SLA, ссылка номера в карточку, вкладки
// Наряды/Инциденты с ?tab=, вкладка «Инциденты» W5-4: GET /api/incidents со
// storeId, имя регистратора (W5-1 enrichment), ссылка на авто-наряд, регистрация
// через модал fixedStoreId (POST с storeId, закрытие + refetch), пустые состояния,
// ошибка → «Повторить», «Обновить» + refetch-on-focus (#83). Сеть не используется —
// pageAdapter отвечает по URL (pageAdapter W3-3).
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { notification } from 'antd';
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
import { StoreWorkOrdersPage } from './StoreWorkOrdersPage';
import list200 from '../api/fixtures/work-orders-200.json';
import equipment200 from '../api/fixtures/equipment-200.json';
import incidents200 from '../api/fixtures/incidents-200.json';

// showProblem зовёт статический notification.error — рендер тостов в тестах не нужен,
// проверяется только сам факт (конвенция notifications.test.ts).
vi.spyOn(notification, 'error').mockImplementation(() => undefined);

const STORE_ID = '30000000-0000-0000-0000-000000000001';
const DIRECTOR: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000007',
  username: 'director-alfa-001',
  fullName: 'Елена Кузнецова',
  roles: ['STORE_DIRECTOR'],
  networkId: '10000000-0000-0000-0000-000000000001',
  storeId: STORE_ID,
  contractorId: null,
};

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: list200 };
const EQUIPMENT_OK: StubResponse = { ok: true, data: equipment200 };
const INCIDENTS_OK: StubResponse = { ok: true, data: incidents200 };
const INCIDENT_CREATED: StubResponse = {
  ok: true,
  data: { id: 'i-new', workOrderId: 'w-new', status: 'REGISTERED' },
};
const WO_CARD_OK: StubResponse = { ok: true, data: { id: 'w-new', number: 'WO-2026-000099' } };
const STORE_S1_OK: StubResponse = {
  ok: true,
  data: { id: 's-1', code: 'ALFA-001', name: 'Альфа Ритейл — Химки', status: 'ACTIVE' },
};

const seen: RecordedRequest[] = [];

/** Маршруты страницы: списки нарядов/инцидентов (очередь ответов — сценарии
 *  «ошибка → повтор»), справочник оборудования, карточка наряда для тоста модала,
 *  getStore имени фиксированного магазина (W5-4). */
function installRoutes(
  listResponses: StubResponse[],
  incidentsResponses: StubResponse[] = [INCIDENTS_OK],
): void {
  const routes: PageRoute[] = [
    { method: 'get', url: '/api/work-orders', responses: listResponses },
    { method: 'get', url: '/api/work-orders/*', responses: [WO_CARD_OK] },
    { method: 'get', url: '/api/equipment', responses: [EQUIPMENT_OK] },
    { method: 'get', url: '/api/incidents', responses: incidentsResponses },
    { method: 'post', url: '/api/incidents', responses: [INCIDENT_CREATED] },
    { method: 'get', url: '/api/stores/*', responses: [STORE_S1_OK] },
  ];
  installPageAdapter(routes, seen);
}

const listCalls = (): RecordedRequest[] =>
  callsTo(seen, '/api/work-orders').filter((r) => r.method === 'get');
const incidentGets = (): RecordedRequest[] =>
  callsTo(seen, '/api/incidents').filter((r) => r.method === 'get');
const incidentPosts = (): RecordedRequest[] =>
  callsTo(seen, '/api/incidents').filter((r) => r.method === 'post');

// Зонд адреса: URL-sync проверяется по строке query текущего location.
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

function renderPage(initialEntry = '/store'): void {
  render(
    <AuthContext.Provider value={authValue(DIRECTOR)}>
      <MemoryRouter initialEntries={[initialEntry]}>
        <StoreWorkOrdersPage />
        <LocationProbe />
      </MemoryRouter>
    </AuthContext.Provider>,
  );
}

beforeEach(() => {
  seen.length = 0;
  lastSearch = '';
});

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('StoreWorkOrdersPage: рендер и обязательный скоуп магазина', () => {
  it('рендерит строки по фикстуре: номера-ссылки, статусы, приоритеты, оборудование, SLA-метка', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(screen.getByText('WO-2026-000001')).toBeInTheDocument();
    // номер — ссылка в карточку /work-orders/:id
    expect(screen.getByRole('link', { name: 'WO-2026-000002' })).toHaveAttribute(
      'href',
      '/work-orders/a0000000-0000-0000-0000-000000000002',
    );
    // статусы: ASSIGNED → «Назначен», NEW → «Новый»
    expect(screen.getByText('Назначен')).toBeInTheDocument();
    expect(screen.getByText('Новый')).toBeInTheDocument();
    // приоритеты: MEDIUM → «Средний», HIGH → «Высокий»
    expect(screen.getByText('Средний')).toBeInTheDocument();
    expect(screen.getByText('Высокий')).toBeInTheDocument();
    // оборудование: имя (код) из справочника — у 000002 «Морозильная витрина»,
    // у 000001 «Морозильный ларь»
    expect(screen.getByText('Морозильная витрина (ALFA-003-RF-01)')).toBeInTheDocument();
    expect(screen.getByText('Морозильный ларь (ALFA-001-RF-01)')).toBeInTheDocument();
    // у 000002 все три SLA-таймера нарушены — красная метка SLA
    expect(screen.getByText('SLA')).toBeInTheDocument();
    // оборудование справочника — один запрос на страницу (решение W2-1)
    expect(callsTo(seen, '/api/equipment')).toHaveLength(1);
  });

  it('каждый запрос списка несёт storeId=user.storeId; technicianId фронт не подставляет', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();

    const calls = listCalls();
    expect(calls).toHaveLength(1);
    expect(calls[0].params).toEqual({ storeId: STORE_ID, page: 0, size: 20 });
  });

  it('SUBMITTED-наряд подсвечен «Ждёт приёмки» — actionable-статус директора', async () => {
    // В списке сида (фикстура W2-1) SUBMITTED-наряда нет — подставляем строку WO-3
    // (реальный сид-наряд SUBMITTED ALFA-002) в копию фикстуры.
    const submittedRow = {
      ...list200.content[0]!,
      id: 'a0000000-0000-0000-0000-000000000003',
      number: 'WO-2026-000003',
      status: 'SUBMITTED',
    };
    installRoutes([{ ok: true, data: { ...list200, content: [submittedRow] } }]);

    renderPage();

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(screen.getByText('Ждёт приёмки')).toBeInTheDocument();
  });

  it('пустой результат — AntD Empty «Нарядов нет»', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }]);

    renderPage();

    expect(await screen.findByText('Нарядов нет')).toBeInTheDocument();
  });
});

describe('StoreWorkOrdersPage: вкладки кабинета', () => {
  it('по умолчанию активна вкладка «Наряды» (list грузится, tab в URL не пишется)', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Наряды', selected: true })).toBeInTheDocument();
    expect(lastSearch).toBe('');
  });

  it('вкладка «Инциденты» (W5-4): GET /api/incidents со storeId, список нарядов не грузится', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }]);

    renderPage('/store?tab=incidents');

    expect(await screen.findByText('REFRIGERATION')).toBeInTheDocument();
    expect(incidentGets()).toHaveLength(1);
    expect(incidentGets()[0].params).toEqual({ storeId: STORE_ID, page: 0, size: 20 });
    expect(listCalls()).toHaveLength(0);
    expect(lastSearch).toBe('?tab=incidents');
  });

  it('переключение вкладки «Наряды» ← «Инциденты» — ?tab= стирается, список нарядов запрашивается', async () => {
    installRoutes([LIST_OK]);

    renderPage('/store?tab=incidents');
    expect(await screen.findByText('REFRIGERATION')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(0);

    fireEvent.click(screen.getByRole('tab', { name: 'Наряды' }));

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(1);
    expect(lastSearch).toBe('');
  });

  it('мусор в deep-link tab игнорируется — вкладка «Наряды» и запрос списка', async () => {
    installRoutes([LIST_OK]);

    renderPage('/store?tab=GARBAGE');

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(1);
  });
});

  it('переключение вкладок перезапрашивает данные обеих вкладок (без стагнации смонтированных панелей)', async () => {
    installRoutes([LIST_OK, LIST_OK, INCIDENTS_OK, INCIDENTS_OK]);

    renderPage('/store?tab=incidents');
    await screen.findByText('REFRIGERATION');
    expect(incidentGets()).toHaveLength(1);

    // → «Наряды»: свежий запрос списка нарядов
    fireEvent.click(screen.getByRole('tab', { name: 'Наряды' }));
    await waitFor(() => expect(listCalls()).toHaveLength(1));

    // ← «Инциденты»: повторный GET инцидентов (панель остаётся смонтированной)
    fireEvent.click(screen.getByRole('tab', { name: 'Инциденты' }));
    await waitFor(() => expect(incidentGets()).toHaveLength(2));

    // снова «Наряды»: повторный GET нарядов
    fireEvent.click(screen.getByRole('tab', { name: 'Наряды' }));
    await waitFor(() => expect(listCalls()).toHaveLength(2));
  });

describe('StoreWorkOrdersPage: фильтры и URL-sync', () => {
  it('выбор статуса — запрос со status=NEW и storeId, сброс страницы, фильтр в URL', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    await screen.findByText('WO-2026-000002');

    // AntD Select открывается по mousedown; опция выбирается по click (virtual={false}).
    // combobox в DOM два — селект фильтра и пагинационный showSizeChanger; первый — фильтр.
    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]!);
    fireEvent.click(await screen.findByRole('option', { name: 'Новый' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({
        storeId: STORE_ID,
        status: 'NEW',
        page: 0,
        size: 20,
      });
    });
    // страница 0 в URL не пишется, фильтр — пишется
    expect(lastSearch).toBe('?status=NEW');
  });

  it('переключатель «Только просроченные» — overdueOnly=true в запросе и URL', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    await screen.findByText('WO-2026-000002');

    fireEvent.click(screen.getByRole('switch'));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({
        storeId: STORE_ID,
        overdueOnly: true,
        page: 0,
        size: 20,
      });
    });
    expect(lastSearch).toBe('?overdueOnly=true');
  });

  it('deep-link с фильтрами и страницей — состояние применено при старте', async () => {
    installRoutes([LIST_OK]);

    renderPage('/store?status=NEW&overdueOnly=true&page=1&size=2');

    await screen.findByText('WO-2026-000002');

    expect(listCalls()[0].params).toEqual({
      storeId: STORE_ID,
      status: 'NEW',
      overdueOnly: true,
      page: 1,
      size: 2,
    });
    // контрол отражает состояние из URL
    expect(screen.getByRole('switch')).toBeChecked();
  });

  it('мусор в deep-link игнорируется — дефолтный запрос', async () => {
    installRoutes([LIST_OK]);

    renderPage('/store?status=GARBAGE&page=abc&size=999');

    await screen.findByText('WO-2026-000002');

    expect(listCalls()[0].params).toEqual({ storeId: STORE_ID, page: 0, size: 20 });
    expect(screen.getByRole('switch')).not.toBeChecked();
  });

  it('«Сбросить» — дефолтный запрос, чистый URL (включая вкладку)', async () => {
    installRoutes([LIST_OK]);

    renderPage('/store?tab=orders&status=NEW&overdueOnly=true');

    await screen.findByText('WO-2026-000002');

    fireEvent.click(screen.getByRole('button', { name: 'Сбросить' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ storeId: STORE_ID, page: 0, size: 20 });
    });
    expect(lastSearch).toBe('');
    expect(screen.getByRole('switch')).not.toBeChecked();
  });
});

describe('StoreWorkOrdersPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1, total в подписи', async () => {
    installRoutes([LIST_OK]);

    renderPage('/store?size=2');

    expect(await screen.findByText('Всего нарядов: 13')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ storeId: STORE_ID, page: 1, size: 2 });
    });
    // страница и размер синхронизированы в URL
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('StoreWorkOrdersPage: ошибка загрузки', () => {
  it('problem+json — Result «Повторить»; повтор выдаёт новый запрос и рендерит данные', async () => {
    installRoutes([
      { ok: false, status: 500, body: { title: 'Internal Server Error', status: 500, detail: 'boom' } },
      LIST_OK,
    ]);

    renderPage();

    expect(await screen.findByText('Не удалось загрузить наряды')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Повторить' }));

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(2);
    expect(listCalls()[1].params).toEqual({ storeId: STORE_ID, page: 0, size: 20 });
  });

  it('#83: кнопка «Обновить» и возврат на вкладку перезапрашивают список', async () => {
    installRoutes([LIST_OK, LIST_OK, LIST_OK]);

    renderPage();
    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(1);

    // «Обновить» — ручной повторный запрос того же URL-состояния
    fireEvent.click(screen.getByRole('button', { name: 'Обновить' }));
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(listCalls()[1].params).toEqual({ storeId: STORE_ID, page: 0, size: 20 });

    // возврат на вкладку (visibilitychange → visible) — refetch по фокусу
    fireEvent(document, new Event('visibilitychange'));
    await waitFor(() => expect(listCalls()).toHaveLength(3));
    expect(listCalls()[2].params).toEqual({ storeId: STORE_ID, page: 0, size: 20 });
  });
});

describe('StoreWorkOrdersPage: вкладка «Инциденты» (W5-4)', () => {
  it('рендер по живой фикстуре: статус/приоритет/категория/источник, имя регистратора (W5-1), ссылка на наряд', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }]);

    renderPage('/store?tab=incidents');

    expect(await screen.findByText('REFRIGERATION')).toBeInTheDocument();
    expect(screen.getByText('Зарегистрирован')).toBeInTheDocument();
    expect(screen.getByText('Высокий')).toBeInTheDocument();
    expect(screen.getByText('Ручной')).toBeInTheDocument();
    // W5-1 enrichment: имя регистратора из бэка
    expect(screen.getByText('Ирина Смирнова')).toBeInTheDocument();
    // ссылка на авто-наряд
    const workOrderId = (incidents200.content as Array<{ workOrderId: string }>)[0]!.workOrderId;
    expect(screen.getByRole('link', { name: 'Открыть' })).toHaveAttribute(
      'href',
      `/work-orders/${workOrderId}`,
    );
    expect(screen.getByText('Всего инцидентов: 1')).toBeInTheDocument();
  });

  it('registeredByName null (авто-инцидент) — прочерк вместо имени', async () => {
    const row = {
      ...(incidents200.content as Array<object>)[0]!,
      id: 'i-auto',
      registeredBy: null,
      registeredByName: null,
    };
    installRoutes([LIST_OK], [{ ok: true, data: { ...incidents200, content: [row] } }]);

    renderPage('/store?tab=incidents');

    expect(await screen.findByText('REFRIGERATION')).toBeInTheDocument();
    await waitFor(() => {
      const cells = Array.from(document.querySelectorAll('.ant-table-tbody td')).map((td) => td.textContent ?? '');
      expect(cells).toContain('—');
    });
  });

  it('фильтр статуса — GET со status и storeId (страница сброшена)', async () => {
    installRoutes([{ ok: true, data: incidents200 }, INCIDENTS_OK]);

    renderPage('/store?tab=incidents');
    await screen.findByText('REFRIGERATION');

    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]!);
    fireEvent.click(await screen.findByRole('option', { name: 'Зарегистрирован' }));

    await waitFor(() => {
      expect(incidentGets()[1]?.params).toEqual({
        storeId: STORE_ID,
        status: 'REGISTERED',
        page: 0,
        size: 20,
      });
    });
  });

  it('«Обновить» — повторный GET инцидентов', async () => {
    installRoutes([{ ok: true, data: incidents200 }, INCIDENTS_OK, INCIDENTS_OK]);

    renderPage('/store?tab=incidents');
    await screen.findByText('REFRIGERATION');
    expect(incidentGets()).toHaveLength(1);

    fireEvent.click(screen.getByRole('button', { name: 'Обновить' }));
    await waitFor(() => expect(incidentGets()).toHaveLength(2));
    expect(incidentGets()[1].params).toEqual({ storeId: STORE_ID, page: 0, size: 20 });
  });

  it('регистрация инцидента: модал fixedStoreId, POST с storeId, закрытие + refetch', async () => {
    installRoutes([{ ok: true, data: incidents200 }]);

    renderPage('/store?tab=incidents');
    await screen.findByText('REFRIGERATION');
    expect(incidentGets()).toHaveLength(1);

    fireEvent.click(screen.getByRole('button', { name: 'Зарегистрировать инцидент' }));
    const dialog = await screen.findByRole('dialog');
    // фиксированный магазин: селекта нет, имя из getStore
    expect(screen.queryByText('Выберите магазин')).not.toBeInTheDocument();
    expect(await screen.findByText('Альфа Ритейл — Химки')).toBeInTheDocument();

    fireEvent.change(
      within(dialog).getByPlaceholderText('Например: Холодильное оборудование'),
      { target: { value: 'Холодильное оборудование' } },
    );
    fireEvent.mouseDown(dialog.querySelector('#priority') as HTMLElement);
    fireEvent.click(await screen.findByRole('option', { name: 'Высокий' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Что произошло'), {
      target: { value: 'Витрина не держит температуру' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать инцидент' }));

    await waitFor(() => expect(incidentPosts()).toHaveLength(1));
    expect(JSON.parse(incidentPosts()[0].data as string).storeId).toBe(STORE_ID);
    // модал закрыт, вкладка перезапрошена
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    await waitFor(() => expect(incidentGets()).toHaveLength(2));
  });
});

// Юнит-тесты экрана кабинета подрядчика /contractor (issue #223, итерация W6):
// обязательный фильтр contractorId=user.contractorId в каждом запросе (механика
// W4-2 — фронт ставит скоуп сам; бэк его же и форсирует, «contractor scope wins»),
// рендер строк по живым фикстурам W2-1, подсветка NEW/REOPENED «Ждёт назначения»
// (actionable-статусы подрядчика — панель назначения W6-4 в карточке), колонки
// «Магазин»/«Техник» (наряды подрядчика с нескольких магазинов и техников),
// фильтры status/overdueOnly с URL-sync, сброс, серверная пагинация 20/50,
// breach-метка SLA, ссылка номера в карточку, вкладки Наряды/Акты с ?tab=
// («Акты» — каркас до W6-5), пустые состояния, ошибка → «Повторить».
// Сеть не используется — pageAdapter отвечает по URL (pageAdapter W3-3).
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { notification } from 'antd';
import { MemoryRouter, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import type { CurrentUserView } from '../api';
import { AuthContext, type AuthContextValue } from '../app/authContext';
import { callsTo, installPageAdapter, type PageRoute, type RecordedRequest, type StubResponse } from '../test/pageAdapter';
import { ContractorWorkOrdersPage } from './ContractorWorkOrdersPage';
import list200 from '../api/fixtures/work-orders-200.json';
import equipment200 from '../api/fixtures/equipment-200.json';
import acts200 from '../api/fixtures/acts-200.json';
import actConfirm200 from '../api/fixtures/act-confirm-200.json';
import actConfirm409 from '../api/fixtures/act-confirm-409.json';

// showProblem зовёт статический notification.error — рендер тостов в тестах не нужен,
// проверяется только сам факт (конвенция notifications.test.ts).
vi.spyOn(notification, 'error').mockImplementation(() => undefined);

const CONTRACTOR_ID = '60000000-0000-0000-0000-000000000001';
const CONTRACTOR: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000012',
  username: 'cm-servis',
  fullName: 'Николай Прохоров',
  roles: ['CONTRACTOR_MANAGER'],
  networkId: null,
  storeId: null,
  contractorId: CONTRACTOR_ID,
};

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: list200 };
const EQUIPMENT_OK: StubResponse = { ok: true, data: equipment200 };
const ACTS_OK: StubResponse = { ok: true, data: acts200 };
const ACT_CONFIRM_OK: StubResponse = { ok: true, data: actConfirm200 };
const ACT_CONFIRM_409: StubResponse = { ok: false, status: 409, body: actConfirm409 };

const seen: RecordedRequest[] = [];

/** Маршруты страницы: список нарядов (очередь ответов — сценарии «ошибка → повтор»),
 *  справочник оборудования, вкладка «Акты» (W6-5): список + подтверждение. */
function installRoutes(listResponses: StubResponse[], actConfirmResponses: StubResponse[] = [ACT_CONFIRM_OK]): void {
  const routes: PageRoute[] = [
    { method: 'get', url: '/api/work-orders', responses: listResponses },
    { method: 'get', url: '/api/equipment', responses: [EQUIPMENT_OK] },
    { method: 'get', url: '/api/acts', responses: [ACTS_OK] },
    { method: 'post', url: '/api/acts/*', responses: actConfirmResponses },
  ];
  installPageAdapter(routes, seen);
}

const listCalls = (): RecordedRequest[] =>
  callsTo(seen, '/api/work-orders').filter((r) => r.method === 'get');
const actsGets = (): RecordedRequest[] =>
  callsTo(seen, '/api/acts').filter((r) => r.method === 'get');
const actConfirms = (): RecordedRequest[] =>
  callsTo(seen, '/api/acts').filter((r) => r.method === 'post');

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

function renderPage(initialEntry = '/contractor'): void {
  render(
    <AuthContext.Provider value={authValue(CONTRACTOR)}>
      <MemoryRouter initialEntries={[initialEntry]}>
        <ContractorWorkOrdersPage />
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

describe('ContractorWorkOrdersPage: рендер и обязательный скоуп подрядчика', () => {
  it('рендерит строки по фикстуре: номера-ссылки, статусы, приоритеты, магазин, оборудование, техник, SLA-метка', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(screen.getByText('WO-2026-000001')).toBeInTheDocument();
    // номер — ссылка в карточку /work-orders/:id
    expect(screen.getByRole('link', { name: 'WO-2026-000002' })).toHaveAttribute(
      'href',
      '/work-orders/a0000000-0000-0000-0000-000000000002',
    );
    // статусы: ASSIGNED → «Назначен», NEW → «Новый» + «Ждёт назначения»
    expect(screen.getByText('Назначен')).toBeInTheDocument();
    expect(screen.getByText('Новый')).toBeInTheDocument();
    // приоритеты: MEDIUM → «Средний», HIGH → «Высокий»
    expect(screen.getByText('Средний')).toBeInTheDocument();
    expect(screen.getByText('Высокий')).toBeInTheDocument();
    // магазин из агрегата списка (наряды подрядчика с нескольких магазинов)
    expect(screen.getByText('Альфа Ритейл — Тверская')).toBeInTheDocument();
    expect(screen.getByText('Альфа Ритейл — Химки')).toBeInTheDocument();
    // оборудование: имя (код) из справочника — у 000002 «Морозильная витрина»
    expect(screen.getByText('Морозильная витрина (ALFA-003-RF-01)')).toBeInTheDocument();
    // техник из агрегата списка; у NEW-наряда техника нет — «—»
    expect(screen.getByText('Алексей Морозов')).toBeInTheDocument();
    // у 000002 все три SLA-таймера нарушены — красная метка SLA
    expect(screen.getByText('SLA')).toBeInTheDocument();
    // оборудование справочника — один запрос на страницу (решение W2-1)
    expect(callsTo(seen, '/api/equipment')).toHaveLength(1);
  });

  it('каждый запрос списка несёт contractorId=user.contractorId; storeId фронт не подставляет', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();

    const calls = listCalls();
    expect(calls).toHaveLength(1);
    expect(calls[0].params).toEqual({ contractorId: CONTRACTOR_ID, page: 0, size: 20 });
  });

  it('NEW- и REOPENED-наряды подсвечены «Ждёт назначения» — actionable-статусы подрядчика', async () => {
    // В фикстуре W2-1 есть NEW (WO-1); REOPENED подставляем строкой (реальный статус
    // после reject директора, W5-5) — второй actionable-статус.
    const reopenedRow = {
      ...list200.content[0]!,
      id: 'a0000000-0000-0000-0000-000000000003',
      number: 'WO-2026-000003',
      status: 'REOPENED',
    };
    installRoutes([{ ok: true, data: { ...list200, content: [...list200.content, reopenedRow] } }]);

    renderPage();

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(screen.getAllByText('Ждёт назначения')).toHaveLength(2);
  });

  it('пустой результат — AntD Empty «Нарядов нет»', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }]);

    renderPage();

    expect(await screen.findByText('Нарядов нет')).toBeInTheDocument();
  });
});

describe('ContractorWorkOrdersPage: вкладки кабинета', () => {
  it('по умолчанию активна вкладка «Наряды» (list грузится, tab в URL не пишется)', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(screen.getByRole('tab', { name: 'Наряды', selected: true })).toBeInTheDocument();
    expect(lastSearch).toBe('');
  });

  it('вкладка «Акты» (?tab=acts, W6-5): GET /api/acts с contractorId, список нарядов не грузится', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }]);

    renderPage('/contractor?tab=acts');

    expect(await screen.findByText('ACT-2026-000003')).toBeInTheDocument();
    expect(actsGets()).toHaveLength(1);
    expect(actsGets()[0]!.params).toEqual({
      contractorId: CONTRACTOR_ID,
      page: 0,
      size: 20,
    });
    expect(listCalls()).toHaveLength(0);
    expect(lastSearch).toBe('?tab=acts');
  });

  it('переключение вкладки «Наряды» ← «Акты» — ?tab= стирается, список нарядов запрашивается', async () => {
    installRoutes([LIST_OK]);

    renderPage('/contractor?tab=acts');
    expect(await screen.findByText('ACT-2026-000003')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(0);

    fireEvent.click(screen.getByRole('tab', { name: 'Наряды' }));

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(1);
    expect(lastSearch).toBe('');
  });

  it('мусор в deep-link tab игнорируется — вкладка «Наряды» и запрос списка', async () => {
    installRoutes([LIST_OK]);

    renderPage('/contractor?tab=GARBAGE');

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(1);
  });
});

describe('ContractorWorkOrdersPage: фильтры и URL-sync', () => {
  it('выбор статуса — запрос со status=ASSIGNED и contractorId, сброс страницы, фильтр в URL', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    await screen.findByText('WO-2026-000002');

    // AntD Select открывается по mousedown; опция выбирается по click (virtual={false}).
    // combobox в DOM два — селект фильтра и пагинационный showSizeChanger; первый — фильтр.
    const selects = screen.getAllByRole('combobox');
    fireEvent.mouseDown(selects[0]!);
    fireEvent.click(await screen.findByText('Назначен', { selector: '.ant-select-item-option-content' }));

    await waitFor(() => expect(lastSearch).toBe('?status=ASSIGNED'));
    await waitFor(() =>
      expect(listCalls()[1]!.params).toEqual({
        contractorId: CONTRACTOR_ID,
        status: 'ASSIGNED',
        page: 0,
        size: 20,
      }),
    );
  });

  it('overdueOnly → запрос с overdueOnly=true и contractorId; фильтр в URL', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    await screen.findByText('WO-2026-000002');

    fireEvent.click(screen.getByLabelText('Только просроченные'));

    await waitFor(() => expect(lastSearch).toBe('?overdueOnly=true'));
    await waitFor(() =>
      expect(listCalls()[1]!.params).toEqual({
        contractorId: CONTRACTOR_ID,
        overdueOnly: true,
        page: 0,
        size: 20,
      }),
    );
  });

  it('«Сбросить» — URL очищен, следующий запрос без фильтров', async () => {
    installRoutes([LIST_OK]);

    renderPage('/contractor?status=ASSIGNED&overdueOnly=true');

    await screen.findByText('WO-2026-000002');
    expect(listCalls()[0]!.params).toEqual({
      contractorId: CONTRACTOR_ID,
      status: 'ASSIGNED',
      overdueOnly: true,
      page: 0,
      size: 20,
    });

    fireEvent.click(screen.getByRole('button', { name: 'Сбросить' }));

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(lastSearch).toBe('');
    expect(listCalls()[1]!.params).toEqual({ contractorId: CONTRACTOR_ID, page: 0, size: 20 });
  });

  it('пагинация 20/50 — size=50 в URL и в запросе', async () => {
    installRoutes([LIST_OK]);

    renderPage();

    await screen.findByText('WO-2026-000002');

    fireEvent.mouseDown(screen.getAllByRole('combobox')[1]!);
    fireEvent.click(await screen.findByText('50 / page'));

    await waitFor(() => expect(lastSearch).toBe('?size=50'));
    await waitFor(() =>
      expect(listCalls()[1]!.params).toEqual({ contractorId: CONTRACTOR_ID, page: 0, size: 50 }),
    );
  });
});

describe('ContractorWorkOrdersPage: ошибки и обновление', () => {
  it('ошибка загрузки → Result «Повторить» → повторный запрос успешен', async () => {
    installRoutes([{ ok: false, status: 500, body: { title: 'Internal Server Error' } }, LIST_OK]);

    renderPage();

    expect(await screen.findByText('Не удалось загрузить наряды')).toBeInTheDocument();
    expect(vi.mocked(notification.error)).toHaveBeenCalled();

    fireEvent.click(screen.getByRole('button', { name: 'Повторить' }));

    expect(await screen.findByText('WO-2026-000002')).toBeInTheDocument();
    expect(listCalls()).toHaveLength(2);
  });

  it('«Обновить» — повторный запрос того же состояния', async () => {
    installRoutes([LIST_OK, LIST_OK]);

    renderPage();

    await screen.findByText('WO-2026-000002');

    fireEvent.click(screen.getByRole('button', { name: 'Обновить' }));

    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(listCalls()[1]!.params).toEqual({ contractorId: CONTRACTOR_ID, page: 0, size: 20 });
  });
});

describe('ContractorWorkOrdersPage: вкладка «Акты» (W6-5)', () => {
  it('рендерит акты по фикстуре: номер-ссылка, сумма, статус-тег, confirmedAt «—», кнопка подтверждения на DRAFT', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }]);

    renderPage('/contractor?tab=acts');

    expect(await screen.findByText('ACT-2026-000003')).toBeInTheDocument();
    // номер акта — ссылка в карточку наряда
    expect(screen.getByRole('link', { name: 'ACT-2026-000003' })).toHaveAttribute(
      'href',
      expect.stringContaining('/work-orders/'),
    );
    // сумма + валюта из фикстуры (акт DRAFT — сумма 0)
    expect(screen.getByText('0 RUB')).toBeInTheDocument();
    expect(screen.getByText('Черновик')).toBeInTheDocument();
    expect(screen.getByText('—')).toBeInTheDocument(); // confirmedAt пустой
    expect(screen.getByRole('button', { name: 'Подтвердить акт' })).toBeInTheDocument();
    expect(screen.getByText('Всего актов: 1')).toBeInTheDocument();
  });

  it('пустой список актов — Empty с подсказкой (на свежем томе актов нет до приёмки)', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }]);
    const routes: PageRoute[] = [
      { method: 'get', url: '/api/acts', responses: [{ ok: true, data: EMPTY_PAGE }] },
    ];
    // перезатираем адаптер: только акты (нарядов не запрашиваем на вкладке актов)
    seen.length = 0;
    installPageAdapter(routes, seen);

    renderPage('/contractor?tab=acts');

    expect(await screen.findByText(/Актов нет/)).toBeInTheDocument();
    expect(actsGets()).toHaveLength(1);
    expect(actsGets()[0]!.params).toEqual({ contractorId: CONTRACTOR_ID, page: 0, size: 20 });
  });

  it('подтверждение акта: модал с суммой, пусто → POST {} 200 → refetch вкладки', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }]);

    renderPage('/contractor?tab=acts');

    fireEvent.click(await screen.findByRole('button', { name: 'Подтвердить акт' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/Подтвердить акт ACT-2026-000003/)).toBeInTheDocument();
    // сумма акта 0 → предзаполнения нет (0 не подставляется); отправится {}
    fireEvent.click(within(dialog).getByRole('button', { name: 'Подтвердить' }));

    await waitFor(() => expect(actConfirms()).toHaveLength(1));
    expect(actConfirms()[0]!.url).toBe(`/api/acts/${acts200.content[0]!.id}/confirm`);
    expect(JSON.parse(actConfirms()[0]!.data as string)).toEqual({});
    // успех → закрытие модала + refetch вкладки актов
    await waitFor(() => expect(actsGets()).toHaveLength(2));
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('409 на подтверждении (гонка: акт уже CONFIRMED) — showProblem, модал открыт', async () => {
    installRoutes([{ ok: true, data: EMPTY_PAGE }], [ACT_CONFIRM_409]);

    renderPage('/contractor?tab=acts');

    fireEvent.click(await screen.findByRole('button', { name: 'Подтвердить акт' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Подтвердить' }));

    await waitFor(() => expect(actConfirms()).toHaveLength(1));
    // showProblem — в catch-цепочке после отклонения адаптера: ждём тост
    await waitFor(() => expect(vi.mocked(notification.error)).toHaveBeenCalled());
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('смена вкладки «Наряды» ← «Акты» перезапрашивает список актов (без стагнации смонтированной панели)', async () => {
    installRoutes([LIST_OK]);

    renderPage('/contractor?tab=acts');
    await screen.findByText('ACT-2026-000003');
    expect(actsGets()).toHaveLength(1);

    fireEvent.click(screen.getByRole('tab', { name: 'Наряды' }));
    await waitFor(() => expect(listCalls()).toHaveLength(1));

    fireEvent.click(screen.getByRole('tab', { name: 'Акты' }));
    await waitFor(() => expect(actsGets()).toHaveLength(2));
  });
});

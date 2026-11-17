// Юнит-тесты страницы «ППР-планы» (issue W3-8): рендер по живой фикстуре W3-2
// (название/периодичность-тег/equipmentKind/сеть/длительность/nextDueAt/isActive),
// серверная пагинация, форма (сеть/имя/периодичность/тип оборудования/длительность/
// SLA/чек-лист Form.List/nextDueAt), генерация нарядов (origin=PM) с переходом на
// список нарядов, архивация и ветка 400.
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
import { PmPlansPage } from './PmPlansPage';
import pm200 from '../api/fixtures/pm-plans-200.json';
import pm400 from '../api/fixtures/pm-plans-400-validation.json';
import generate200 from '../api/fixtures/pm-plan-generate-200.json';
import networks200 from '../api/fixtures/networks-200.json';
import sla200 from '../api/fixtures/sla-policies-200.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const ALPHA_ID = '10000000-0000-0000-0000-000000000001';
const FIRST_ID = '75000000-0000-0000-0000-000000000001';
const SLA_MEDIUM_ID = '70000000-0000-0000-0000-000000000003';

const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: pm200 };
const NETWORKS_OK: StubResponse = { ok: true, data: networks200 };
const SLA_OK: StubResponse = { ok: true, data: sla200 };

let seen: RecordedRequest[] = [];
let lastSearch = '';

function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher/pm-plans'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <PmPlansPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

function pageRoutes(options: {
  plans?: StubResponse | StubResponse[];
  mutations?: PageRoute[];
}): PageRoute[] {
  const plans = options.plans ?? LIST_OK;
  return [
    { method: 'get', url: '/api/pm-plans*', responses: Array.isArray(plans) ? plans : [plans] },
    { method: 'get', url: '/api/networks*', responses: [NETWORKS_OK] },
    { method: 'get', url: '/api/sla-policies*', responses: [SLA_OK] },
    ...(options.mutations ?? []),
  ];
}

function planCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/pm-plans');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return planCalls('get');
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

describe('PmPlansPage: рендер по фикстуре W3-2', () => {
  it('рендерит название, периодичность, equipmentKind, сеть, длительность, nextDueAt, isActive; старт — page=0&size=20', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage();

    expect(await screen.findByText('Ежемесячное ППР холодильного оборудования')).toBeInTheDocument();
    expect(screen.getByText('Квартальный ППР вентиляции и кондиционирования')).toBeInTheDocument();
    // периодичность-теги
    expect(screen.getByText('Ежемесячно')).toBeInTheDocument();
    expect(screen.getByText('Ежеквартально')).toBeInTheDocument();
    // equipmentKind (id → подпись)
    expect(screen.getByText('Холодильное')).toBeInTheDocument();
    expect(screen.getByText('Климатическое')).toBeInTheDocument();
    // сеть (id → имя)
    expect(screen.getByText('Альфа Ритейл')).toBeInTheDocument();
    expect(screen.getByText('Бета Март')).toBeInTheDocument();
    // длительность
    expect(screen.getByText('3 ч')).toBeInTheDocument();
    expect(screen.getByText('2 ч')).toBeInTheDocument();
    // nextDueAt
    expect(screen.getAllByText(/05\.12\.2026/).length).toBeGreaterThan(0);
    // обе активны
    expect(screen.getAllByText('Активен')).toHaveLength(2);
    expect(screen.getByText('Всего планов ППР: 2')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «Планы ППР не найдены»', async () => {
    installPageAdapter(pageRoutes({ plans: { ok: true, data: EMPTY_PAGE } }), seen);

    renderPage();

    expect(await screen.findByText('Планы ППР не найдены')).toBeInTheDocument();
  });
});

describe('PmPlansPage: пагинация', () => {
  it('size=1 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(pageRoutes({}), seen);

    renderPage('/dispatcher/pm-plans?size=1');

    expect(await screen.findByText('Всего планов ППР: 2')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 1 });
    });
    expect(lastSearch).toBe('?page=1&size=1');
  });
});

describe('PmPlansPage: создание плана', () => {
  it('пустой сабмит — валидация (сеть/название/периодичность), POST нет', async () => {
    installPageAdapter(
      pageRoutes({ mutations: [{ method: 'post', url: '/api/pm-plans', responses: [LIST_OK] }] }),
      seen,
    );

    renderPage();
    await screen.findByText('Ежемесячное ППР холодильного оборудования');
    fireEvent.click(screen.getByRole('button', { name: '+ План' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Сеть обязательна')).toBeInTheDocument();
    expect(await within(dialog).findByText('Название обязательно')).toBeInTheDocument();
    expect(await within(dialog).findByText('Периодичность обязательна')).toBeInTheDocument();
    expect(planCalls('post')).toHaveLength(0);
  });

  it('успех — POST с телом контракта (чек-лист Form.List), тост, список перечитан', async () => {
    const created = {
      id: '75000000-0000-0000-0000-0000000000ff',
      networkId: ALPHA_ID,
      name: 'Новый план',
      kind: 'MONTHLY',
      durationHours: 3,
      checklistTemplate: [{ id: 'check1', label: 'Пункт 1' }],
      isActive: true,
      createdAt: '2026-11-17T10:00:00Z',
    };
    installPageAdapter(
      pageRoutes({
        mutations: [{ method: 'post', url: '/api/pm-plans', responses: [{ ok: true, data: created }] }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('Ежемесячное ППР холодильного оборудования');
    fireEvent.click(screen.getByRole('button', { name: '+ План' }));
    const dialog = await screen.findByRole('dialog');
    // сеть
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл' }));
    fireEvent.change(within(dialog).getByPlaceholderText(/Например: Ежемесячное ППР/), {
      target: { value: 'Новый план' },
    });
    // периодичность
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Ежемесячно' }));
    // длительность
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[0], { target: { value: '3' } });
    // чек-лист: один пункт
    fireEvent.click(within(dialog).getByRole('button', { name: '+ Пункт' }));
    fireEvent.change(within(dialog).getAllByPlaceholderText('Идентификатор')[0], {
      target: { value: 'check1' },
    });
    fireEvent.change(within(dialog).getAllByPlaceholderText('Текст пункта чек-листа')[0], {
      target: { value: 'Пункт 1' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(planCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(planCalls('post')[0].data))).toEqual({
      networkId: ALPHA_ID,
      name: 'Новый план',
      kind: 'MONTHLY',
      durationHours: 3,
      checklistTemplate: [{ id: 'check1', label: 'Пункт 1' }],
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('План ППР создан'));
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 400-фикстура — инлайн-ошибки полей (errors[])', async () => {
    installPageAdapter(
      pageRoutes({
        mutations: [{ method: 'post', url: '/api/pm-plans', responses: [{ ok: false, status: 400, body: pm400 }] }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('Ежемесячное ППР холодильного оборудования');
    fireEvent.click(screen.getByRole('button', { name: '+ План' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Альфа Ритейл' }));
    fireEvent.change(within(dialog).getByPlaceholderText(/Например: Ежемесячное ППР/), {
      target: { value: 'X' },
    });
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[1]);
    fireEvent.click(await screen.findByRole('option', { name: 'Ежемесячно' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(planCalls('post')).toHaveLength(1));
    await waitFor(() => expect(screen.getAllByText('must not be blank')).toHaveLength(2));
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

describe('PmPlansPage: редактирование и архивация', () => {
  it('«Изменить» — форма предзаполнена (вкл. чек-лист), PATCH с полным телом, список перечитан', async () => {
    const plan = pm200.content[0];
    installPageAdapter(
      pageRoutes({
        mutations: [
          {
            method: 'patch',
            url: `/api/pm-plans/${FIRST_ID}`,
            responses: [{ ok: true, data: { ...plan, name: 'Ежемесячное ППР (2)' } }],
          },
        ],
      }),
      seen,
    );

    renderPage();
    await screen.findByText(plan.name);
    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByPlaceholderText(/Например: Ежемесячное ППР/)).toHaveValue(plan.name);
    // чек-лист предзаполнен (3 пункта — значения полей ввода)
    expect(within(dialog).getAllByDisplayValue('Чистка конденсатора').length).toBeGreaterThan(0);

    fireEvent.change(within(dialog).getByPlaceholderText(/Например: Ежемесячное ППР/), {
      target: { value: 'Ежемесячное ППР (2)' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(planCalls('patch')).toHaveLength(1));
    const body = JSON.parse(String(planCalls('patch')[0].data));
    expect(body).toMatchObject({
      networkId: ALPHA_ID,
      name: 'Ежемесячное ППР (2)',
      kind: 'MONTHLY',
      equipmentKind: 'REFRIGERATION',
      durationHours: 3,
      slaPolicyId: SLA_MEDIUM_ID,
    });
    // чек-лист сохранён без потерь
    expect(body.checklistTemplate).toEqual(plan.checklistTemplate);
    // nextDueAt — тот же момент (ISO, мс)
    expect(body.nextDueAt).toBe('2026-12-05T19:00:18.014Z');
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('План ППР изменён'));
    expect(listCalls()).toHaveLength(2);
  });

  it('архивация — POST archive, тост, статус «Архив» после перечитывания', async () => {
    const archivedPage = {
      ...pm200,
      content: pm200.content.map((p) => (p.id === FIRST_ID ? { ...p, isActive: false } : p)),
    };
    installPageAdapter(
      pageRoutes({
        plans: [LIST_OK, { ok: true, data: archivedPage }],
        mutations: [
          {
            method: 'post',
            url: `/api/pm-plans/${FIRST_ID}/archive`,
            responses: [{ ok: true, data: { ...pm200.content[0], isActive: false } }],
          },
        ],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('Ежемесячное ППР холодильного оборудования');
    fireEvent.click(
      screen.getByRole('button', { name: `Архивировать план ${pm200.content[0].name}` }),
    );
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(planCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith(
        `План «${pm200.content[0].name}» архивирован`,
      ),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(await screen.findByText('Архив')).toBeInTheDocument();
  });
});

describe('PmPlansPage: генерация нарядов (origin=PM)', () => {
  it('«Сгенерировать наряды» — Popconfirm → POST generate → тост с количеством → переход на /dispatcher?origin=PM', async () => {
    installPageAdapter(
      pageRoutes({
        mutations: [
          {
            method: 'post',
            url: `/api/pm-plans/${FIRST_ID}/generate`,
            responses: [{ ok: true, data: generate200 }],
          },
        ],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('Ежемесячное ППР холодильного оборудования');

    fireEvent.click(
      screen.getByRole('button', { name: `Сгенерировать наряды ${pm200.content[0].name}` }),
    );
    fireEvent.click(await screen.findByRole('button', { name: 'Сгенерировать' }));

    await waitFor(() => expect(planCalls('post')).toHaveLength(1));
    expect(planCalls('post')[0].url).toBe(`/api/pm-plans/${FIRST_ID}/generate`);
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith(
        `Сгенерировано нарядов: ${generate200.length}`,
      ),
    );
    // переход к списку нарядов с фильтром origin=PM
    await waitFor(() => expect(lastSearch).toBe('?origin=PM'));
  });
});

// Юнит-тесты страницы «SLA-политики» (issue W3-7): рендер по живой фикстуре W3-2
// (код/название/приоритет/три порога в чч:мм/рабочие часы/статус), серверная пагинация,
// форма (пороги ≥1, priority-селект, workingHours JSON), создание/редактирование,
// архивация с веткой 409 (активные ППР-планы) и 400 (валидация).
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
import { SlaPoliciesPage } from './SlaPoliciesPage';
import sla200 from '../api/fixtures/sla-policies-200.json';
import sla400 from '../api/fixtures/sla-policies-400-validation.json';
import sla409 from '../api/fixtures/sla-policies-409-active-plans.json';

vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const FIRST_ID = '70000000-0000-0000-0000-000000000001';
const EMPTY_PAGE = { content: [], page: 0, size: 20, totalElements: 0, totalPages: 0 };
const LIST_OK: StubResponse = { ok: true, data: sla200 };

let seen: RecordedRequest[] = [];
let lastSearch = '';

function LocationProbe(): null {
  const { search } = useLocation();
  lastSearch = search;
  return null;
}

function renderPage(initialEntry = '/dispatcher/sla-policies'): void {
  render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <SlaPoliciesPage />
      <LocationProbe />
    </MemoryRouter>,
  );
}

function pageRoutesWith(mutation?: PageRoute): PageRoute[] {
  const routes: PageRoute[] = [{ method: 'get', url: '/api/sla-policies*', responses: [LIST_OK] }];
  if (mutation) {
    routes.push(mutation);
  }
  return routes;
}

function slaCalls(method?: string): RecordedRequest[] {
  const calls = callsTo(seen, '/api/sla-policies');
  return method ? calls.filter((call) => call.method === method) : calls;
}

function listCalls(): RecordedRequest[] {
  return slaCalls('get');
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

/** Заполнить обязательные поля формы (без workingHours). */
async function fillRequired(
  dialog: HTMLElement,
  values: { code: string; name: string; priority: string; reaction: number; arrival: number; resolution: number },
): Promise<void> {
  fireEvent.change(within(dialog).getByPlaceholderText('Например: SLA-HIGH'), {
    target: { value: values.code },
  });
  fireEvent.change(within(dialog).getByPlaceholderText(/Например: Высокий/), {
    target: { value: values.name },
  });
  // выпадающий список AntD — в портал document.body, опцию ищем глобально
  fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[0]);
  fireEvent.click(await screen.findByRole('option', { name: values.priority }));
  const [reaction, arrival, resolution] = within(dialog).getAllByRole('spinbutton');
  fireEvent.change(reaction, { target: { value: String(values.reaction) } });
  fireEvent.change(arrival, { target: { value: String(values.arrival) } });
  fireEvent.change(resolution, { target: { value: String(values.resolution) } });
}

describe('SlaPoliciesPage: рендер по фикстуре W3-2', () => {
  it('рендерит код, название, приоритет-тег, пороги (чч:мм), рабочие часы и статус; старт — page=0&size=20', async () => {
    installPageAdapter(pageRoutesWith(), seen);

    renderPage();

    expect(await screen.findByText('SLA-CRITICAL')).toBeInTheDocument();
    expect(
      screen.getByText('Критический (реакция 15м / прибытие 1ч / устранение 4ч)'),
    ).toBeInTheDocument();
    // приоритет-теги
    expect(screen.getAllByText('Критический')).toHaveLength(1);
    expect(screen.getAllByText('Высокий')).toHaveLength(1);
    // пороги в чч:мм (уникальные значения)
    expect(screen.getByText('00:15')).toBeInTheDocument(); // CRITICAL reaction
    expect(screen.getByText('72:00')).toBeInTheDocument(); // LOW resolution
    // рабочие часы не заданы → «—» ×4
    expect(screen.getAllByText('—')).toHaveLength(4);
    expect(screen.getAllByText('Активна')).toHaveLength(4);
    expect(screen.getByText('Всего SLA-политик: 4')).toBeInTheDocument();
    expect(listCalls()[0].params).toEqual({ page: 0, size: 20 });
  });

  it('пустой результат — AntD Empty «SLA-политики не найдены»', async () => {
    installPageAdapter(
      [{ method: 'get', url: '/api/sla-policies*', responses: [{ ok: true, data: EMPTY_PAGE }] }],
      seen,
    );

    renderPage();

    expect(await screen.findByText('SLA-политики не найдены')).toBeInTheDocument();
  });
});

describe('SlaPoliciesPage: пагинация', () => {
  it('size=2 из URL honored; клик по странице 2 — запрос page=1', async () => {
    installPageAdapter(
      [{ method: 'get', url: '/api/sla-policies*', responses: [LIST_OK, LIST_OK] }],
      seen,
    );

    renderPage('/dispatcher/sla-policies?size=2');

    expect(await screen.findByText('Всего SLA-политик: 4')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('listitem', { name: '2' }));

    await waitFor(() => {
      expect(listCalls()[1]?.params).toEqual({ page: 1, size: 2 });
    });
    expect(lastSearch).toBe('?page=1&size=2');
  });
});

describe('SlaPoliciesPage: создание SLA-политики', () => {
  it('пустой сабмит — валидация обязательных полей, POST нет', async () => {
    installPageAdapter(
      pageRoutesWith({ method: 'post', url: '/api/sla-policies', responses: [LIST_OK] }),
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getByRole('button', { name: '+ Политика' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Код обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Название обязательно')).toBeInTheDocument();
    expect(await within(dialog).findByText('Приоритет обязателен')).toBeInTheDocument();
    expect(await within(dialog).findByText('Время реакции обязательно')).toBeInTheDocument();
    expect(slaCalls('post')).toHaveLength(0);
  });

  it('порог < 1 — «Не меньше 1», POST нет', async () => {
    installPageAdapter(
      pageRoutesWith({ method: 'post', url: '/api/sla-policies', responses: [LIST_OK] }),
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getByRole('button', { name: '+ Политика' }));
    const dialog = await screen.findByRole('dialog');
    await fillRequired(dialog, {
      code: 'SLA-X',
      name: 'Тест',
      priority: 'Высокий',
      reaction: 0,
      arrival: 60,
      resolution: 240,
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Не меньше 1')).toBeInTheDocument();
    expect(slaCalls('post')).toHaveLength(0);
  });

  it('успех — POST с телом контракта (пороги, без workingHours), тост, список перечитан', async () => {
    const created = {
      id: '70000000-0000-0000-0000-0000000000ff',
      code: 'SLA-X',
      name: 'Тест',
      priority: 'HIGH',
      reactionMinutes: 30,
      arrivalMinutes: 120,
      resolutionMinutes: 480,
      status: 'ACTIVE',
    };
    installPageAdapter(
      pageRoutesWith({
        method: 'post',
        url: '/api/sla-policies',
        responses: [{ ok: true, data: created }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getByRole('button', { name: '+ Политика' }));
    const dialog = await screen.findByRole('dialog');
    await fillRequired(dialog, {
      code: 'SLA-X',
      name: 'Тест',
      priority: 'Высокий',
      reaction: 30,
      arrival: 120,
      resolution: 480,
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(slaCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(slaCalls('post')[0].data))).toEqual({
      code: 'SLA-X',
      name: 'Тест',
      priority: 'HIGH',
      reactionMinutes: 30,
      arrivalMinutes: 120,
      resolutionMinutes: 480,
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('SLA-политика создана'));
    expect(listCalls()).toHaveLength(2);
  });

  it('workingHours — валидный JSON-объект уходит в теле', async () => {
    installPageAdapter(
      pageRoutesWith({
        method: 'post',
        url: '/api/sla-policies',
        responses: [{ ok: true, data: { ...sla200.content[0], workingHours: { days: ['MO'] } } }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getByRole('button', { name: '+ Политика' }));
    const dialog = await screen.findByRole('dialog');
    await fillRequired(dialog, {
      code: 'SLA-Y',
      name: 'Тест',
      priority: 'Низкий',
      reaction: 60,
      arrival: 120,
      resolution: 240,
    });
    fireEvent.change(within(dialog).getByPlaceholderText(/\{"days"/), {
      target: { value: '{"days":["MO"]}' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(slaCalls('post')).toHaveLength(1));
    expect(JSON.parse(String(slaCalls('post')[0].data)).workingHours).toEqual({ days: ['MO'] });
  });

  it('workingHours — некорректный JSON → ошибка поля, POST нет', async () => {
    installPageAdapter(
      pageRoutesWith({ method: 'post', url: '/api/sla-policies', responses: [LIST_OK] }),
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getByRole('button', { name: '+ Политика' }));
    const dialog = await screen.findByRole('dialog');
    await fillRequired(dialog, {
      code: 'SLA-Z',
      name: 'Тест',
      priority: 'Низкий',
      reaction: 60,
      arrival: 120,
      resolution: 240,
    });
    fireEvent.change(within(dialog).getByPlaceholderText(/\{"days"/), {
      target: { value: 'not-json' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    expect(await within(dialog).findByText('Некорректный JSON')).toBeInTheDocument();
    expect(slaCalls('post')).toHaveLength(0);
  });

  it('живая 400-фикстура — инлайн-ошибки полей (errors[])', async () => {
    installPageAdapter(
      pageRoutesWith({
        method: 'post',
        url: '/api/sla-policies',
        responses: [{ ok: false, status: 400, body: sla400 }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getByRole('button', { name: '+ Политика' }));
    const dialog = await screen.findByRole('dialog');
    await fillRequired(dialog, {
      code: 'SLA-BAD',
      name: 'Тест',
      priority: 'Низкий',
      reaction: 60,
      arrival: 120,
      resolution: 240,
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(slaCalls('post')).toHaveLength(1));
    await waitFor(() => expect(screen.getAllByText('must not be blank')).toHaveLength(2));
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });
});

describe('SlaPoliciesPage: редактирование и архивация', () => {
  it('«Изменить» — форма предзаполнена, PATCH с полным телом, список перечитан', async () => {
    installPageAdapter(
      pageRoutesWith({
        method: 'patch',
        url: `/api/sla-policies/${FIRST_ID}`,
        responses: [{ ok: true, data: { ...sla200.content[0], name: 'Критический (обновлён)' } }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getAllByRole('button', { name: 'Изменить' })[0]);

    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByPlaceholderText('Например: SLA-HIGH')).toHaveValue('SLA-CRITICAL');
    expect(within(dialog).getAllByRole('spinbutton')[0]).toHaveValue('15');

    fireEvent.change(within(dialog).getByPlaceholderText(/Например: Высокий/), {
      target: { value: 'Критический (обновлён)' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сохранить' }));

    await waitFor(() => expect(slaCalls('patch')).toHaveLength(1));
    expect(JSON.parse(String(slaCalls('patch')[0].data))).toEqual({
      code: 'SLA-CRITICAL',
      name: 'Критический (обновлён)',
      priority: 'CRITICAL',
      reactionMinutes: 15,
      arrivalMinutes: 60,
      resolutionMinutes: 240,
    });
    await waitFor(() => expect(antdMessage.success).toHaveBeenCalledWith('SLA-политика изменена'));
    expect(listCalls()).toHaveLength(2);
  });

  it('живая 409-фикстура (активные ППР-планы) — тост problem+json, список не перечитывается', async () => {
    installPageAdapter(
      pageRoutesWith({
        method: 'post',
        url: `/api/sla-policies/${FIRST_ID}/archive`,
        responses: [{ ok: false, status: 409, body: sla409 }],
      }),
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getByRole('button', { name: 'Архивировать SLA-политику SLA-CRITICAL' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(slaCalls('post')).toHaveLength(1));
    await waitFor(() => expect(notification.error).toHaveBeenCalled());
    const config = vi.mocked(notification.error).mock.calls[0]?.[0];
    expect(String(config?.description)).toContain('активных ППР-планов');
    expect(listCalls()).toHaveLength(1);
  });

  it('успешная архивация — POST archive, тост, статус «Архив» после перечитывания', async () => {
    const archivedPage = {
      ...sla200,
      content: sla200.content.map((p) => (p.id === FIRST_ID ? { ...p, status: 'ARCHIVED' } : p)),
    };
    installPageAdapter(
      [
        { method: 'get', url: '/api/sla-policies*', responses: [LIST_OK, { ok: true, data: archivedPage }] },
        {
          method: 'post',
          url: `/api/sla-policies/${FIRST_ID}/archive`,
          responses: [{ ok: true, data: { ...sla200.content[0], status: 'ARCHIVED' } }],
        },
      ],
      seen,
    );

    renderPage();
    await screen.findByText('SLA-CRITICAL');
    fireEvent.click(screen.getByRole('button', { name: 'Архивировать SLA-политику SLA-CRITICAL' }));
    fireEvent.click(await screen.findByRole('button', { name: 'Архивировать' }));

    await waitFor(() => expect(slaCalls('post')).toHaveLength(1));
    await waitFor(() =>
      expect(antdMessage.success).toHaveBeenCalledWith(
        'SLA-политика «Критический (реакция 15м / прибытие 1ч / устранение 4ч)» архивирована',
      ),
    );
    await waitFor(() => expect(listCalls()).toHaveLength(2));
    expect(await screen.findByText('Архив')).toBeInTheDocument();
  });
});

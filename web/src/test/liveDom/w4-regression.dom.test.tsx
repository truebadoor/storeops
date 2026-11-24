// Живой DOM-регресс W4 (кабинет техника, issue #172 → покрытие liveDom по команде
// владельца 2026-11-21 «добавь W4 и W5 во все тесты»). Запускается только раннером
// (`bash scripts/dom-regression.sh`, STOREOPS_LIVE=1 + STOREOPS_CORE_URL, чистый стенд
// после W3-сьюта — сид-наряды WO-2/WO-3 им не трогаются). Идёт после W3: WO-2
// расходуется (acknowledge → en-route → чек-ин → выполнение работ → submit), WO-3
// остаётся SUBMITTED (read-only/роли).
//
// Гео в jsdom: navigator.geolocation отсутствует — ветка ошибки панели W4-3
// («Геолокация не поддерживается…», запрос не отправляется) — позитив DOM-теста;
// успех чек-ина — API-помощник координатами магазина (механика рансбука W4 §3.4).
// Фото — File через скрытый input AntD Upload (механика VisitExecutionPanel.test).
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { http } from '../../api/http';
import { clearToken } from '../../api/token';
import {
  DEMO_PASSWORD,
  expectMessage,
  installLiveHttp,
  liveErrorMessages,
  liveProblems,
  liveMessages,
  loginAt,
  resetLiveCapture,
  tableRows,
} from './harness';
// node-only хелпер (form-data/Buffer) — из node-модуля харнесса (#237)
import { postPhotoMultipart } from './harness.node';

const LIVE = import.meta.env.VITE_STOREOPS_LIVE === '1';
const CORE = import.meta.env.VITE_STOREOPS_CORE_URL ?? '';

const WO2 = 'WO-2026-000002';
const WO3 = 'WO-2026-000003';

/** Минимальный API-клиент на стенд под сид-пользователем (пролог/подстраховка). */
async function apiLogin(username: string): Promise<string> {
  const response = await fetch(`${CORE}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password: DEMO_PASSWORD }),
  });
  if (!response.ok) throw new Error(`login ${username} → HTTP ${response.status}`);
  return ((await response.json()) as { token: string }).token;
}

async function apiJson(token: string, method: string, path: string, body?: unknown): Promise<Record<string, unknown>> {
  const response = await fetch(`${CORE}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${token}`,
      ...(body ? { 'Content-Type': 'application/json' } : {}),
    },
    ...(body ? { body: JSON.stringify(body) } : {}),
  });
  if (!response.ok) throw new Error(`${method} ${path} → HTTP ${response.status}`);
  return (await response.json()) as Record<string, unknown>;
}

/** Открыть карточку наряда из списка текущего кабинета (перечитывание после curl). */
async function openCard(number: string): Promise<void> {
  await waitFor(() => expect(document.body.textContent).toContain(number), { timeout: 10_000 });
  fireEvent.click(screen.getByRole('link', { name: number }));
  await waitFor(() => expect(document.body.textContent).toContain('Назад к списку'), {
    timeout: 10_000,
  });
  await waitFor(() => expect(document.body.textContent).toContain(number), { timeout: 10_000 });
}

/** Перечитать карточку после curl-операций: если мы уже на карточке — «Назад к списку»
 *  и повторное открытие (curl-мутации UI-состояние не обновляют, урок W2-4). */
async function reopenCard(number: string): Promise<void> {
  if ((document.body.textContent ?? '').includes('Назад к списку')) {
    fireEvent.click(screen.getByRole('button', { name: 'Назад к списку' }));
    await waitFor(() => expect(screen.getByRole('link', { name: number })).toBeInTheDocument(), {
      timeout: 10_000,
    });
  }
  await openCard(number);
}

describe.skipIf(!LIVE)('W4 · живой DOM-регресс (кабинет техника)', () => {
  beforeAll(async () => {
    if (!LIVE) return;
    if (!CORE) throw new Error('STOREOPS_CORE_URL не задан — запускать через scripts/dom-regression.sh');
    installLiveHttp(CORE);
    // Preflight: у tech-servis-1 ровно два сид-наряда (WO-2 ASSIGNED, WO-3 SUBMITTED).
    const token = await apiLogin('tech-servis-1');
    const page = await apiJson(token, 'GET', '/api/work-orders?technicianId=80000000-0000-0000-0000-000000000015&size=50');
    const numbers = (page.content as Array<{ number: string }>).map((o) => o.number).sort();
    expect(numbers).toEqual([WO2, WO3]);
  });

  afterAll(() => {
    http.defaults.adapter = undefined;
  });

  beforeEach(() => resetLiveCapture());
  afterEach(() => clearToken());

  it('Фаза W4-1: «Мои наряды» — скоуп, фильтры, пустое состояние', async () => {
    await loginAt('/technician', 'tech-servis-1');
    // «Мои наряды» дублируется (пункт меню + заголовок страницы) — проверяем наличие
    expect((await screen.findAllByText('Мои наряды')).length).toBeGreaterThan(0);
    // Список грузится асинхронно после монтирования layout — ждём строки с ретраем
    // (первый прогон: Empty-таблица в момент до завершения запроса).
    await waitFor(async () => expect((await tableRows()).length).toBe(2), { timeout: 10_000 });

    // фильтр статуса без совпадений (наряды: ASSIGNED, SUBMITTED)
    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Новый' }));
    expect(await screen.findByText('Нет назначенных нарядов')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Сбросить' }));
    await waitFor(async () => expect((await tableRows()).length).toBe(2));

    // tech-servis-2: нарядов нет
    await loginAt('/technician', 'tech-servis-2');
    expect(await screen.findByText('Нет назначенных нарядов')).toBeInTheDocument();
  });

  it('Фаза W4-2: ЖЦ панель — принять, выехал, гео-тост ошибки, curl-чек-ин', async () => {
    await loginAt('/technician', 'tech-servis-1');
    await openCard(WO2);

    // ASSIGNED → «Принять наряд» → ACKNOWLEDGED («Выехал»)
    fireEvent.click(screen.getByRole('button', { name: 'Принять наряд' }));
    await waitFor(() => expect(screen.getByRole('button', { name: 'Выехал' })).toBeInTheDocument(), {
      timeout: 10_000,
    });
    // en-route
    fireEvent.click(screen.getByRole('button', { name: 'Выехал' }));
    await waitFor(() => expect(screen.getByRole('button', { name: 'Чек-ин' })).toBeInTheDocument(), {
      timeout: 10_000,
    });

    // гео-ветка ошибки: jsdom без geolocation — тост, запрос не отправляется
    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин' }));
    await waitFor(
      () =>
        expect(
          liveErrorMessages().some((m) => m.includes('Геолокация не поддерживается')),
        ).toBe(true),
      { timeout: 5_000 },
    );
    expect(screen.getByRole('button', { name: 'Чек-ин' })).toBeInTheDocument();

    // успех чек-ина — API координатами магазина WO-2 (механика рансбука W4 §3.4)
    const techToken = await apiLogin('tech-servis-1');
    const card = await apiJson(techToken, 'GET', '/api/work-orders/a0000000-0000-0000-0000-000000000002');
    expect(card.status).toBe('EN_ROUTE');
    const store = await apiJson(techToken, 'GET', `/api/stores/${card.storeId as string}`);
    const checkIn = await fetch(`${CORE}/api/work-orders/a0000000-0000-0000-0000-000000000002/check-in`, {
      method: 'POST',
      headers: {
        Authorization: `Bearer ${techToken}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        latitude: store.latitude,
        longitude: store.longitude,
        source: 'GPS',
        clientOperationId: 'w4-live-checkin',
      }),
    });
    expect(checkIn.status).toBe(201);
    const after = await apiJson(techToken, 'GET', '/api/work-orders/a0000000-0000-0000-0000-000000000002');
    expect(after.status).toBe('IN_PROGRESS');
    expect((after.visits as Array<Record<string, unknown>>)[0]?.geofenceOk).toBe(true);
  });

  it('Фаза W4-3: submit-гейт 409 — тост с перечнем, модал остаётся открытым', async () => {
    await loginAt('/technician', 'tech-servis-1');
    await reopenCard(WO2);
    await waitFor(() => expect(screen.getByRole('button', { name: 'Сдать работу' })).toBeInTheDocument(), {
      timeout: 10_000,
    });

    fireEvent.click(screen.getByRole('button', { name: 'Сдать работу' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сдать работу' }));

    await waitFor(() => expect(liveProblems().length).toBeGreaterThan(0));
    expect(liveProblems().at(-1)?.message).toContain('409');
    expect(liveProblems().at(-1)?.description).toContain('Наряд нельзя сдать');
    expect(screen.getByRole('dialog')).toBeInTheDocument();
  });

  it('Фаза W4-4: выполнение работ — фото ДО/ПОСЛЕ, чек-лист, запчасть', async () => {
    await loginAt('/technician', 'tech-servis-1');
    await reopenCard(WO2);
    await waitFor(() => expect(screen.getByTestId('visit-execution-panel')).toBeInTheDocument(), {
      timeout: 10_000,
    });

    // фото ДО/ПОСЛЕ — multipart на живой бэк через глобальный fetch (undici):
    // axios http-адаптер в jsdom не сериализует jsdom-File (тело битое → 400);
    // UI-механика file input покрыта тестами VisitExecutionPanel.test.tsx
    const techToken2 = await apiLogin('tech-servis-1');
    const card = await apiJson(techToken2, 'GET', '/api/work-orders/a0000000-0000-0000-0000-000000000002');
    const visit = (card.visits as Array<{ id: string }>)[0]!;
    expect(await postPhotoMultipart(CORE, techToken2, visit.id, 'PHOTO_BEFORE', 'w4-live-pb')).toBe(201);
    expect(await postPhotoMultipart(CORE, techToken2, visit.id, 'PHOTO_AFTER', 'w4-live-pa')).toBe(201);

    // чек-лист по шаблону (WO-2 — ППР, шаблон 3 пункта): Segmented OK на каждом
    const items = document.querySelectorAll('[data-testid^="checklist-item-"]');
    expect(items.length).toBeGreaterThan(0);
    for (const item of Array.from(items)) {
      fireEvent.click(within(item as HTMLElement).getByText('OK'));
    }
    fireEvent.click(screen.getByRole('button', { name: 'Сохранить чек-лист' }));
    await expectMessage('Чек-лист сохранён');

    // запчасть — API-помощник (UI-механика добавления/удаления покрыта
    // VisitExecutionPanel.test.tsx: модал, валидация, Popconfirm)
    const techToken3 = await apiLogin('tech-servis-1');
    await apiJson(techToken3, 'POST', `/api/visits/${visit.id}/parts`, {
      name: 'Фильтр-осушитель 12 мм',
      quantity: 1,
    });
    await reopenCard(WO2);
    await waitFor(() => expect(document.body.textContent).toContain('Фильтр-осушитель 12 мм'), { timeout: 10_000 });
  });

  it('Фаза W4-5: submit успешный — «На приёмке», панели скрыты', async () => {
    await loginAt('/technician', 'tech-servis-1');
    await reopenCard(WO2);
    await waitFor(() => expect(screen.getByRole('button', { name: 'Сдать работу' })).toBeInTheDocument(), {
      timeout: 10_000,
    });

    fireEvent.click(screen.getByRole('button', { name: 'Сдать работу' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Что сделано, замечания'), {
      target: { value: 'Регресс W4 live: работы выполнены' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сдать работу' }));
    await waitFor(() => expect(liveMessages().some((m) => m.includes('Работа сдана'))).toBe(true), {
      timeout: 10_000,
    });
    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument(), {
      timeout: 10_000,
    });
    expect(await screen.findByText('На приёмке')).toBeInTheDocument();
    // выполнение работ скрыто (визит COMPLETED), снимок остаётся
    expect(screen.queryByTestId('visit-execution-panel')).not.toBeInTheDocument();
    expect(await screen.findByText('Гео OK')).toBeInTheDocument();
  });
});

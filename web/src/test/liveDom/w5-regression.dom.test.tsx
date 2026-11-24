// Живой DOM-регресс W5 (директор магазина, issues #204–#209 → покрытие liveDom по
// команде владельца 2026-11-21 «добавь W4 и W5 во все тесты»). Запускается только
// раннером (`bash scripts/dom-regression.sh`), который перед сьютой пересоздаёт
// чистый стенд (сид-наряд WO-3 SUBMITTED ALFA-002 не должен быть израсходован W3/W4).
// Порядок: W5-1 скоуп/вкладки → W5-2 инциденты → W5-3 reject WO-3 → W5-4 accept
// пролог-наряда (второй SUBMITTED ALFA-002 готовится API-помощником на глобальном
// fetch — jsdom-гео недоступно) → W5-5 роли/чужой магазин (404-ветка read-scope).
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { http } from '../../api/http';
import { clearToken } from '../../api/token';
import {
  DEMO_PASSWORD,
  installLiveHttp,
  loginAt,
  resetLiveCapture,
} from './harness';
// node-only хелпер (form-data/Buffer) — из node-модуля харнесса (#237)
import { postPhotoMultipart } from './harness.node';

const LIVE = import.meta.env.VITE_STOREOPS_LIVE === '1';
const CORE = import.meta.env.VITE_STOREOPS_CORE_URL ?? '';

const WO3 = 'WO-2026-000003';
const WO3_ID = 'a0000000-0000-0000-0000-000000000003';
const STORE_ALFA002 = '30000000-0000-0000-0000-000000000002';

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

/** Пролог: второй SUBMITTED-наряд ALFA-002 (инцидент директора → assign → полный ЖЦ
 *  техника API-помощником; фото — multipart на глобальном fetch с undici-FormData). */
async function createSubmittedOrder(): Promise<{ woId: string; woNumber: string }> {
  const d2 = await apiLogin('director-alfa-002');
  const incident = await apiJson(d2, 'POST', '/api/incidents', {
    storeId: STORE_ALFA002,
    equipmentId: '40000000-0000-0000-0000-000000000005',
    category: 'Холодильное оборудование',
    priority: 'HIGH',
    description: 'W5 live: второй наряд для приёмки',
  });
  const woId = incident.workOrderId as string;
  const woNumber = await apiJson(d2, 'GET', `/api/work-orders/${woId}`).then(
    (card) => card.number as string,
  );

  const dispatcher = await apiLogin('dispatcher');
  await apiJson(dispatcher, 'POST', `/api/work-orders/${woId}/assign`, {
    contractorId: '60000000-0000-0000-0000-000000000001',
    technicianId: '80000000-0000-0000-0000-000000000015',
    comment: 'W5 live assign',
  });

  const tech = await apiLogin('tech-servis-1');
  await apiJson(tech, 'POST', `/api/work-orders/${woId}/acknowledge`, {});
  await apiJson(tech, 'POST', `/api/work-orders/${woId}/en-route`, {});
  const store = await apiJson(tech, 'GET', `/api/stores/${STORE_ALFA002}`);
  const visit = await apiJson(tech, 'POST', `/api/work-orders/${woId}/check-in`, {
    latitude: store.latitude,
    longitude: store.longitude,
    source: 'GPS',
    clientOperationId: 'w5-live-checkin',
  });
  // #183: наряд-инцидент без шаблона — свободные пункты идут текстом (label), без id
  await apiJson(tech, 'PUT', `/api/visits/${visit.id as string}/checklist`, {
    items: [
      { label: 'Внешний осмотр', answer: 'OK' },
      { label: 'Контроль температуры', answer: 'OK' },
    ],
  });
  for (const [kind, op] of [
    ['PHOTO_BEFORE', 'w5-live-pb'],
    ['PHOTO_AFTER', 'w5-live-pa'],
  ] as const) {
    const photoStatus = await postPhotoMultipart(CORE, tech, visit.id as string, kind, op);
    if (photoStatus !== 201) throw new Error(`photo → HTTP ${photoStatus}`);
  }
  await apiJson(tech, 'POST', `/api/visits/${visit.id as string}/parts`, {
    name: 'Фильтр-осушитель 12 мм',
    quantity: 1,
  });
  await apiJson(tech, 'POST', `/api/work-orders/${woId}/submit`, { comment: 'W5 live submit' });
  return { woId, woNumber };
}

describe.skipIf(!LIVE)('W5 · живой DOM-регресс (директор магазина)', () => {
  const state: { prologue?: { woId: string; woNumber: string } } = {};

  beforeAll(async () => {
    if (!LIVE) return;
    if (!CORE) throw new Error('STOREOPS_CORE_URL не задан — запускать через scripts/dom-regression.sh');
    installLiveHttp(CORE);
    // Preflight: сид-наряд WO-3 SUBMITTED на чистом стенде.
    const token = await apiLogin('director-alfa-002');
    const card = await apiJson(token, 'GET', `/api/work-orders/${WO3_ID}`);
    expect(card.status).toBe('SUBMITTED');
    state.prologue = await createSubmittedOrder();
  });

  afterAll(() => {
    http.defaults.adapter = undefined;
  });

  beforeEach(() => resetLiveCapture());
  afterEach(() => clearToken());

  it('Фаза W5-1: скоуп и вкладки кабинета директора', async () => {
    await loginAt('/store', 'director-alfa-001');
    expect((await screen.findAllByText('Мой магазин')).length).toBeGreaterThan(0);
    await waitFor(() => expect(screen.getByText('Всего нарядов: 1')).toBeInTheDocument(), {
      timeout: 10_000,
    });
    const ordersRows = document.body.textContent ?? '';
    expect(ordersRows).toContain('WO-2026-000001');
    expect(ordersRows).not.toContain(WO3);

    // вкладка «Инциденты»: сид-инцидент с W5-1-именем (URL-sync — юнит-тесты страницы)
    fireEvent.click(screen.getByRole('tab', { name: 'Инциденты' }));
    await waitFor(() => expect(document.querySelector('.ant-tabs-tab-active')?.textContent).toContain('Инциденты'), { timeout: 10_000 });
    expect(await screen.findByText('Ирина Смирнова')).toBeInTheDocument();

    // скоуп другого директора: WO-3 SUBMITTED с меткой
    await loginAt('/store', 'director-alfa-002');
    await waitFor(() => expect(screen.getByText(WO3)).toBeInTheDocument(), { timeout: 10_000 });
    expect(screen.getAllByText('Ждёт приёмки').length).toBeGreaterThan(0);
    expect(document.body.textContent).not.toContain('WO-2026-000001');
  });

  it('Фаза W5-2: инциденты — регистрация через fixedStoreId-модал', async () => {
    await loginAt('/store', 'director-alfa-001');
    fireEvent.click(screen.getByRole('tab', { name: 'Инциденты' }));
    await waitFor(() => expect(screen.getByText('Всего инцидентов: 1')).toBeInTheDocument(), {
      timeout: 10_000,
    });

    fireEvent.click(screen.getByRole('button', { name: 'Зарегистрировать инцидент' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).queryByText('Выберите магазин')).not.toBeInTheDocument();
    await waitFor(() => expect(within(dialog).getByText('Альфа Ритейл — Химки')).toBeInTheDocument(), {
      timeout: 10_000,
    });

    fireEvent.change(within(dialog).getByPlaceholderText('Например: Холодильное оборудование'), {
      target: { value: 'Регресс W5 live' },
    });
    fireEvent.mouseDown(dialog.querySelector('#priority') as HTMLElement);
    fireEvent.click(await screen.findByRole('option', { name: 'Высокий' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Что произошло'), {
      target: { value: 'W5 live: инцидент создан директором' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать инцидент' }));

    await waitFor(
      () => expect(screen.getByText('Всего инцидентов: 2')).toBeInTheDocument(),
      { timeout: 10_000 },
    );
    expect(await screen.findByText('Регресс W5 live')).toBeInTheDocument();
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('Фаза W5-3: приёмка — отклонение с обязательной причиной', async () => {
    await loginAt('/store', 'director-alfa-002');
    await waitFor(() => expect(screen.getByText(WO3)).toBeInTheDocument(), { timeout: 10_000 });
    fireEvent.click(screen.getByText(WO3));
    await waitFor(() => expect(screen.getByTestId('director-acceptance')).toBeInTheDocument(), {
      timeout: 10_000,
    });

    fireEvent.click(screen.getByRole('button', { name: 'Отклонить наряд' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByRole('button', { name: 'Отклонить' })).toBeDisabled();
    fireEvent.change(within(dialog).getByPlaceholderText('Что требуется исправить исполнителю'), {
      target: { value: '   ' },
    });
    expect(within(dialog).getByRole('button', { name: 'Отклонить' })).toBeDisabled();
    fireEvent.change(within(dialog).getByPlaceholderText('Что требуется исправить исполнителю'), {
      target: { value: 'W5 live: недостаточная укомплектованность' },
    });
    expect(within(dialog).getByRole('button', { name: 'Отклонить' })).toBeEnabled();
    fireEvent.click(within(dialog).getByRole('button', { name: 'Отклонить' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument(), {
      timeout: 10_000,
    });
    expect(await screen.findByText('Переоткрыт')).toBeInTheDocument();
    expect(screen.queryByTestId('director-acceptance')).not.toBeInTheDocument();
    expect(screen.getAllByText('Отклонён').length).toBeGreaterThan(0);
    expect(screen.getAllByText('W5 live: недостаточная укомплектованность').length).toBeGreaterThan(0);
  });

  it('Фаза W5-4: приёмка — принятие пролог-наряда → акт DRAFT', async () => {
    const prologue = state.prologue;
    if (!prologue) throw new Error('пролог не подготовлен');
    await loginAt('/store', 'director-alfa-002');
    await waitFor(() => expect(screen.getByText(prologue.woNumber)).toBeInTheDocument(), {
      timeout: 10_000,
    });
    fireEvent.click(screen.getByText(prologue.woNumber));
    await waitFor(() => expect(screen.getByTestId('director-acceptance')).toBeInTheDocument(), {
      timeout: 10_000,
    });

    fireEvent.click(screen.getByRole('button', { name: 'Принять наряд' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByPlaceholderText('Замечания к работе'), {
      target: { value: 'W5 live: работы приняты' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Принять' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument(), {
      timeout: 10_000,
    });
    await waitFor(() => expect(screen.getAllByText('Принят').length).toBeGreaterThan(0), { timeout: 10_000 });
    expect(screen.getByText(/^ACT-2026-\d{6}$/)).toBeInTheDocument();
    expect(screen.queryByTestId('director-acceptance')).not.toBeInTheDocument();
  });

  it('Фаза W5-5: чужой магазин — read-scope 404, панелей нет', async () => {
    await loginAt(`/work-orders/${WO3_ID}`, 'director-alfa-001');
    expect(await screen.findByText('Наряд не найден')).toBeInTheDocument();
    expect(screen.queryByTestId('director-acceptance')).not.toBeInTheDocument();
    expect(screen.queryByTestId('work-order-actions')).not.toBeInTheDocument();
  });
});

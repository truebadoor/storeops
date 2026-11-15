// Юнит-тесты контракт-слоя ППР-планов (issue W3-2): серверная пагинация,
// CRUD, архивация и генерация нарядов origin=PM (POST /{id}/generate).
// Сеть не используется — адаптер axios подменяется.
import { afterEach, describe, expect, it } from 'vitest';
import type { AxiosResponse } from 'axios';
import { http } from './http';
import { clearToken } from './token';
import {
  archivePmPlan,
  createPmPlan,
  generatePmPlanWorkOrders,
  getPmPlan,
  listPmPlansPage,
  updatePmPlan,
} from './pmPlans';
import pmPlans200 from './fixtures/pm-plans-200.json';
import workOrder from './fixtures/work-order-200-details.json';

interface CapturedCall {
  method?: string;
  url?: string;
  params: unknown;
  data: unknown;
}

function adapterCapturing(response: Partial<AxiosResponse>): CapturedCall[] {
  const seen: CapturedCall[] = [];
  http.defaults.adapter = (config) => {
    seen.push({ method: config.method, url: config.url, params: config.params, data: config.data });
    return Promise.resolve({ status: 200, statusText: '', headers: {}, ...response, config } as AxiosResponse);
  };
  return seen;
}

// К адаптеру transformRequest уже применён: тело POST/PATCH — JSON-строка.
function bodyOf(request: CapturedCall): unknown {
  return JSON.parse(request.data as string);
}

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('ППР-планы: список и CRUD', () => {
  it('listPmPlansPage — фильтры сети/активности/kind + страница, конверт живой фикстуры', async () => {
    const seen = adapterCapturing({ data: pmPlans200 });

    const page = await listPmPlansPage({
      networkId: 'n-1',
      isActive: true,
      kind: 'MONTHLY',
      page: 0,
      size: 20,
    });

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/pm-plans');
    expect(seen[0].params).toEqual({
      networkId: 'n-1',
      isActive: true,
      kind: 'MONTHLY',
      page: 0,
      size: 20,
    });
    expect(page.totalElements).toBe(pmPlans200.totalElements);
    expect(page.content[0].name).toBe('Ежемесячное ППР холодильного оборудования');
    expect(page.content[0].kind).toBe('MONTHLY');
    expect(page.content[0].isActive).toBe(true);
  });

  it('пустые фильтры не отправляются', async () => {
    const seen = adapterCapturing({ data: pmPlans200 });

    await listPmPlansPage({ networkId: undefined, kind: undefined, page: 2 });

    expect(seen[0].params).toEqual({ page: 2 });
  });

  it('шаблон чек-листа и пороги разобраны из живого ответа', async () => {
    adapterCapturing({ data: pmPlans200 });

    const page = await listPmPlansPage();

    const plan = page.content[0];
    expect(plan.durationHours).toBe(3);
    expect(plan.slaPolicyId).toBe('70000000-0000-0000-0000-000000000003');
    expect(plan.checklistTemplate).toEqual([
      { id: 'condenser_clean', label: 'Чистка конденсатора' },
      { id: 'door_seal', label: 'Проверка уплотнителя двери' },
      { id: 'temp_check', label: 'Контроль температуры' },
    ]);
    expect(plan.nextDueAt).toBe('2026-12-05T19:00:18.014729Z');
  });

  it('get/create/update/archive — пути и методы', async () => {
    const seen = adapterCapturing({ data: pmPlans200.content[0] });
    const request = {
      networkId: 'n-1',
      name: 'Новый план ППР',
      kind: 'ANNUAL' as const,
      equipmentKind: 'HVAC' as const,
      description: 'Ежегодное обслуживание',
      durationHours: 4,
      slaPolicyId: 'p-1',
      checklistTemplate: [{ id: 'filter_replace', label: 'Замена фильтров' }],
      nextDueAt: '2026-12-01T09:00:00Z',
    };

    await getPmPlan('pm-1');
    await createPmPlan(request);
    await updatePmPlan('pm-1', request);
    await archivePmPlan('pm-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/pm-plans/pm-1'],
      ['post', '/api/pm-plans'],
      ['patch', '/api/pm-plans/pm-1'],
      ['post', '/api/pm-plans/pm-1/archive'],
    ]);
    expect(bodyOf(seen[1])).toEqual(request);
  });
});

describe('ППР-планы: генерация нарядов', () => {
  it('generatePmPlanWorkOrders — POST …/generate с телом (окна), ответ — массив нарядов', async () => {
    const seen = adapterCapturing({ data: [workOrder] });
    const request = {
      storeIds: ['s-1', 's-2'],
      plannedWindowFrom: '2026-12-01T09:00:00Z',
      plannedWindowTo: '2026-12-01T13:00:00Z',
    };

    const orders = await generatePmPlanWorkOrders('pm-1', request);

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/pm-plans/pm-1/generate');
    expect(bodyOf(seen[0])).toEqual(request);
    expect(orders).toHaveLength(1);
    expect(orders[0].origin).toBe('PM');
    expect(orders[0].pmPlanId).toBe('75000000-0000-0000-0000-000000000001');
    expect(orders[0].number).toBe('WO-2026-000003');
  });

  it('без параметров — POST …/generate без тела (все активные магазины сети плана)', async () => {
    const seen = adapterCapturing({ data: [] });

    const orders = await generatePmPlanWorkOrders('pm-1');

    expect(seen[0].url).toBe('/api/pm-plans/pm-1/generate');
    expect(seen[0].data).toBeUndefined();
    expect(orders).toEqual([]);
  });
});
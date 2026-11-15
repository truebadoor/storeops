// Юнит-тесты контракт-слоя подрядчиков/договоров/SLA-политик (issue W3-2):
// сборка query (пустые фильтры не отправляются), пути и методы CRUD, PUT зон
// договора, activate/terminate, ветки ошибок 409 по живым фикстурам problem+json.
// Сеть не используется — адаптер axios подменяется.
import { afterEach, describe, expect, it } from 'vitest';
import type { AxiosResponse } from 'axios';
import { AxiosError } from 'axios';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import {
  activateContract,
  archiveContractor,
  archiveSlaPolicy,
  createContract,
  createContractor,
  createSlaPolicy,
  getContract,
  getContractor,
  getSlaPolicy,
  listContractorsPage,
  listContractsPage,
  listSlaPoliciesPage,
  replaceContractZones,
  terminateContract,
  updateContract,
  updateContractor,
  updateSlaPolicy,
} from './contracting';
import contractors200 from './fixtures/contractors-200.json';
import contracts200 from './fixtures/contracts-200.json';
import sla200 from './fixtures/sla-policies-200.json';
import contractors409 from './fixtures/contractors-409-active-contracts.json';
import sla409 from './fixtures/sla-policies-409-active-plans.json';

interface CapturedCall {
  method?: string;
  url?: string;
  params: unknown;
  data: unknown;
}

/** Адаптер с поддержкой статусов ошибок (как в workOrders.test.ts): не-2xx → AxiosError,
 *  который интерцептор http.ts превращает в ApiError (problem+json). */
function adapterCapturing(response: Partial<AxiosResponse>): CapturedCall[] {
  const seen: CapturedCall[] = [];
  http.defaults.adapter = (config) => {
    seen.push({ method: config.method, url: config.url, params: config.params, data: config.data });
    const res = { status: 200, statusText: '', headers: {}, ...response, config } as AxiosResponse;
    if (config.validateStatus && !config.validateStatus(res.status)) {
      return Promise.reject(
        new AxiosError(
          `Request failed with status code ${res.status}`,
          AxiosError.ERR_BAD_REQUEST,
          config,
          undefined,
          res,
        ),
      );
    }
    return Promise.resolve(res);
  };
  return seen;
}

async function rejectionOf(promise: Promise<unknown>): Promise<unknown> {
  try {
    await promise;
  } catch (e) {
    return e;
  }
  throw new Error('ожидалось отклонение, а промис разрешился');
}

// К адаптеру transformRequest уже применён: тело POST/PATCH/PUT — JSON-строка.
function bodyOf(request: CapturedCall): unknown {
  return JSON.parse(request.data as string);
}

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('подрядчики: список и CRUD', () => {
  it('listContractorsPage — фильтры зоны/сети/status + страница, конверт живой фикстуры', async () => {
    const seen = adapterCapturing({ data: contractors200 });

    const page = await listContractorsPage({
      zoneId: 'z-1',
      networkId: 'n-1',
      status: 'ACTIVE',
      page: 0,
      size: 20,
    });

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/contractors');
    expect(seen[0].params).toEqual({
      zoneId: 'z-1',
      networkId: 'n-1',
      status: 'ACTIVE',
      page: 0,
      size: 20,
    });
    expect(page.totalElements).toBe(contractors200.totalElements);
    expect(page.content[0].name).toBe('ООО «СервисПро»');
    expect(page.content[0].inn).toBe('7710123456');
  });

  it('пустые фильтры не отправляются', async () => {
    const seen = adapterCapturing({ data: contractors200 });

    await listContractorsPage({ zoneId: '', networkId: undefined, page: 1 });

    expect(seen[0].params).toEqual({ page: 1 });
  });

  it('get/create/update/archive — пути и методы', async () => {
    const seen = adapterCapturing({ data: contractors200.content[0] });
    const request = {
      name: 'ООО «Новый подрядчик»',
      inn: '7712345678',
      phone: '+7 (495) 000-00-00',
      email: 'info@new.ru',
      contactPerson: 'Иванов Иван Иванович',
    };

    await getContractor('c-1');
    await createContractor(request);
    await updateContractor('c-1', request);
    await archiveContractor('c-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/contractors/c-1'],
      ['post', '/api/contractors'],
      ['patch', '/api/contractors/c-1'],
      ['post', '/api/contractors/c-1/archive'],
    ]);
    expect(bodyOf(seen[1])).toEqual(request);
  });

  it('409 — архивация подрядчика с незавершёнными договорами', async () => {
    adapterCapturing({
      status: 409,
      data: contractors409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const error = (await rejectionOf(archiveContractor('c-1'))) as ApiError;

    expect(error.status).toBe(409);
    expect(error.detail).toBe('У подрядчика 1 незавершённых договоров — архивация невозможна');
  });
});

describe('договоры: список и CRUD', () => {
  it('listContractsPage — фильтры сети/подрядчика/status + страница, конверт живой фикстуры', async () => {
    const seen = adapterCapturing({ data: contracts200 });

    const page = await listContractsPage({
      networkId: 'n-1',
      contractorId: 'c-1',
      status: 'ACTIVE',
      page: 0,
      size: 20,
    });

    expect(seen[0].url).toBe('/api/contracts');
    expect(seen[0].params).toEqual({
      networkId: 'n-1',
      contractorId: 'c-1',
      status: 'ACTIVE',
      page: 0,
      size: 20,
    });
    expect(page.totalElements).toBe(contracts200.totalElements);
    expect(page.content[0].number).toBe('AL-2026/001');
    expect(page.content[0].validFrom).toBe('2026-09-16');
    expect(page.content[0].zoneIds).toHaveLength(3);
  });

  it('get/create/update — пути и методы, зоны в теле upsert', async () => {
    const seen = adapterCapturing({ data: contracts200.content[0] });
    const request = {
      contractorId: 'c-1',
      networkId: 'n-1',
      number: 'AL-2026/100',
      validFrom: '2026-11-15',
      validUntil: '2027-11-14',
      zoneIds: ['z-1', 'z-2'],
    };

    await getContract('k-1');
    await createContract(request);
    await updateContract('k-1', request);

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/contracts/k-1'],
      ['post', '/api/contracts'],
      ['patch', '/api/contracts/k-1'],
    ]);
    expect(bodyOf(seen[1])).toEqual(request);
  });

  it('replaceContractZones — PUT …/zones с { zoneIds }', async () => {
    const seen = adapterCapturing({ data: contracts200.content[0] });

    await replaceContractZones('k-1', ['z-2', 'z-3']);

    expect(seen[0].method).toBe('put');
    expect(seen[0].url).toBe('/api/contracts/k-1/zones');
    expect(bodyOf(seen[0])).toEqual({ zoneIds: ['z-2', 'z-3'] });
  });

  it('activate/terminate — POST …/activate и …/terminate без тела', async () => {
    const seen = adapterCapturing({ data: contracts200.content[0] });

    await activateContract('k-1');
    await terminateContract('k-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['post', '/api/contracts/k-1/activate'],
      ['post', '/api/contracts/k-1/terminate'],
    ]);
    expect(seen[0].data).toBeUndefined();
    expect(seen[1].data).toBeUndefined();
  });
});

describe('SLA-политики: список и CRUD', () => {
  it('listSlaPoliciesPage — фильтр priority + страница, конверт живой фикстуры', async () => {
    const seen = adapterCapturing({ data: sla200 });

    const page = await listSlaPoliciesPage({ priority: 'CRITICAL', page: 0, size: 50 });

    expect(seen[0].url).toBe('/api/sla-policies');
    expect(seen[0].params).toEqual({ priority: 'CRITICAL', page: 0, size: 50 });
    expect(page.totalElements).toBe(sla200.totalElements);
    expect(page.content[0].code).toBe('SLA-CRITICAL');
    expect(page.content[0].reactionMinutes).toBe(15);
    expect(page.content[0].status).toBe('ACTIVE');
  });

  it('get/create/update/archive — пути и методы', async () => {
    const seen = adapterCapturing({ data: sla200.content[0] });
    const request = {
      code: 'SLA-NEW',
      name: 'Новая политика',
      priority: 'HIGH' as const,
      reactionMinutes: 30,
      arrivalMinutes: 120,
      resolutionMinutes: 480,
      workingHours: { days: ['MO', 'TU'] },
    };

    await getSlaPolicy('p-1');
    await createSlaPolicy(request);
    await updateSlaPolicy('p-1', request);
    await archiveSlaPolicy('p-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/sla-policies/p-1'],
      ['post', '/api/sla-policies'],
      ['patch', '/api/sla-policies/p-1'],
      ['post', '/api/sla-policies/p-1/archive'],
    ]);
    expect(bodyOf(seen[1])).toEqual(request);
  });

  it('409 — архивация SLA-политики, на которую ссылаются активные ППР-планы', async () => {
    adapterCapturing({
      status: 409,
      data: sla409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const error = (await rejectionOf(archiveSlaPolicy('p-1'))) as ApiError;

    expect(error.status).toBe(409);
    expect(error.detail).toBe('На SLA-политику ссылаются 2 активных ППР-планов — архивация невозможна');
  });
});
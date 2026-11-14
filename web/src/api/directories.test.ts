// Юнит-тесты справочников для селектов (issue W2-1): пути, одна страница,
// каскад техников по подрядчику, разбор конвертов. Сеть не используется.
import { afterEach, describe, expect, it } from 'vitest';
import type { AxiosResponse } from 'axios';
import { http } from './http';
import { clearToken } from './token';
import { listContractors, listNetworks, listStores, listTechnicians } from './directories';
import type { PageEnvelope, StoreView, UserView } from './types';

interface CapturedRequest {
  url?: string;
  params: unknown;
}

function adapterCapturing(response: Partial<AxiosResponse>): CapturedRequest[] {
  const seen: CapturedRequest[] = [];
  http.defaults.adapter = (config) => {
    seen.push({ url: config.url, params: config.params });
    return Promise.resolve({ status: 200, statusText: '', headers: {}, ...response, config } as AxiosResponse);
  };
  return seen;
}

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('справочники: пути и параметры', () => {
  it('listNetworks — GET /api/networks одной страницей', async () => {
    const seen = adapterCapturing({
      data: {
        content: [{ id: 'n-1', code: 'ALFA', name: 'Альфа Ритейл', status: 'ACTIVE', createdAt: '2026-11-09T00:00:00Z' }],
        page: 0,
        size: 200,
        totalElements: 1,
        totalPages: 1,
      },
    });

    const networks = await listNetworks();

    expect(seen[0].url).toBe('/api/networks');
    expect(seen[0].params).toEqual({ page: 0, size: 200 });
    expect(networks.content[0].name).toBe('Альфа Ритейл');
    expect(networks.totalElements).toBe(1);
  });

  it('listStores без фильтра — только страница; с networkId — каскад по сети', async () => {
    const seen = adapterCapturing({
      data: { content: [], page: 0, size: 200, totalElements: 0, totalPages: 0 },
    });

    await listStores();
    await listStores('n-1');

    expect(seen[0].params).toEqual({ page: 0, size: 200 });
    expect(seen[1].params).toEqual({ page: 0, size: 200, networkId: 'n-1' });
  });

  it('listContractors — GET /api/contractors одной страницей', async () => {
    const seen = adapterCapturing({
      data: {
        content: [{ id: 'c-1', name: 'ХолодСервис', status: 'ACTIVE' }],
        page: 0,
        size: 200,
        totalElements: 1,
        totalPages: 1,
      },
    });

    const contractors = await listContractors();

    expect(seen[0].url).toBe('/api/contractors');
    expect(seen[0].params).toEqual({ page: 0, size: 200 });
    expect(contractors.content[0].name).toBe('ХолодСервис');
  });

  it('listTechnicians — GET /api/users?role=TECHNICIAN&contractorId=<id>', async () => {
    const technician: UserView = {
      id: 't-1',
      username: 'tech1',
      fullName: 'Алексей Морозов',
      roles: ['TECHNICIAN'],
      isActive: true,
    };
    const seen = adapterCapturing({
      data: { content: [technician], page: 0, size: 200, totalElements: 1, totalPages: 1 },
    });

    const technicians = await listTechnicians('c-1');

    expect(seen[0].url).toBe('/api/users');
    expect(seen[0].params).toEqual({ role: 'TECHNICIAN', contractorId: 'c-1', page: 0, size: 200 });
    const envelope = technicians as PageEnvelope<UserView>;
    expect(envelope.content[0].roles).toEqual(['TECHNICIAN']);
    expect(envelope.content[0].isActive).toBe(true);
  });

  it('listStores — конверт со магазинами разобран (селект W2-2/W2-5)', async () => {
    const store: StoreView = {
      id: 's-1',
      networkId: 'n-1',
      code: 'ALFA-001',
      name: 'Альфа Ритейл — Химки',
      timezone: 'Europe/Moscow',
      status: 'ACTIVE',
    };
    adapterCapturing({
      data: { content: [store], page: 0, size: 200, totalElements: 1, totalPages: 1 },
    });

    const stores = await listStores();

    expect(stores.content[0].code).toBe('ALFA-001');
    expect(stores.content[0].status).toBe('ACTIVE');
  });
});

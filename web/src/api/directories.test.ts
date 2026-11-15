// Юнит-тесты справочников: селекты экранов W2 (issue W2-1: пути, одна страница,
// каскад техников по подрядчику, разбор конвертов) и контракт-слой W3-2 (серверная
// пагинация, CRUD, архивация, ветки ошибок 400/403/409). Сеть не используется.
import { afterEach, describe, expect, it } from 'vitest';
import type { AxiosResponse } from 'axios';
import { AxiosError } from 'axios';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import {
  archiveEquipment,
  archiveNetwork,
  archiveSensor,
  archiveServiceZone,
  archiveStore,
  createEquipment,
  createNetwork,
  createSensor,
  createServiceZone,
  createStore,
  getEquipment,
  getNetwork,
  getSensor,
  getServiceZone,
  getStore,
  listContractors,
  listEquipmentPage,
  listNetworks,
  listNetworksPage,
  listSensorsPage,
  listServiceZonesPage,
  listStores,
  listStoresPage,
  listTechnicians,
  updateEquipment,
  updateNetwork,
  updateSensor,
  updateServiceZone,
  updateStore,
} from './directories';
import type { PageEnvelope, StoreView, UserView } from './types';
import networks200 from './fixtures/networks-200.json';
import zones200 from './fixtures/service-zones-200.json';
import stores200 from './fixtures/stores-200.json';
import equipment200 from './fixtures/equipment-200.json';
import sensors200 from './fixtures/sensors-200.json';
import networks400 from './fixtures/networks-400-validation.json';
import networks403 from './fixtures/networks-403-forbidden.json';
import networks409duplicate from './fixtures/networks-409-duplicate-code.json';
import networks409archive from './fixtures/networks-409-active-stores.json';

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

// ======================= W3-2: контракт-слой справочников ======================

interface CapturedCall {
  method?: string;
  url?: string;
  params: unknown;
  data: unknown;
}

/** Адаптер с поддержкой статусов ошибок (как в workOrders.test.ts): не-2xx → AxiosError,
 *  который интерцептор http.ts превращает в ApiError (problem+json). */
function adapterCapturingWithStatus(response: Partial<AxiosResponse>): CapturedCall[] {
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

// К адаптеру transformRequest уже применён: тело POST/PATCH — JSON-строка.
function bodyOf(request: CapturedCall): unknown {
  return JSON.parse(request.data as string);
}

describe('справочники W3-2: серверная пагинация', () => {
  it('listNetworksPage — фильтр status + страница, конверт живой фикстуры', async () => {
    const seen = adapterCapturingWithStatus({ data: networks200 });

    const page = await listNetworksPage({ status: 'ACTIVE', page: 0, size: 20 });

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/networks');
    expect(seen[0].params).toEqual({ status: 'ACTIVE', page: 0, size: 20 });
    expect(page.totalElements).toBe(networks200.totalElements);
    expect(page.content[0].code).toBe('NET-ALPHA');
    expect(page.content[0].status).toBe('ACTIVE');
  });

  it('пустые фильтры не отправляются (omitEmptyQuery)', async () => {
    const seen = adapterCapturingWithStatus({ data: networks200 });

    await listNetworksPage({ status: undefined, page: 1, size: 50 });

    expect(seen[0].params).toEqual({ page: 1, size: 50 });
  });

  it('listServiceZonesPage — фильтр status, конверт живой фикстуры', async () => {
    const seen = adapterCapturingWithStatus({ data: zones200 });

    const page = await listServiceZonesPage({ status: 'ACTIVE', page: 0, size: 50 });

    expect(seen[0].url).toBe('/api/service-zones');
    expect(seen[0].params).toEqual({ status: 'ACTIVE', page: 0, size: 50 });
    expect(page.totalElements).toBe(zones200.totalElements);
    expect(page.content[0].name).toBe('Север');
    expect(page.content[0].description).toContain('Северное направление');
  });

  it('listStoresPage — все фильтры (сеть/зона/status/q) + страница', async () => {
    const seen = adapterCapturingWithStatus({ data: stores200 });

    const page = await listStoresPage({
      networkId: 'n-1',
      zoneId: 'z-1',
      status: 'ACTIVE',
      q: 'Химки',
      page: 0,
      size: 20,
    });

    expect(seen[0].url).toBe('/api/stores');
    expect(seen[0].params).toEqual({
      networkId: 'n-1',
      zoneId: 'z-1',
      status: 'ACTIVE',
      q: 'Химки',
      page: 0,
      size: 20,
    });
    expect(page.totalElements).toBe(stores200.totalElements);
    expect(page.content[0].networkId).toBe('10000000-0000-0000-0000-000000000001');
  });

  it('listStoresPage — пробельный q не отправляется', async () => {
    const seen = adapterCapturingWithStatus({ data: stores200 });

    await listStoresPage({ q: '   ', page: 2 });

    expect(seen[0].params).toEqual({ page: 2 });
  });

  it('listEquipmentPage — storeId/kind/status/q', async () => {
    const seen = adapterCapturingWithStatus({ data: equipment200 });

    const page = await listEquipmentPage({
      storeId: 's-1',
      kind: 'REFRIGERATION',
      status: 'ACTIVE',
      q: 'ларь',
    });

    expect(seen[0].url).toBe('/api/equipment');
    expect(seen[0].params).toEqual({
      storeId: 's-1',
      kind: 'REFRIGERATION',
      status: 'ACTIVE',
      q: 'ларь',
    });
    expect(page.totalElements).toBe(equipment200.totalElements);
    expect(page.content[0].kind).toBe('REFRIGERATION');
  });

  it('listSensorsPage — storeId/equipmentId', async () => {
    const seen = adapterCapturingWithStatus({ data: sensors200 });

    const page = await listSensorsPage({ storeId: 's-1', equipmentId: 'e-1' });

    expect(seen[0].url).toBe('/api/sensors');
    expect(seen[0].params).toEqual({ storeId: 's-1', equipmentId: 'e-1' });
    expect(page.content[0].kind).toBe('TEMPERATURE');
    expect(page.content[0].unit).toBe('°C');
  });
});

describe('справочники W3-2: CRUD и архивация', () => {
  it('сеть — get/create/update/archive: пути и методы', async () => {
    const seen = adapterCapturingWithStatus({ data: networks200.content[0] });

    await getNetwork('n-1');
    await createNetwork({ code: 'NET-NEW', name: 'Новая сеть' });
    await updateNetwork('n-1', { code: 'NET-NEW', name: 'Новая сеть 2' });
    await archiveNetwork('n-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/networks/n-1'],
      ['post', '/api/networks'],
      ['patch', '/api/networks/n-1'],
      ['post', '/api/networks/n-1/archive'],
    ]);
    expect(bodyOf(seen[1])).toEqual({ code: 'NET-NEW', name: 'Новая сеть' });
    expect(bodyOf(seen[2])).toEqual({ code: 'NET-NEW', name: 'Новая сеть 2' });
  });

  it('зона — get/create/update/archive: пути и методы', async () => {
    const seen = adapterCapturingWithStatus({ data: zones200.content[0] });

    await getServiceZone('z-1');
    await createServiceZone({ name: 'Юг', description: 'Южное направление' });
    await updateServiceZone('z-1', { name: 'Юг 2' });
    await archiveServiceZone('z-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/service-zones/z-1'],
      ['post', '/api/service-zones'],
      ['patch', '/api/service-zones/z-1'],
      ['post', '/api/service-zones/z-1/archive'],
    ]);
    expect(bodyOf(seen[1])).toEqual({ name: 'Юг', description: 'Южное направление' });
  });

  it('магазин — get/create/update/archive: пути и методы', async () => {
    const seen = adapterCapturingWithStatus({ data: stores200.content[0] });
    const request = {
      networkId: 'n-1',
      code: 'ALFA-013',
      name: 'Альфа Ритейл — Химки 2',
      serviceZoneId: 'z-1',
      address: 'г. Химки, ул. Ленина, 1',
      latitude: 55.9,
      longitude: 37.4,
      timezone: 'Europe/Moscow',
    };

    await getStore('s-1');
    await createStore(request);
    await updateStore('s-1', request);
    await archiveStore('s-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/stores/s-1'],
      ['post', '/api/stores'],
      ['patch', '/api/stores/s-1'],
      ['post', '/api/stores/s-1/archive'],
    ]);
    expect(bodyOf(seen[1])).toEqual(request);
  });

  it('оборудование — get/create/update/archive: пути и методы', async () => {
    const seen = adapterCapturingWithStatus({ data: equipment200.content[0] });
    const request = {
      storeId: 's-1',
      code: 'ALFA-001-RF-99',
      name: 'Морозильный ларь 2',
      kind: 'REFRIGERATION' as const,
      model: 'Polair МШ-150',
      serialNumber: 'SN-99',
      qrCode: 'QR-99',
      installedAt: '2024-03-15',
      warrantyUntil: '2027-03-15',
    };

    await getEquipment('e-1');
    await createEquipment(request);
    await updateEquipment('e-1', request);
    await archiveEquipment('e-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/equipment/e-1'],
      ['post', '/api/equipment'],
      ['patch', '/api/equipment/e-1'],
      ['post', '/api/equipment/e-1/archive'],
    ]);
    expect(bodyOf(seen[1])).toEqual(request);
  });

  it('датчик — get/create/update/archive: пути и методы (kind — строка)', async () => {
    const seen = adapterCapturingWithStatus({ data: sensors200.content[0] });
    const request = {
      equipmentId: 'e-1',
      storeId: 's-1',
      code: 'ALFA-001-RF-01-T9',
      kind: 'TEMPERATURE',
      unit: '°C',
      minValue: -20,
      maxValue: -16,
    };

    await getSensor('d-1');
    await createSensor(request);
    await updateSensor('d-1', request);
    await archiveSensor('d-1');

    expect(seen.map((r) => [r.method, r.url])).toEqual([
      ['get', '/api/sensors/d-1'],
      ['post', '/api/sensors'],
      ['patch', '/api/sensors/d-1'],
      ['post', '/api/sensors/d-1/archive'],
    ]);
    expect(bodyOf(seen[1])).toEqual(request);
  });
});

describe('справочники W3-2: ветки ошибок problem+json', () => {
  it('400 — ошибки валидации из errors[]', async () => {
    adapterCapturingWithStatus({
      status: 400,
      data: networks400,
      headers: { 'content-type': 'application/problem+json' },
    });

    const error = (await rejectionOf(createNetwork({ code: '', name: '' }))) as ApiError;

    expect(error).toBeInstanceOf(ApiError);
    expect(error.kind).toBe('problem');
    expect(error.status).toBe(400);
    expect(error.detail).toBe('Некорректное тело запроса');
    expect(error.errors).toEqual(['name: must not be blank', 'code: must not be blank']);
  });

  it('403 — нет роли на запись', async () => {
    adapterCapturingWithStatus({
      status: 403,
      data: networks403,
      headers: { 'content-type': 'application/problem+json' },
    });

    const error = (await rejectionOf(createNetwork({ code: 'NET-NEW', name: 'Новая' }))) as ApiError;

    expect(error.status).toBe(403);
    expect(error.detail).toBe('Требуется одна из ролей: ADMIN');
  });

  it('409 — дубликат code при создании', async () => {
    adapterCapturingWithStatus({
      status: 409,
      data: networks409duplicate,
      headers: { 'content-type': 'application/problem+json' },
    });

    const error = (await rejectionOf(
      createNetwork({ code: 'NET-ALPHA', name: 'Дубль' }),
    )) as ApiError;

    expect(error.status).toBe(409);
    expect(error.detail).toBe("Сеть с кодом 'NET-ALPHA' уже существует");
  });

  it('409 — архивация сети с активными магазинами', async () => {
    adapterCapturingWithStatus({
      status: 409,
      data: networks409archive,
      headers: { 'content-type': 'application/problem+json' },
    });

    const error = (await rejectionOf(archiveNetwork('n-1'))) as ApiError;

    expect(error.status).toBe(409);
    expect(error.detail).toBe('Сеть содержит 4 активных магазинов — архивация невозможна');
  });
});

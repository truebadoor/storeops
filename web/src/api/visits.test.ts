// Юнит-тесты API-модуля визитов (issue W4-1): пути/тела запросов по контракту
// (docs/api/openapi.yaml, тег visits), multipart-тело загрузки фото, разбор
// ответов по живым фикстурам, ветка 409 (невалидный статус чек-ина). Сеть не
// используется — адаптер axios подменяется (см. ../test/apiTestUtils).
import { afterEach, describe, expect, it } from 'vitest';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import { adapterCapturing, bodyOf, rejectionOf, type CapturedCall } from '../test/apiTestUtils';
import { addPart, checkIn, deletePart, saveChecklist, uploadPhoto } from './visits';
import checkin201 from './fixtures/visit-checkin-201.json';
import checkinOutsideGeofence from './fixtures/visit-checkin-201-geofence-false.json';
import checklist200 from './fixtures/visit-checklist-200.json';
import part201 from './fixtures/visit-part-201.json';
import photo201 from './fixtures/visit-photo-201.json';
import checkin409 from './fixtures/visit-checkin-409-invalid-status.json';
import partDelete409 from './fixtures/visit-part-delete-409-after-submit.json';

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

/** Поля multipart-тела: axios отдаёт в адаптер FormData (не JSON-строку) —
 *  иначе transformRequest превратил бы его в JSON при дефолтном application/json. */
function formFieldsOf(request: CapturedCall): Map<string, unknown> {
  expect(request.data).toBeInstanceOf(FormData);
  const fields = new Map<string, unknown>();
  for (const [key, value] of (request.data as FormData).entries()) {
    fields.set(key, value);
  }
  return fields;
}

describe('checkIn: путь, тело и разбор VisitView', () => {
  it('POST /api/work-orders/{id}/check-in, 201 → VisitView (geofenceOk=true по живой фикстуре)', async () => {
    const seen = adapterCapturing({ data: checkin201, status: 201 });
    const request = {
      latitude: 55.897045,
      longitude: 37.429038,
      source: 'GPS' as const,
      accuracyM: 5,
      clientOperationId: 'w4-1-checkin-a1',
    };

    const visit = await checkIn('wo-1', request);

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/work-orders/wo-1/check-in');
    expect(bodyOf(seen[0])).toEqual(request);
    expect(visit.id).toBeTruthy();
    expect(visit.status).toBe('IN_PROGRESS');
    expect(visit.geofenceOk).toBe(true);
    // Поля сверены с живой фикстурой: сид-наряд WO-1 (ALFA-001, Химки), 6 м от магазина.
    expect(visit.workOrderId).toBe('a0000000-0000-0000-0000-000000000001');
    expect(visit.distanceM).toBe(6);
  });

  it('опциональные поля тела не заданы — на бэк уходят только координаты', async () => {
    const seen = adapterCapturing({ data: checkin201, status: 201 });

    await checkIn('wo-2', { latitude: 55.9, longitude: 37.4, source: 'MANUAL' });

    // #180: MANUAL без accuracyM — ручной ввод точности не имеет
    expect(bodyOf(seen[0])).toEqual({ latitude: 55.9, longitude: 37.4, source: 'MANUAL' });
  });

  it('координаты вне геозоны — визит создан с geofenceOk=false (живая фикстура)', async () => {
    adapterCapturing({ data: checkinOutsideGeofence, status: 201 });

    const visit = await checkIn('wo-9', { latitude: 55.7558, longitude: 37.6173, source: 'GPS' });

    expect(visit.geofenceOk).toBe(false);
    expect(visit.distanceM).toBeGreaterThan(300);
    expect(visit.status).toBe('IN_PROGRESS');
  });

  it('409 невалидного статуса (чек-ин на ASSIGNED) по живой фикстуре — ApiError с detail бэка', async () => {
    adapterCapturing({
      data: checkin409,
      status: 409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(
      checkIn('wo-1', { latitude: 55.897045, longitude: 37.429038, source: 'GPS' }),
    )) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(409);
    expect(err.detail).toBe('Чек-ин недоступен: наряд в статусе ASSIGNED (ожидается EN_ROUTE)');
    expect(err.message).toBe('Чек-ин недоступен: наряд в статусе ASSIGNED (ожидается EN_ROUTE)');
  });
});

describe('uploadPhoto: multipart/form-data (чистый axios, не AntD)', () => {
  it('POST /api/visits/{visitId}/photos — file/kind/clientOperationId в FormData, 201 → AttachmentView', async () => {
    const seen = adapterCapturing({ data: photo201, status: 201 });
    const file = new File(['png-bytes'], 'photo-before.png', { type: 'image/png' });

    const attachment = await uploadPhoto('v-1', file, 'PHOTO_BEFORE', 'w4-1-photo-a1');

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/visits/v-1/photos');
    const fields = formFieldsOf(seen[0]);
    expect(fields.get('kind')).toBe('PHOTO_BEFORE');
    expect(fields.get('clientOperationId')).toBe('w4-1-photo-a1');
    expect(fields.get('file')).toBeInstanceOf(Blob);
    expect((fields.get('file') as File).name).toBe('photo-before.png');
    expect(attachment.kind).toBe('PHOTO_BEFORE');
    expect(attachment.contentType).toBe('image/png');
  });

  it('без clientOperationId — в теле только file и kind', async () => {
    const seen = adapterCapturing({ data: photo201, status: 201 });
    const file = new File(['png-bytes'], 'photo-after.png', { type: 'image/png' });

    await uploadPhoto('v-1', file, 'PHOTO_AFTER');

    const fields = formFieldsOf(seen[0]);
    expect(fields.get('kind')).toBe('PHOTO_AFTER');
    expect([...fields.keys()].sort()).toEqual(['file', 'kind']);
  });
});

describe('saveChecklist: PUT /api/visits/{visitId}/checklist', () => {
  it('тело {items} по контракту, 200 → VisitView с checklistResult', async () => {
    const seen = adapterCapturing({ data: checklist200 });
    // свободные пункты инцидентного наряда: {label, answer, comment?}, без id (#183)
    const items = [
      { label: 'Внешний осмотр', answer: 'OK' as const, comment: 'внешних повреждений нет' },
      { label: 'Контроль температуры', answer: 'OK' as const },
    ];

    const visit = await saveChecklist('v-9', items);

    expect(seen[0].method).toBe('put');
    expect(seen[0].url).toBe('/api/visits/v-9/checklist');
    expect(bodyOf(seen[0])).toEqual({ items });
    expect(visit.checklistResult).toHaveLength(2);
    expect(visit.checklistResult?.[0]).toEqual({
      label: 'Внешний осмотр',
      answer: 'OK',
      comment: 'внешних повреждений нет',
    });
    expect(visit.checklistResult?.[0]).not.toHaveProperty('id');
  });

  it('пункты шаблона уходят как есть: {id, answer, comment?} без label', async () => {
    const seen = adapterCapturing({ data: checklist200 });
    const items = [{ id: 'visual', answer: 'FAIL' as const }];

    await saveChecklist('v-9', items);

    expect(bodyOf(seen[0])).toEqual({ items });
  });
});

describe('addPart / deletePart: запчасти визита', () => {
  it('addPart — POST /api/visits/{visitId}/parts, 201 → PartConsumptionView', async () => {
    const seen = adapterCapturing({ data: part201, status: 201 });
    const request = {
      name: 'Фильтр-осушитель 12 мм',
      partCode: 'FD-12',
      quantity: 1,
      unit: 'шт',
      unitPrice: 3400,
      comment: 'замена при дозаправке',
    };

    const part = await addPart('v-9', request);

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/visits/v-9/parts');
    expect(bodyOf(seen[0])).toEqual(request);
    expect(part.name).toBe('Фильтр-осушитель 12 мм');
    expect(part.unit).toBe('шт');
    expect(part.quantity).toBe(1);
    expect(part.recordedBy).toBeTruthy();
  });

  it('addPart: unit не задан — бэк применяет дефолт «шт» (в теле его нет)', async () => {
    const seen = adapterCapturing({ data: part201, status: 201 });

    await addPart('v-9', { name: 'Термопаста', quantity: 2 });

    expect(bodyOf(seen[0])).toEqual({ name: 'Термопаста', quantity: 2 });
  });

  it('deletePart — DELETE /api/parts/{id}, 204 без тела', async () => {
    const seen = adapterCapturing({ status: 204 });

    await deletePart('p-1');

    expect(seen[0].method).toBe('delete');
    expect(seen[0].url).toBe('/api/parts/p-1');
  });

  it('deletePart после submit наряда — 409 по живой фикстуре (удаление только до submit)', async () => {
    adapterCapturing({
      data: partDelete409,
      status: 409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(deletePart('p-1'))) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(409);
    expect(err.detail).toBe('Наряд уже сдан — удаление расхода запчасти недоступно');
  });
});

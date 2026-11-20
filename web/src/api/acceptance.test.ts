// Юнит-тесты API-модуля приёмки (issue W5-2): путь/тело запроса по контракту
// (docs/api/openapi.yaml, тег acceptance, oneOf — REJECTED требует comment),
// разбор ответов по живым фикстурам (стенд stand-07831→23789, сид WO-3/WO-1),
// ветки ошибок 400 (отклонение без причины) / 403 (чужой магазин) / 409 (не SUBMITTED).
// Сеть не используется — адаптер axios подменяется (см. ../test/apiTestUtils).
import { afterEach, describe, expect, it } from 'vitest';
import { acceptWorkOrder } from './acceptance';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import { adapterCapturing, bodyOf, rejectionOf } from '../test/apiTestUtils';
import accepted200 from './fixtures/acceptance-200-accepted.json';
import rejected200 from './fixtures/acceptance-200-rejected.json';
import noReason400 from './fixtures/acceptance-400-no-reason.json';
import foreignStore403 from './fixtures/acceptance-403-foreign-store.json';
import invalidStatus409 from './fixtures/acceptance-409-invalid-status.json';

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('acceptWorkOrder: путь, тело и разбор WorkOrderView', () => {
  it('POST /api/work-orders/{id}/acceptance, 200 ACCEPTED → WorkOrderView (живая фикстура WO-1 ALFA-001)', async () => {
    const seen = adapterCapturing({ data: accepted200, status: 200 });

    const wo = await acceptWorkOrder('wo-1', { decision: 'ACCEPTED', comment: 'принято' });

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/work-orders/wo-1/acceptance');
    expect(bodyOf(seen[0])).toEqual({ decision: 'ACCEPTED', comment: 'принято' });
    expect(wo.id).toBe('a0000000-0000-0000-0000-000000000001');
    expect(wo.status).toBe('ACCEPTED');
    // Ответ — подмножество WorkOrderView (WorkOrderStateView): агрегатов нет вовсе,
    // карточка перечитывается GET'ом (урок W2-4, подтверждено фикстурой W5-2).
    expect(wo.acceptances).toBeUndefined();
    expect(wo.act).toBeUndefined();
    expect(wo.visits).toBeUndefined();
  });

  it('опциональный comment при ACCEPTED не задан — на бэк уходит только decision', async () => {
    const seen = adapterCapturing({ data: accepted200, status: 200 });

    await acceptWorkOrder('wo-2', { decision: 'ACCEPTED' });

    expect(bodyOf(seen[0])).toEqual({ decision: 'ACCEPTED' });
  });

  it('200 REJECTED → наряд REOPENED (живая фикстура WO-3 ALFA-002, reopen после отклонения)', async () => {
    adapterCapturing({ data: rejected200, status: 200 });

    const wo = await acceptWorkOrder('wo-3', { decision: 'REJECTED', comment: 'причина' });

    expect(wo.id).toBe('a0000000-0000-0000-0000-000000000003');
    expect(wo.status).toBe('REOPENED');
  });

  it('union AcceptanceRequest: REJECTED без comment не собирается типом (openapi oneOf)', () => {
    // @ts-expect-error — reason обязательна: комментарий при отклонении не может отсутствовать
    const broken: Parameters<typeof acceptWorkOrder>[1] = { decision: 'REJECTED' };
    expect(broken.decision).toBe('REJECTED');
  });
});

describe('acceptWorkOrder: ветки ошибок по живым фикстурам', () => {
  it('400 отклонение без причины — ApiError с detail бэка (правило контракта W5-1)', async () => {
    adapterCapturing({
      data: noReason400,
      status: 400,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(
      acceptWorkOrder('wo-3', { decision: 'REJECTED', comment: '   ' }),
    )) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(400);
    expect(err.detail).toBe('При отклонении наряда обязательно укажите причину');
    expect(err.message).toBe('При отклонении наряда обязательно укажите причину');
  });

  it('403 чужой магазин — ApiError с detail бэка (директор BETA-001 на наряде ALFA-002)', async () => {
    adapterCapturing({
      data: foreignStore403,
      status: 403,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(
      acceptWorkOrder('wo-3', { decision: 'REJECTED', comment: 'причина' }),
    )) as ApiError;

    expect(err.status).toBe(403);
    expect(err.detail).toBe('Приёмка доступна только директору магазина, к которому относится наряд');
  });

  it('409 наряд не в SUBMITTED — ApiError с detail бэка (REOPENED после прошлого отклонения)', async () => {
    adapterCapturing({
      data: invalidStatus409,
      status: 409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(
      acceptWorkOrder('wo-3', { decision: 'ACCEPTED', comment: 'принято' }),
    )) as ApiError;

    expect(err.status).toBe(409);
    expect(err.detail).toBe('Приёмка недоступна: наряд в статусе REOPENED (ожидается SUBMITTED)');
  });
});

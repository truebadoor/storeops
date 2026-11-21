// Юнит-тесты API-модуля нарядов (issue W2-1): сборка query (пустые фильтры не
// отправляются), разбор PageEnvelope по живой фикстуре, ветки ошибок 404/409
// по problem+json-фикстурам. Сеть не используется — адаптер axios подменяется.
import { afterEach, describe, expect, it } from 'vitest';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import { adapterCapturing, bodyOf, rejectionOf } from '../test/apiTestUtils';
import {
  acknowledgeWorkOrder,
  assignWorkOrder,
  cancelWorkOrder,
  closeWorkOrder,
  createIncident,
  getWorkOrder,
  listIncidents,
  listWorkOrders,
  reassignWorkOrder,
  startEnRoute,
  submitWorkOrder,
} from './workOrders';
import type { IncidentView, PageEnvelope, WorkOrderView } from './types';
import list200 from './fixtures/work-orders-200.json';
import incidents200 from './fixtures/incidents-200.json';
import order404 from './fixtures/work-order-404.json';
import close409 from './fixtures/work-order-409-invalid-transition.json';
import submitted200 from './fixtures/work-order-200-submitted.json';
import submitGate409 from './fixtures/work-order-409-submit-gate.json';
import foreignTech403 from './fixtures/work-order-403-foreign-technician.json';
import assignByContractor200 from './fixtures/work-order-assign-200-by-contractor.json';
import assignForeignContractor403 from './fixtures/work-order-assign-403-foreign-contractor.json';

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('listWorkOrders: сборка query', () => {
  it('без параметров — GET /api/work-orders с пустым query', async () => {
    const seen = adapterCapturing({ data: list200 });

    const page = await listWorkOrders();

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/work-orders');
    expect(seen[0].params).toEqual({});
    expect(page.totalElements).toBe(list200.totalElements);
  });

  it('все заполненные фильтры и страница уходят в query', async () => {
    const seen = adapterCapturing({ data: list200 });

    await listWorkOrders({
      status: 'NEW',
      origin: 'INCIDENT',
      networkId: 'n-1',
      storeId: 's-1',
      equipmentId: 'e-1',
      contractorId: 'c-1',
      technicianId: 't-1',
      priority: 'HIGH',
      overdueOnly: true,
      q: 'ВО-2026',
      page: 2,
      size: 50,
    });

    expect(seen[0].params).toEqual({
      status: 'NEW',
      origin: 'INCIDENT',
      networkId: 'n-1',
      storeId: 's-1',
      equipmentId: 'e-1',
      contractorId: 'c-1',
      technicianId: 't-1',
      priority: 'HIGH',
      overdueOnly: true,
      q: 'ВО-2026',
      page: 2,
      size: 50,
    });
  });

  it('пустые фильтры среди заполненных не отправляются', async () => {
    const seen = adapterCapturing({ data: list200 });

    await listWorkOrders({
      status: 'ASSIGNED',
      networkId: undefined,
      storeId: null as unknown as undefined,
      q: '  ',
      priority: 'MEDIUM',
    });

    expect(seen[0].params).toEqual({ status: 'ASSIGNED', priority: 'MEDIUM' });
  });
});

describe('listWorkOrders: разбор PageEnvelope по живой фикстуре', () => {
  it('конверт страницы разобран 1:1 (page/size/totalElements/totalPages/content)', async () => {
    adapterCapturing({ data: list200 });

    const page = await listWorkOrders({ size: 2 });

    const envelope = page as PageEnvelope<WorkOrderView>;
    expect(envelope.page).toBe(4);
    expect(envelope.size).toBe(2);
    expect(envelope.totalElements).toBe(13);
    expect(envelope.totalPages).toBe(7);
    expect(envelope.content).toHaveLength(2);
    // Элементы списка — WorkOrderView без агрегатов (опциональные поля контракта).
    expect(envelope.content[0].number).toBe('WO-2026-000002');
    expect(envelope.content[0].status).toBe('ASSIGNED');
    expect(envelope.content[0].origin).toBe('PM');
    expect(envelope.content[0].storeName).toBe('Альфа Ритейл — Тверская');
    expect(envelope.content[0].technicianName).toBe('Алексей Морозов');
    expect(envelope.content[0].statusHistory).toBeUndefined();
    expect(envelope.content[0].slaTimers).toBeUndefined();
  });

  it('breach-метки элементов списка разобраны (зелёная/красная метка W2-2)', async () => {
    adapterCapturing({ data: list200 });

    const page = await listWorkOrders({ page: 4, size: 2 });

    expect(page.content[0].reactionBreached).toBe(true);
    expect(page.content[0].resolutionBreached).toBe(true);
  });
});

describe('getWorkOrder', () => {
  it('GET /api/work-orders/{id}, наряд возвращается', async () => {
    const view: WorkOrderView = {
      id: 'wo-1',
      number: 'WO-2026-000001',
      networkId: 'n-1',
      storeId: 's-1',
      origin: 'INCIDENT',
      title: 'Инцидент: REFRIGERATION',
      priority: 'HIGH',
      status: 'NEW',
      createdAt: '2026-11-14T09:00:00Z',
    };
    const seen = adapterCapturing({ data: view });

    const order = await getWorkOrder('wo-1');

    expect(seen[0].url).toBe('/api/work-orders/wo-1');
    expect(order).toEqual(view);
  });

  it('404 по фикстуре живого бэка — ApiError с problem+json полями', async () => {
    adapterCapturing({
      data: order404,
      status: 404,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(getWorkOrder('00000000-0000-0000-0000-00000000dead'))) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(404);
    expect(err.detail).toBe('Наряд 00000000-0000-0000-0000-00000000dead не найден');
    expect(err.message).toBe('Наряд 00000000-0000-0000-0000-00000000dead не найден');
  });
});

describe('действия диспетчера: пути и тела запросов', () => {
  it('assignWorkOrder — POST …/assign с телом контракта', async () => {
    const view = { status: 'ASSIGNED' } as WorkOrderView;
    const seen = adapterCapturing({ data: view });
    const request = {
      contractorId: 'c-1',
      technicianId: 't-1',
      plannedWindowFrom: '2026-11-15T10:00:00Z',
      plannedWindowTo: '2026-11-15T12:00:00Z',
      comment: 'окно согласовано с магазином',
    };

    const order = await assignWorkOrder('wo-9', request);

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/work-orders/wo-9/assign');
    expect(bodyOf(seen[0])).toEqual(request);
    expect(order).toEqual(view);
  });

  it('reassignWorkOrder — POST …/reassign', async () => {
    const seen = adapterCapturing({ data: { status: 'ASSIGNED' } as WorkOrderView });

    await reassignWorkOrder('wo-9', { contractorId: 'c-2', technicianId: 't-2' });

    expect(seen[0].url).toBe('/api/work-orders/wo-9/reassign');
    expect(bodyOf(seen[0])).toEqual({ contractorId: 'c-2', technicianId: 't-2' });
  });

  it('cancelWorkOrder — POST …/cancel, reason обязателен', async () => {
    const seen = adapterCapturing({ data: { status: 'CANCELLED' } as WorkOrderView });

    await cancelWorkOrder('wo-9', { reason: 'дубль заявки' });

    expect(seen[0].url).toBe('/api/work-orders/wo-9/cancel');
    expect(bodyOf(seen[0])).toEqual({ reason: 'дубль заявки' });
  });

  it('closeWorkOrder без аргументов — POST …/close с пустым телом', async () => {
    const seen = adapterCapturing({ data: { status: 'CLOSED' } as WorkOrderView });

    await closeWorkOrder('wo-9');

    expect(seen[0].url).toBe('/api/work-orders/wo-9/close');
    expect(JSON.parse(seen[0].data as string)).toEqual({});
  });

  it('409 невалидного перехода по фикстуре живого бэка — ApiError с detail бэка', async () => {
    adapterCapturing({
      data: close409,
      status: 409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(closeWorkOrder('wo-1'))) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(409);
    expect(err.detail).toBe('Закрытие недоступно: наряд в статусе NEW (ожидается ACCEPTED)');
  });

  it('W6-1: assignWorkOrder подрядчиком на REOPENED своего наряда — 200 ASSIGNED (живая фикстура cm-servis)', async () => {
    adapterCapturing({
      data: assignByContractor200,
      status: 200,
      headers: { 'content-type': 'application/json' },
    });

    const order = await assignWorkOrder('wo-cm', {
      contractorId: '60000000-0000-0000-0000-000000000001',
      technicianId: '80000000-0000-0000-0000-000000000015',
      comment: 'fixture: подрядчик назначил техника',
    });

    expect(order.status).toBe('ASSIGNED');
    expect(order.contractorId).toBe('60000000-0000-0000-0000-000000000001');
    expect(order.technicianId).toBe('80000000-0000-0000-0000-000000000015');
    // дедлайны SLA пересчитаны от now (решение владельца 2026-11-21: assign подрядчиком)
    expect(order.reactionDeadline).toBeTruthy();
  });

  it('W6-1: assignWorkOrder подрядчиком с чужим contractorId — 403 с человекочитаемой причиной (живая фикстура cm-teplo)', async () => {
    adapterCapturing({
      data: assignForeignContractor403,
      status: 403,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(
      assignWorkOrder('wo-cm', {
        contractorId: '60000000-0000-0000-0000-000000000001',
        technicianId: '80000000-0000-0000-0000-000000000015',
      }),
    )) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(403);
    expect(err.detail).toBe('Подрядчик назначает только своих техников');
  });
});

describe('createIncident', () => {
  it('POST /api/incidents, 201 → IncidentView c workOrderId авто-наряда', async () => {
    const incident = {
      id: 'i-1',
      networkId: 'n-1',
      storeId: 's-1',
      source: 'MANUAL',
      category: 'Холодильное оборудование',
      priority: 'HIGH',
      description: 'витрина не держит температуру',
      status: 'REGISTERED',
      workOrderId: 'wo-auto',
      registeredAt: '2026-11-14T10:00:00Z',
    };
    const seen = adapterCapturing({ data: incident, status: 201 });
    const request = {
      storeId: 's-1',
      equipmentId: 'e-1',
      category: 'Холодильное оборудование',
      priority: 'HIGH' as const,
      description: 'витрина не держит температуру',
    };

    const created = await createIncident(request);

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/incidents');
    expect(bodyOf(seen[0])).toEqual(request);
    expect(created.workOrderId).toBe('wo-auto');
    expect(created.source).toBe('MANUAL');
  });

  it('400 валидации (problem+json) — ApiError с errors', async () => {
    adapterCapturing({
      data: {
        title: 'Bad Request',
        status: 400,
        detail: 'Запрос содержит некорректные данные',
        errors: ['storeId: не должен быть пустым'],
      },
      status: 400,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(
      createIncident({ storeId: '', category: '', priority: 'LOW', description: '' }),
    )) as ApiError;

    expect(err.kind).toBe('problem');
    expect(err.status).toBe(400);
    expect(err.errors).toEqual(['storeId: не должен быть пустым']);
  });
});

describe('действия техника (W4-1): пути и тела запросов', () => {
  it('acknowledgeWorkOrder — POST …/acknowledge, 200 WorkOrderView', async () => {
    const seen = adapterCapturing({ data: { status: 'ACKNOWLEDGED' } as WorkOrderView });

    const order = await acknowledgeWorkOrder('wo-9');

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/work-orders/wo-9/acknowledge');
    expect(order.status).toBe('ACKNOWLEDGED');
  });

  it('403 чужой наряд (техник не назначен) по живой фикстуре — ApiError с detail бэка', async () => {
    adapterCapturing({
      data: foreignTech403,
      status: 403,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(acknowledgeWorkOrder('wo-1'))) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(403);
    expect(err.detail).toBe('Принять в работу может только назначенный техник');
  });

  it('startEnRoute — POST …/en-route, 200 WorkOrderView', async () => {
    const seen = adapterCapturing({ data: { status: 'EN_ROUTE' } as WorkOrderView });

    const order = await startEnRoute('wo-9');

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/work-orders/wo-9/en-route');
    expect(order.status).toBe('EN_ROUTE');
  });

  it('submitWorkOrder с комментарием — POST …/submit с телом {comment}', async () => {
    const seen = adapterCapturing({ data: submitted200 });

    const order = await submitWorkOrder('wo-1', 'работы выполнены');

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/work-orders/wo-1/submit');
    expect(bodyOf(seen[0])).toEqual({ comment: 'работы выполнены' });
    expect(order.status).toBe('SUBMITTED');
  });

  it('submitWorkOrder без комментария — пустое тело {}', async () => {
    const seen = adapterCapturing({ data: submitted200 });

    await submitWorkOrder('wo-1');

    expect(seen[0].url).toBe('/api/work-orders/wo-1/submit');
    expect(JSON.parse(seen[0].data as string)).toEqual({});
  });

  it('200 submit по живой фикстуре — статус SUBMITTED, агрегатов нет (урок W2-4: перечитывание на вызывающей стороне)', async () => {
    adapterCapturing({ data: submitted200 });

    const order = await submitWorkOrder('wo-1', 'W4-1: работы выполнены');

    expect(order.status).toBe('SUBMITTED');
    expect(order.number).toBe('WO-2026-000001');
    // Ответ действия — подмножество WorkOrderView без агрегатов: их нет вовсе (не null).
    expect(order.visits).toBeUndefined();
    expect(order.parts).toBeUndefined();
    expect(order.attachments).toBeUndefined();
    expect(order.statusHistory).toBeUndefined();
    expect(order.slaTimers).toBeUndefined();
  });

  it('409 submit-gate по живой фикстуре — detail с перечнем недостающего', async () => {
    adapterCapturing({
      data: submitGate409,
      status: 409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const err = (await rejectionOf(submitWorkOrder('wo-1'))) as ApiError;

    expect(err).toBeInstanceOf(ApiError);
    expect(err.kind).toBe('problem');
    expect(err.status).toBe(409);
    expect(err.detail).toBe(
      'Наряд нельзя сдать: требуется минимум одно фото ДО работ (PHOTO_BEFORE); '
        + 'требуется минимум одно фото ПОСЛЕ работ (PHOTO_AFTER); Чек-лист не может быть пустым',
    );
  });
});

describe('listIncidents: сборка query и разбор envelope (W5-4)', () => {
  it('без параметров — GET /api/incidents с пустым query', async () => {
    const seen = adapterCapturing({ data: incidents200 });

    const page = await listIncidents();

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/incidents');
    expect(seen[0].params).toEqual({});
    expect(page.totalElements).toBe(incidents200.totalElements);
  });

  it('storeId/status/страница уходят в query (скоуп директора — обязательный storeId)', async () => {
    const seen = adapterCapturing({ data: incidents200 });

    await listIncidents({
      storeId: '30000000-0000-0000-0000-000000000001',
      status: 'REGISTERED',
      page: 1,
      size: 50,
    });

    expect(seen[0].params).toEqual({
      storeId: '30000000-0000-0000-0000-000000000001',
      status: 'REGISTERED',
      page: 1,
      size: 50,
    });
  });

  it('пустые параметры не отправляются; поля сверены с живой фикстурой (W5-1 enrichment)', async () => {
    const seen = adapterCapturing({ data: incidents200 });

    const page = await listIncidents({ storeId: '30000000-0000-0000-0000-000000000001' });

    expect(seen[0].params).toEqual({ storeId: '30000000-0000-0000-0000-000000000001' });
    const incident = page.content[0] as IncidentView;
    expect(incident.status).toBe('REGISTERED');
    expect(incident.source).toBe('MANUAL');
    // registeredByName — батч-обогащение бэка (W5-1): «Ирина Смирнова»
    expect(incident.registeredByName).toBe('Ирина Смирнова');
    expect(incident.workOrderId).toBeTruthy();
  });
});

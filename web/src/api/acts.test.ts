// Юнит-тесты API-модуля актов (issue W6-2): путь/тело запроса по контракту
// (docs/api/openapi.yaml, тег acts), разбор ответов по живым фикстурам
// (стенд stand-75372→31028 --fresh, прогон smoke + цепочка до REOPENED),
// ветки ошибок 404 (чужой акт подрядчика скрыт) / 409 (акт не в DRAFT).
// Сеть не используется — адаптер axios подменяется (см. ../test/apiTestUtils).
import { afterEach, describe, expect, it } from 'vitest';
import { confirmAct, listActs } from './acts';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import { adapterCapturing, bodyOf, rejectionOf } from '../test/apiTestUtils';
import acts200 from './fixtures/acts-200.json';
import confirm200 from './fixtures/act-confirm-200.json';
import confirm409 from './fixtures/act-confirm-409.json';
import confirm404 from './fixtures/act-confirm-404.json';

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('listActs: путь, фильтры и разбор PageEnvelope', () => {
  it('GET /api/acts с фильтрами подрядчика; 200 → PageEnvelope<ActView> (живая фикстура cm-servis)', async () => {
    const seen = adapterCapturing({ data: acts200, status: 200 });

    const page = await listActs({ contractorId: '60000000-0000-0000-0000-000000000001', size: 10 });

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/acts');
    expect(seen[0].params).toEqual({ contractorId: '60000000-0000-0000-0000-000000000001', size: 10 });
    expect(page.totalElements).toBe(1);
    const act = page.content[0];
    expect(act.number).toBe('ACT-2026-000003');
    expect(act.status).toBe('DRAFT');
    expect(act.amount).toBe(0);
    expect(act.currency).toBe('RUB');
    expect(act.workOrderId).toBeTruthy();
    // подтверждения ещё не было
    expect(act.confirmedAt ?? null).toBeNull();
  });
});

describe('confirmAct: путь, тело и ветки ошибок', () => {
  it('POST /api/acts/{id}/confirm с суммой → ActView CONFIRMED (живая фикстура, DRAFT → CONFIRMED)', async () => {
    const seen = adapterCapturing({ data: confirm200, status: 200 });

    const act = await confirmAct('act-1', { amount: 12500.5 });

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/acts/act-1/confirm');
    expect(bodyOf(seen[0])).toEqual({ amount: 12500.5 });
    expect(act.status).toBe('CONFIRMED');
    expect(act.amount).toBe(12500.5);
    expect(act.confirmedAt).toBeTruthy();
    expect(act.confirmedBy).toBeTruthy();
  });

  it('без amount тело пустое — сумма акта сохраняется', async () => {
    const seen = adapterCapturing({ data: confirm200, status: 200 });

    await confirmAct('act-2');

    expect(bodyOf(seen[0])).toEqual({});
  });

  it('409 — акт не в DRAFT (повторное подтверждение, живая фикстура)', async () => {
    adapterCapturing({
      data: confirm409,
      status: 409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const rejection = await rejectionOf(confirmAct('act-3', { amount: 1 }));

    expect(rejection).toBeInstanceOf(ApiError);
    const error = rejection as ApiError;
    expect(error.status).toBe(409);
    expect(error.detail).toContain('подтверждение возможно только из DRAFT');
  });

  it('404 — чужой акт подрядчика скрыт (не раскрывает существование, живая фикстура cm-teplo)', async () => {
    adapterCapturing({
      data: confirm404,
      status: 404,
      headers: { 'content-type': 'application/problem+json' },
    });

    const rejection = await rejectionOf(confirmAct('act-foreign'));

    expect(rejection).toBeInstanceOf(ApiError);
    const error = rejection as ApiError;
    expect(error.status).toBe(404);
    expect(error.title ?? '').toBe('Not Found');
  });
});

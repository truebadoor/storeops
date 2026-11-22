// Юнит-тесты API-модуля журнала аудита (issue W8-1): путь/параметры по контракту
// (docs/api/openapi.yaml, тег audit, read-only), разбор ответа по живой фикстуре
// (стенд stand --fresh: journal непуст на свежом томе — login_* и сид-события),
// ветка 403 (роль без права чтения). Сеть не используется — адаптер axios
// подменяется (см. ../test/apiTestUtils).
import { afterEach, describe, expect, it } from 'vitest';
import { listAuditEntries } from './audit';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import { adapterCapturing, rejectionOf } from '../test/apiTestUtils';
import audit200 from './fixtures/audit-200.json';
import audit403 from './fixtures/audit-403.json';

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('listAuditEntries: путь, параметры и разбор PageEnvelope', () => {
  it('GET /api/audit с фильтрами; 200 → PageEnvelope<AuditEntryView> (живая фикстура)', async () => {
    const seen = adapterCapturing({ data: audit200, status: 200 });

    const page = await listAuditEntries({
      entityType: 'auth',
      action: 'login_success',
      from: '2026-11-22T00:00:00Z',
      to: '2026-11-23T00:00:00Z',
      page: 0,
      size: 20,
    });

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/audit');
    expect(seen[0].params).toEqual({
      entityType: 'auth',
      action: 'login_success',
      from: '2026-11-22T00:00:00Z',
      to: '2026-11-23T00:00:00Z',
      page: 0,
      size: 20,
    });
    expect(page.totalElements).toBeGreaterThan(0);
    const entry = page.content[0];
    expect(entry.id).toBeGreaterThan(0);
    expect(entry.occurredAt).toBeTruthy();
    expect(entry.action).toBeTruthy();
    expect(entry.entityType).toBeTruthy();
    // login_success пишет actorUsername и payload {username, outcome}
    if (entry.action === 'login_success') {
      expect(entry.actorUsername).toBeTruthy();
      expect(entry.payload?.['outcome']).toBe('success');
    }
  });

  it('пустые параметры не отправляются (omitEmptyQuery)', async () => {
    const seen = adapterCapturing({ data: audit200, status: 200 });

    await listAuditEntries();

    expect(seen[0].params).toEqual({});
  });

  it('403 — роль без права чтения журнала (живая фикстура TECHNICIAN): ApiError с detail бэка', async () => {
    adapterCapturing({
      data: audit403,
      status: 403,
      headers: { 'content-type': 'application/problem+json' },
    });

    const rejection = await rejectionOf(listAuditEntries());

    expect(rejection).toBeInstanceOf(ApiError);
    const error = rejection as ApiError;
    expect(error.status).toBe(403);
    expect(error.detail).toBeTruthy();
  });
});

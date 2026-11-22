// Журнал аудита по контракту (docs/api/openapi.yaml, тег audit): read-only,
// GET /api/audit — ADMIN/DISPATCHER/OPERATIONS_HEAD (чужие роли — 403 от
// интерцептора http.ts как ApiError). Записи пишет AuditWriter по всем outbox-
// событиям + логинам (см. план W8 §3). Экран «Журнал аудита» — W8-3.
import { http } from './http';
import { omitEmptyQuery } from './query';
import type { AuditEntryView, PageEnvelope } from './types';

/** Фильтры GET /api/audit; entityType/action — точное равенство, from/to — по occurredAt. */
export interface AuditListParams {
  entityType?: string;
  entityId?: string;
  action?: string;
  networkId?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

/** Страница журнала аудита (GET /api/audit). */
export async function listAuditEntries(
  params: AuditListParams = {},
): Promise<PageEnvelope<AuditEntryView>> {
  const { data } = await http.get<PageEnvelope<AuditEntryView>>('/api/audit', {
    params: omitEmptyQuery(params),
  });
  return data;
}

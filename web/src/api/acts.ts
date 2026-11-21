// Акты выполненных работ по контракту (docs/api/openapi.yaml, тег acts).
// Ошибки наружу отдаёт интерцептор http.ts как ApiError (problem+json; 404 — чужой
// акт подрядчика скрыт, 409 — акт не в DRAFT). Скоуп подрядчика форсится бэком
// (свои акты), роль подтверждения — решение владельца 2026-11-21 (W6-1).
import { http } from './http';
import { omitEmptyQuery } from './query';
import type { ActListParams, ActView, ConfirmActRequest } from './types';
import type { PageEnvelope } from './types';

/** Список актов страницей (GET /api/acts). Скоуп подрядчика форсится бэком
 *  (свои); UI шлёт явный contractorId = user.contractorId (урок W4-2). */
export async function listActs(params: ActListParams = {}): Promise<PageEnvelope<ActView>> {
  const { data } = await http.get<PageEnvelope<ActView>>('/api/acts', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Подтвердить акт (DRAFT → CONFIRMED, irreversible; act.confirmed) с опциональной
 *  финальной суммой — CONTRACTOR_MANAGER (свой) или DISPATCHER/ADMIN/OPERATIONS_HEAD. */
export async function confirmAct(actId: string, body: ConfirmActRequest = {}): Promise<ActView> {
  const { data } = await http.post<ActView>(`/api/acts/${actId}/confirm`, body);
  return data;
}

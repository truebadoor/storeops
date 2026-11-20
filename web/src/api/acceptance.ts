// Приёмка наряда магазином по контракту (docs/api/openapi.yaml, тег acceptance).
// Ошибки наружу отдаёт интерцептор http.ts как ApiError (problem+json; 400 — отклонение
// без причины, 403 — чужой магазин, 409 — наряд не в SUBMITTED).
import { http } from './http';
import type { AcceptanceRequest, WorkOrderView } from './types';

/** Решение директора магазина по сданному наряду (SUBMITTED → ACCEPTED|REOPENED;
 *  REJECTED с непустой причиной перезапускает SLA-resolution). Ответ — подмножество
 *  WorkOrderView (WorkOrderStateView: без агрегатов) — карточку перечитывать GET'ом
 *  (урок W2-4, подтверждено фикстурами W5-2). */
export async function acceptWorkOrder(
  workOrderId: string,
  body: AcceptanceRequest,
): Promise<WorkOrderView> {
  const { data } = await http.post<WorkOrderView>(`/api/work-orders/${workOrderId}/acceptance`, body);
  return data;
}

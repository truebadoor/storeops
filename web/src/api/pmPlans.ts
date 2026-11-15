// Планы ППР (docs/api/openapi.yaml, тег pm-plans) и генерация нарядов origin=PM.
// Серверная пагинация (page/size), пустые фильтры не отправляются (omitEmptyQuery).
// DELETE в контракте нет — «архивация» плана (isActive=false) идемпотентна.
// POST /{id}/generate вручную создаёт наряды по активным магазинам сети плана
// (пустой storeIds = все магазины) и возвращает массив созданных нарядов.
import { http } from './http';
import { omitEmptyQuery } from './query';
import type { PageEnvelope, PmPlanKind, PmPlanUpsert, PmPlanView, WorkOrderView } from './types';

/** Фильтры GET /api/pm-plans. */
export interface PmPlanListParams {
  networkId?: string;
  isActive?: boolean;
  kind?: PmPlanKind;
  page?: number;
  size?: number;
}

/** Тело POST /api/pm-plans/{id}/generate (inline-схема openapi): пустой storeIds —
 *  все активные магазины сети плана. */
export interface GeneratePmPlansRequest {
  storeIds?: string[];
  /** openapi: format date-time. */
  plannedWindowFrom?: string;
  plannedWindowTo?: string;
}

/** Список планов ППР страницей (GET /api/pm-plans). */
export async function listPmPlansPage(
  params: PmPlanListParams = {},
): Promise<PageEnvelope<PmPlanView>> {
  const { data } = await http.get<PageEnvelope<PmPlanView>>('/api/pm-plans', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** План ППР по id (GET /api/pm-plans/{id}). */
export async function getPmPlan(id: string): Promise<PmPlanView> {
  const { data } = await http.get<PmPlanView>(`/api/pm-plans/${id}`);
  return data;
}

/** Создать план ППР (POST /api/pm-plans; DISPATCHER, ADMIN, OPERATIONS_HEAD). */
export async function createPmPlan(request: PmPlanUpsert): Promise<PmPlanView> {
  const { data } = await http.post<PmPlanView>('/api/pm-plans', request);
  return data;
}

/** Изменить план ППР (PATCH /api/pm-plans/{id}). */
export async function updatePmPlan(id: string, request: PmPlanUpsert): Promise<PmPlanView> {
  const { data } = await http.patch<PmPlanView>(`/api/pm-plans/${id}`, request);
  return data;
}

/** Архивировать план ППР (POST /api/pm-plans/{id}/archive) — isActive=false. */
export async function archivePmPlan(id: string): Promise<PmPlanView> {
  const { data } = await http.post<PmPlanView>(`/api/pm-plans/${id}/archive`);
  return data;
}

/** Сгенерировать наряды ППР (POST /api/pm-plans/{id}/generate) — массив созданных
 *  нарядов (origin=PM). Без тела запроса — все активные магазины сети плана. */
export async function generatePmPlanWorkOrders(
  id: string,
  request?: GeneratePmPlansRequest,
): Promise<WorkOrderView[]> {
  const { data } = await http.post<WorkOrderView[]>(`/api/pm-plans/${id}/generate`, request);
  return data;
}

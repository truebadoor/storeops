// Наряды и инциденты по контракту (docs/api/openapi.yaml, тег work-orders + POST /api/incidents).
// Сортировка списка жёсткая createdAt DESC (sort в контракте не экспонирован); скоупинг по ролям
// делает бэк (contractorId из токена перекрывает фильтр) — фронт его не дублирует.
// Ошибки наружу отдаёт интерцептор http.ts как ApiError (problem+json; 409 — невалидный переход).
import { http } from './http';
import { omitEmptyQuery } from './query';
import type {
  IncidentCreate,
  IncidentStatus,
  IncidentView,
  PageEnvelope,
  Priority,
  WorkOrderOrigin,
  WorkOrderStatus,
  WorkOrderView,
} from './types';

/** Фильтры и страница для GET /api/work-orders; всё опционально, пустые значения
 *  (null/undefined/'') не отправляются на бэк. */
export interface WorkOrderListParams {
  status?: WorkOrderStatus;
  origin?: WorkOrderOrigin;
  networkId?: string;
  storeId?: string;
  equipmentId?: string;
  contractorId?: string;
  technicianId?: string;
  priority?: Priority;
  /** Нарушен любой SLA-дедлайн. */
  overdueOnly?: boolean;
  /** Поиск по number/title. */
  q?: string;
  page?: number;
  size?: number;
}

/** Тело POST /api/work-orders/{id}/assign (inline-схема openapi; contractorId обязателен). */
export interface AssignWorkOrderRequest {
  contractorId: string;
  technicianId?: string;
  plannedWindowFrom?: string;
  plannedWindowTo?: string;
  comment?: string;
}

/** Параметры списка инцидентов (openapi GET /api/incidents). Скоуп директора —
 *  обязательный storeId=user.storeId (read-scope бэка форсит то же значение,
 *  IncidentService.applyReadScope; фронт ставит фильтр сам — механика W4-2). */
export interface IncidentListParams {
  storeId?: string;
  status?: IncidentStatus;
  page?: number;
  size?: number;
}

/** Список инцидентов (GET /api/incidents): PageResponse envelope. */
export async function listIncidents(
  params: IncidentListParams = {},
): Promise<PageEnvelope<IncidentView>> {
  const { data } = await http.get<PageEnvelope<IncidentView>>('/api/incidents', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Тело POST /api/work-orders/{id}/reassign (inline-схема openapi). */
export interface ReassignWorkOrderRequest {
  contractorId: string;
  technicianId?: string;
  comment?: string;
}

/** Тело POST /api/work-orders/{id}/cancel (inline-схема openapi; reason обязателен). */
export interface CancelWorkOrderRequest {
  reason: string;
}

/** Тело POST /api/work-orders/{id}/close (inline-схема openapi; comment опционален). */
export interface CloseWorkOrderRequest {
  comment?: string;
}

/** Страница списка нарядов. page/size не заданы — дефолты бэка (0/20). */
export async function listWorkOrders(
  params: WorkOrderListParams = {},
): Promise<PageEnvelope<WorkOrderView>> {
  const { data } = await http.get<PageEnvelope<WorkOrderView>>('/api/work-orders', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Наряд по id с агрегатами. 404 («Наряд … не найден») приходит как ApiError. */
export async function getWorkOrder(id: string): Promise<WorkOrderView> {
  const { data } = await http.get<WorkOrderView>(`/api/work-orders/${id}`);
  return data;
}

/** Назначить подрядчика и техника (NEW|REOPENED → ASSIGNED; SLA-дедлайны стартуют отсюда). */
export async function assignWorkOrder(
  id: string,
  request: AssignWorkOrderRequest,
): Promise<WorkOrderView> {
  const { data } = await http.post<WorkOrderView>(`/api/work-orders/${id}/assign`, request);
  return data;
}

/** Переназначить исполнителя (ASSIGNED..IN_PROGRESS → ASSIGNED). */
export async function reassignWorkOrder(
  id: string,
  request: ReassignWorkOrderRequest,
): Promise<WorkOrderView> {
  const { data } = await http.post<WorkOrderView>(`/api/work-orders/${id}/reassign`, request);
  return data;
}

/** Отменить наряд (до IN_PROGRESS включительно); reason обязателен. */
export async function cancelWorkOrder(
  id: string,
  request: CancelWorkOrderRequest,
): Promise<WorkOrderView> {
  const { data } = await http.post<WorkOrderView>(`/api/work-orders/${id}/cancel`, request);
  return data;
}

/** Закрыть наряд (ACCEPTED → CLOSED); comment опционален. */
export async function closeWorkOrder(
  id: string,
  request: CloseWorkOrderRequest = {},
): Promise<WorkOrderView> {
  const { data } = await http.post<WorkOrderView>(`/api/work-orders/${id}/close`, request);
  return data;
}

// ===================== Действия техника (W4-1) ======================
// Чек-ин и исполнение визита (фото/чек-лист/запчасти) — в visits.ts. Урок W2-4:
// ответ действия — подмножество WorkOrderView без агрегатов (history/timers/visits/…),
// перечитывание GET'ом на вызывающей стороне. 403 — чужой наряд, 409 — невалидный переход.

/** Принять в работу (ASSIGNED → ACKNOWLEDGED; только назначенный TECHNICIAN).
 *  REACTION-таймер MET. */
export async function acknowledgeWorkOrder(id: string): Promise<WorkOrderView> {
  const { data } = await http.post<WorkOrderView>(`/api/work-orders/${id}/acknowledge`);
  return data;
}

/** Отметить выезд (ACKNOWLEDGED → EN_ROUTE; только назначенный TECHNICIAN). */
export async function startEnRoute(id: string): Promise<WorkOrderView> {
  const { data } = await http.post<WorkOrderView>(`/api/work-orders/${id}/en-route`);
  return data;
}

/** Сдать работу (IN_PROGRESS → SUBMITTED; RESOLUTION-таймер MET). Гейт бэка: ≥1 фото ДО,
 *  ≥1 фото ПОСЛЕ, чек-лист по правилу шаблона — иначе 409 с человекочитаемым перечнем
 *  недостающего в detail (показывать целиком, не парсить по полям). */
export async function submitWorkOrder(id: string, comment?: string): Promise<WorkOrderView> {
  const { data } = await http.post<WorkOrderView>(
    `/api/work-orders/${id}/submit`,
    comment === undefined ? {} : { comment },
  );
  return data;
}

/** Зарегистрировать инцидент: бэк создаёт авто-наряд (origin=INCIDENT, статус NEW)
 *  и возвращает его id в workOrderId. 201 → IncidentView. */
export async function createIncident(request: IncidentCreate): Promise<IncidentView> {
  const { data } = await http.post<IncidentView>('/api/incidents', request);
  return data;
}

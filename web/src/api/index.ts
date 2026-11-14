// Публичный API-слой приложения: HTTP-клиент, ошибки RFC 7807, сессия, типы контракта.
// Весь HTTP-код приложения живёт только здесь — docs/plans/web-w1-plan.md §3.
export { http } from './http';
export { ApiError, isApiError, toApiError, type ApiErrorKind } from './problem';
export { clearToken, getToken, setToken, subscribeUnauthorized } from './token';
export { fetchMe, login, type LoginResponse } from './auth';
export {
  listWorkOrders,
  getWorkOrder,
  assignWorkOrder,
  reassignWorkOrder,
  cancelWorkOrder,
  closeWorkOrder,
  createIncident,
  type WorkOrderListParams,
  type AssignWorkOrderRequest,
  type ReassignWorkOrderRequest,
  type CancelWorkOrderRequest,
  type CloseWorkOrderRequest,
} from './workOrders';
export {
  DIRECTORY_PAGE_SIZE,
  listNetworks,
  listStores,
  listContractors,
  listTechnicians,
  getEquipment,
  listEquipment,
} from './directories';
export type { RoleName, CurrentUserView } from './types';
export type {
  Priority,
  WorkOrderStatus,
  WorkOrderOrigin,
  WorkOrderView,
  ChecklistTemplateItem,
  StatusHistoryEntry,
  SlaTimerView,
  SlaTimerKind,
  SlaTimerStatus,
  VisitView,
  VisitStatus,
  VisitChecklistItem,
  AttachmentView,
  AttachmentKind,
  PartConsumptionView,
  AcceptanceView,
  AcceptanceDecision,
  ActView,
  ActStatus,
  IncidentView,
  IncidentCreate,
  IncidentSource,
  IncidentStatus,
  NetworkView,
  StoreView,
  ContractorView,
  UserView,
  EquipmentView,
  EquipmentKind,
  EquipmentStatus,
  DirectoryStatus,
  PageEnvelope,
} from './types';

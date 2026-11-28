// Типы API — перенесены из docs/api/openapi.yaml 1:1 (компонент: schemas.<имя>).
// Контракт b2b и зафиксирован до параллельной разработки; менять только вместе
// с контрактом (docs/plans/web-w1-plan.md §2.5).

/** Роль пользователя (openapi: RoleName). */
export type RoleName =
  | 'DISPATCHER'
  | 'OPERATIONS_HEAD'
  | 'NETWORK_MANAGER'
  | 'STORE_DIRECTOR'
  | 'CONTRACTOR_MANAGER'
  | 'TECHNICIAN'
  | 'ADMIN';

/** Текущий пользователь и его скоуп (openapi: CurrentUserView). */
export interface CurrentUserView {
  id: string;
  username: string;
  fullName: string;
  roles: RoleName[];
  networkId?: string | null;
  storeId?: string | null;
  contractorId?: string | null;
}

// =========================== Наряды и инциденты (W2-1) ==========================

/** Приоритет (openapi: Priority). */
export type Priority = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL';

/** Статус наряда (openapi: WorkOrderStatus). */
export type WorkOrderStatus =
  | 'NEW'
  | 'ASSIGNED'
  | 'ACKNOWLEDGED'
  | 'EN_ROUTE'
  | 'IN_PROGRESS'
  | 'SUBMITTED'
  | 'ACCEPTED'
  | 'CLOSED'
  | 'REOPENED'
  | 'CANCELLED';

/** Происхождение наряда: инцидент или ППР (openapi: WorkOrderOrigin). */
export type WorkOrderOrigin = 'INCIDENT' | 'PM';

/** Вид SLA-таймера (inline-enum openapi в SlaTimerView.kind). */
export type SlaTimerKind = 'REACTION' | 'ARRIVAL' | 'RESOLUTION';

/** Состояние SLA-таймера (inline-enum openapi в SlaTimerView.status). */
export type SlaTimerStatus = 'ACTIVE' | 'MET' | 'BREACHED' | 'CANCELLED';

/** SLA-таймер наряда (openapi: SlaTimerView). */
export interface SlaTimerView {
  id: string;
  kind: SlaTimerKind;
  dueAt: string;
  status: SlaTimerStatus;
  escalatedLevel?: number;
  breachedAt?: string | null;
}

/** Запись истории статусов наряда (openapi: StatusHistoryEntry). */
export interface StatusHistoryEntry {
  /** openapi: integer int64 — в TS число. */
  id?: number;
  fromStatus?: WorkOrderStatus | null;
  toStatus: WorkOrderStatus;
  actorUserId?: string | null;
  /** openapi: имя актёра перехода (резолв по справочнику; null = не резолвилось). */
  actorUserName?: string | null;
  comment?: string | null;
  occurredAt: string;
}

/** Ответ пункта чек-листа визита (openapi oneOf в VisitView.checklistResult): пункт шаблона
 *  (id — подпись в WorkOrderView.checklistTemplate) ЛИБО свободный пункт (label, без id). */
export type VisitChecklistItem =
  | { id: string; answer: 'OK' | 'FAIL' | 'NA'; comment?: string }
  | { label: string; answer: 'OK' | 'FAIL' | 'NA'; comment?: string };

/** Статус визита техника (inline-enum openapi в VisitView.status). INTERRUPTED (#285) —
 *  наряд переназначен или отменён до сдачи: визит прерван, checkoutAt — момент прерывания. */
export type VisitStatus = 'IN_PROGRESS' | 'COMPLETED' | 'INTERRUPTED';

/** Визит техника по наряду (openapi: VisitView). */
export interface VisitView {
  id: string;
  workOrderId: string;
  technicianId: string;
  clientOperationId?: string | null;
  checkinAt: string;
  checkoutAt?: string | null;
  latitude?: number | null;
  longitude?: number | null;
  geofenceOk: boolean;
  /** Источник координат чек-ина (#180) — честный маркер для отчётов. */
  coordinateSource: 'GPS' | 'MANUAL';
  distanceM?: number | null;
  checklistResult?: VisitChecklistItem[];
  status: VisitStatus;
  attachments?: AttachmentView[];
}

/** Тип вложения (inline-enum openapi в AttachmentView.kind). */
export type AttachmentKind = 'PHOTO_BEFORE' | 'PHOTO_AFTER' | 'DOCUMENT' | 'CHECKLIST_PHOTO';

/** Вложение (фото/документ) наряда или визита (openapi: AttachmentView). */
export interface AttachmentView {
  id: string;
  kind: AttachmentKind;
  contentType: string;
  /** openapi: integer int64 — в TS число. */
  sizeBytes: number;
  workOrderId?: string | null;
  visitId?: string | null;
  originalName?: string | null;
  uploadedBy?: string | null;
  uploadedAt: string;
  downloadUrl?: string;
}

/** Элемент чек-листа — копия шаблона ППР-плана в наряде (openapi: WorkOrderView.checklistTemplate). */
export interface ChecklistTemplateItem {
  id: string;
  label: string;
}

/** Вид оборудования (openapi: EquipmentKind). */
export type EquipmentKind = 'REFRIGERATION' | 'HVAC' | 'ELECTRICAL' | 'SECURITY' | 'OTHER';

/** Статус оборудования (inline-enum openapi в EquipmentView.status). */
export type EquipmentStatus = 'ACTIVE' | 'UNDER_REPAIR' | 'DECOMMISSIONED' | 'ARCHIVED';

/** Оборудование магазина (openapi: EquipmentView). */
export interface EquipmentView {
  id: string;
  storeId: string;
  code: string;
  name: string;
  kind: EquipmentKind;
  model?: string | null;
  serialNumber?: string | null;
  qrCode?: string | null;
  /** openapi: format date, nullable — в TS строка ГГГГ-ММ-ДД. */
  installedAt?: string | null;
  warrantyUntil?: string | null;
  status: EquipmentStatus;
}

/** Израсходованная запчасть по наряду (openapi: PartConsumptionView). */
export interface PartConsumptionView {
  id: string;
  workOrderId: string;
  name: string;
  partCode?: string | null;
  quantity: number;
  unit: string;
  unitPrice?: number | null;
  comment?: string | null;
  recordedBy?: string | null;
  createdAt: string;
}

/** Решение приёмки магазином (inline-enum openapi в AcceptanceView.decision). */
export type AcceptanceDecision = 'ACCEPTED' | 'REJECTED';

/** Тело POST /api/work-orders/{id}/acceptance (openapi oneOf): комментарий опционален
 *  при принятии и ОБЯЗАТЕЛЕН при отклонении (причина; бэк — 400 на пустой/blank). */
export type AcceptanceRequest =
  | { decision: 'ACCEPTED'; comment?: string }
  | { decision: 'REJECTED'; comment: string };

/** Приёмка наряда магазином (openapi: AcceptanceView). */
export interface AcceptanceView {
  id: string;
  workOrderId: string;
  decision: AcceptanceDecision;
  comment?: string | null;
  decidedBy: string;
  /** openapi: имя принявшего решение (резолв по справочнику; null = не резолвилось). */
  decidedByName?: string | null;
  decidedAt: string;
}

/** Статус акта (inline-enum openapi в ActView.status). */
export type ActStatus = 'DRAFT' | 'CONFIRMED' | 'CANCELLED';

/** Акт выполненных работ по наряду (openapi: ActView). */
export interface ActView {
  id: string;
  workOrderId: string;
  number: string;
  amount: number;
  currency: string;
  status: ActStatus;
  payload?: Record<string, unknown> | null;
  createdAt: string;
  confirmedAt?: string | null;
  confirmedBy?: string | null;
}

/** Фильтры списка актов GET /api/acts (openapi, тег acts; скоуп подрядчика
 *  форсится бэком — UI шлёт явный contractorId, урок W4-2). */
export interface ActListParams {
  status?: ActStatus;
  contractorId?: string;
  networkId?: string;
  from?: string;
  to?: string;
  page?: number;
  size?: number;
}

/** Тело POST /api/acts/{id}/confirm (inline-схема openapi): финальная сумма
 *  подтверждения опциональна — без неё остаётся сумма акта. */
export interface ConfirmActRequest {
  amount?: number;
}

// ============================== Уведомления (W7) ================================

/** Канал доставки уведомления (openapi NotificationView.channel; в пилоте бэк
 *  создаёт только IN_APP). */
export type NotificationChannel = 'IN_APP' | 'EMAIL' | 'SMS';

/** Уведомление пользователя (openapi: NotificationView — расхождение контракта
 *  и бэка задокументировано #245: фактически вместо isRead — `readAt`, у
 *  непрочитанных ключ отсутствует; непрочитанность = `readAt == null`). Все события
 *  пайплайна — нарядные: entityType = "work_order", entityId = id наряда (у
 *  SLA-событий — "<workOrderId>.<timerKind>", переход берёт часть до точки). */
export interface NotificationView {
  id: string;
  eventType: string;
  title: string;
  body?: string | null;
  entityType?: string | null;
  entityId?: string | null;
  channel: NotificationChannel;
  readAt?: string | null;
  createdAt: string;
}

/** Фильтры списка уведомлений GET /api/notifications (openapi; скоуп = текущий
 *  пользователь, задаётся бэком). */
export interface NotificationListParams {
  unreadOnly?: boolean;
  page?: number;
  size?: number;
}

/** Ответ GET /api/notifications/unread-count (inline-схема openapi). */
export interface NotificationUnreadCount {
  count: number;
}

/** Наряд — единая сущность инцидентов и ППР (различие через origin; openapi: WorkOrderView).
 *  Обязательные поля — по required схемы; агрегаты (statusHistory/slaTimers/visits/parts/…)
 *  заполняет только GET /api/work-orders/{id} — элементы списка отдают их без них. */
export interface WorkOrderView {
  id: string;
  number: string;
  networkId: string;
  storeId: string;
  storeName?: string;
  equipmentId?: string | null;
  origin: WorkOrderOrigin;
  incidentId?: string | null;
  pmPlanId?: string | null;
  title: string;
  description?: string | null;
  priority: Priority;
  slaPolicyId?: string | null;
  status: WorkOrderStatus;
  contractorId?: string | null;
  contractorName?: string | null;
  technicianId?: string | null;
  technicianName?: string | null;
  plannedWindowFrom?: string | null;
  plannedWindowTo?: string | null;
  reactionDeadline?: string | null;
  arrivalDeadline?: string | null;
  resolutionDeadline?: string | null;
  reactionBreached?: boolean;
  arrivalBreached?: boolean;
  resolutionBreached?: boolean;
  cancelReason?: string | null;
  createdBy?: string | null;
  /** openapi: имя создателя (резолв по справочнику; null = не резолвилось). */
  createdByName?: string | null;
  createdAt: string;
  acceptedAt?: string | null;
  closedAt?: string | null;
  /** Чек-лист ППР — копия шаблона плана на момент создания (только origin=PM; nullable). */
  checklistTemplate?: ChecklistTemplateItem[] | null;
  statusHistory?: StatusHistoryEntry[];
  slaTimers?: SlaTimerView[];
  visits?: VisitView[];
  parts?: PartConsumptionView[];
  acceptances?: AcceptanceView[];
  act?: ActView;
  attachments?: AttachmentView[];
}

/** Источник инцидента (openapi: IncidentSource). */
export type IncidentSource = 'MANUAL' | 'TELEMETRY' | 'PM';

/** Статус инцидента (openapi: IncidentStatus). */
export type IncidentStatus = 'REGISTERED' | 'IN_PROGRESS' | 'RESOLVED' | 'CANCELLED';

/** Инцидент (openapi: IncidentView). */
export interface IncidentView {
  id: string;
  networkId: string;
  storeId: string;
  equipmentId?: string | null;
  sensorId?: string | null;
  source: IncidentSource;
  category: string;
  priority: Priority;
  description: string;
  status: IncidentStatus;
  /** id авто-наряда, созданного бэком вместе с инцидентом (origin=INCIDENT). */
  workOrderId?: string | null;
  registeredBy?: string | null;
  /** openapi W5-1: имя регистратора (batch-обогащение; null — авто-инциденты сенсоров
   *  и пользователи вне справочника). */
  registeredByName?: string | null;
  registeredAt: string;
  resolvedAt?: string | null;
}

/** Тело регистрации инцидента (openapi: IncidentCreate); бэк создаёт наряд автоматически. */
export interface IncidentCreate {
  storeId: string;
  equipmentId?: string | null;
  /** Категория до 64 символов (maxLength в openapi). */
  category: string;
  priority: Priority;
  description: string;
}

// ======================== Справочники для селектов (W2-1) ========================

/** Статус записи справочника (inline-enum openapi в *View справочников). */
export type DirectoryStatus = 'ACTIVE' | 'ARCHIVED';

/** Торговая сеть (openapi: NetworkView). */
export interface NetworkView {
  id: string;
  code: string;
  name: string;
  status: DirectoryStatus;
  createdAt: string;
}

/** Магазин (openapi: StoreView). */
export interface StoreView {
  id: string;
  networkId: string;
  serviceZoneId?: string | null;
  code: string;
  name: string;
  address?: string | null;
  latitude?: number | null;
  longitude?: number | null;
  timezone: string;
  status: DirectoryStatus;
}

/** Подрядчик (openapi: ContractorView). */
export interface ContractorView {
  id: string;
  name: string;
  inn?: string | null;
  phone?: string | null;
  email?: string | null;
  contactPerson?: string | null;
  status: DirectoryStatus;
}

/** Сервисная зона (openapi: ServiceZoneView). */
export interface ServiceZoneView {
  id: string;
  name: string;
  description?: string | null;
  status: DirectoryStatus;
}

/** Датчик (openapi: SensorView); kind — свободная строка, не enum. */
export interface SensorView {
  id: string;
  equipmentId: string;
  storeId: string;
  code: string;
  kind: string;
  unit?: string | null;
  minValue?: number | null;
  maxValue?: number | null;
  status: DirectoryStatus;
}

/** SLA-политика (openapi: SlaPolicyView). */
export interface SlaPolicyView {
  id: string;
  code: string;
  name: string;
  priority: Priority;
  reactionMinutes: number;
  arrivalMinutes: number;
  resolutionMinutes: number;
  workingHours?: Record<string, unknown> | null;
  status: DirectoryStatus;
}

/** Пользователь (openapi: UserView); из справочников нужны техники. */
export interface UserView {
  id: string;
  username: string;
  fullName: string;
  email?: string | null;
  phone?: string | null;
  roles: RoleName[];
  networkId?: string | null;
  storeId?: string | null;
  contractorId?: string | null;
  isActive: boolean;
}

// ================ Справочники, договоры и ППР: полный контракт (W3-2) ==============
// Views сетей/зон/магазинов/оборудования/датчиков/подрядчиков/SLA объявлены выше
// (W2-1 — те же компоненты openapi). Здесь — недостающие View и Upsert-схемы
// (components.schemas.*Upsert) 1:1 контракту: обязательные поля — по required.

/** Статус договора (inline-enum openapi в ContractView.status). */
export type ContractStatus = 'DRAFT' | 'ACTIVE' | 'EXPIRED' | 'TERMINATED';

/** Вид ППР-плана (openapi: PmPlanKind). */
export type PmPlanKind = 'MONTHLY' | 'QUARTERLY' | 'SEMI_ANNUAL' | 'ANNUAL' | 'CUSTOM';

/** Договор (openapi: ContractView); zoneIds — набор зон обслуживания. */
export interface ContractView {
  id: string;
  contractorId: string;
  networkId: string;
  number: string;
  /** openapi: format date — строка ГГГГ-ММ-ДД. */
  validFrom: string;
  validUntil: string;
  status: ContractStatus;
  zoneIds?: string[];
}

/** План ППР (openapi: PmPlanView); isActive=false — архивный план. */
export interface PmPlanView {
  id: string;
  networkId: string;
  name: string;
  kind: PmPlanKind;
  equipmentKind?: EquipmentKind | null;
  description?: string | null;
  durationHours: number;
  slaPolicyId?: string | null;
  checklistTemplate?: ChecklistTemplateItem[];
  isActive: boolean;
  /** openapi: format date-time. */
  nextDueAt?: string | null;
  /** Автор плана (openapi: nullable uuid); null — не задан. */
  createdBy?: string | null;
  /** openapi: format date-time. */
  createdAt: string;
}

/** Создание/изменение сети (openapi: NetworkUpsert). */
export interface NetworkUpsert {
  /** До 32 символов (maxLength в openapi). */
  code: string;
  name: string;
}

/** Создание/изменение сервисной зоны (openapi: ServiceZoneUpsert). */
export interface ServiceZoneUpsert {
  name: string;
  description?: string;
}

/** Создание/изменение магазина (openapi: StoreUpsert). */
export interface StoreUpsert {
  networkId: string;
  serviceZoneId?: string | null;
  /** До 32 символов (maxLength в openapi). */
  code: string;
  name: string;
  address?: string;
  latitude?: number | null;
  longitude?: number | null;
  /** По умолчанию бэка — Europe/Moscow. */
  timezone?: string;
}

/** Создание/изменение оборудования (openapi: EquipmentUpsert). */
export interface EquipmentUpsert {
  storeId: string;
  /** До 64 символов (maxLength в openapi). */
  code: string;
  name: string;
  kind: EquipmentKind;
  model?: string;
  serialNumber?: string;
  qrCode?: string;
  /** openapi: format date — строка ГГГГ-ММ-ДД. */
  installedAt?: string;
  warrantyUntil?: string;
}

/** Создание/изменение датчика (openapi: SensorUpsert); kind — свободная строка. */
export interface SensorUpsert {
  equipmentId: string;
  storeId: string;
  /** До 64 символов (maxLength в openapi). */
  code: string;
  kind: string;
  unit?: string;
  minValue?: number | null;
  maxValue?: number | null;
}

/** Создание/изменение подрядчика (openapi: ContractorUpsert). */
export interface ContractorUpsert {
  name: string;
  /** ИНН: ^[0-9]{10,12}$ (pattern в openapi). */
  inn?: string;
  phone?: string;
  email?: string;
  contactPerson?: string;
}

/** Создание/изменение договора (openapi: ContractUpsert); zoneIds — полный набор зон. */
export interface ContractUpsert {
  contractorId: string;
  networkId: string;
  number: string;
  /** openapi: format date — строка ГГГГ-ММ-ДД. */
  validFrom: string;
  validUntil: string;
  zoneIds?: string[];
}

/** Создание/изменение SLA-политики (openapi: SlaPolicyUpsert). */
export interface SlaPolicyUpsert {
  /** До 32 символов (maxLength в openapi). */
  code: string;
  name: string;
  priority: Priority;
  reactionMinutes: number;
  arrivalMinutes: number;
  resolutionMinutes: number;
  /** Структура — по openapi (свободный объект, nullable). */
  workingHours?: Record<string, unknown> | null;
}

/** Создание/изменение плана ППР (openapi: PmPlanUpsert). */
export interface PmPlanUpsert {
  networkId: string;
  name: string;
  kind: PmPlanKind;
  equipmentKind?: EquipmentKind | null;
  description?: string;
  /** По умолчанию бэка — 2. */
  durationHours?: number;
  slaPolicyId?: string | null;
  checklistTemplate?: ChecklistTemplateItem[];
  /** openapi: format date-time. */
  nextDueAt?: string | null;
}

// ==================== Исполнительский контур техника (W4-1) ========================
// Тела запросов visits-контура 1:1 openapi (docs/api/openapi.yaml, тег visits):
// CheckInRequest/ChecklistUpdateRequest — inline-схемы операций, PartConsumptionUpsert —
// components.schemas. View-типы (VisitView/AttachmentView/PartConsumptionView) объявлены выше (W2-1).

/** Тело POST /api/work-orders/{id}/check-in (inline-схема openapi): координаты обязательны. */
export interface CheckInRequest {
  /** Широта, -90..90. */
  latitude: number;
  /** Долгота, -180..180. */
  longitude: number;
  /** Идемпотентность операции: UUID на попытку; без него повторный чек-ин — 409. */
  clientOperationId?: string;
  /** Источник координат чек-ина (#180): GPS-фикс или введены техником вручную. */
  source: 'GPS' | 'MANUAL';
  /** Точность геолокации, метры; только для source=GPS (MANUAL с accuracyM — 400). */
  accuracyM?: number;
}

/** Вид фото визита (inline-enum openapi в /api/visits/{visitId}/photos). */
export type PhotoKind = 'PHOTO_BEFORE' | 'PHOTO_AFTER' | 'CHECKLIST_PHOTO';

/** Пункт результата чек-листа — тело PUT /api/visits/{visitId}/checklist (openapi oneOf): пункт
 *  шаблона (наряд с шаблоном: id из checklistTemplate, подпись — из шаблона) ЛИБО свободный пункт
 *  (наряд без шаблона: текст label, без id); ровно одно из двух, иначе 400. */
export type ChecklistItemUpdate =
  | { id: string; answer: 'OK' | 'FAIL' | 'NA'; comment?: string }
  | { label: string; answer: 'OK' | 'FAIL' | 'NA'; comment?: string };

/** Тело PUT /api/visits/{visitId}/checklist (inline-схема openapi): PUT перезаписывает чек-лист целиком. */
export interface ChecklistUpdateRequest {
  items: ChecklistItemUpdate[];
}

/** Расход запчасти — создание (openapi: PartConsumptionUpsert; quantity > 0). */
export interface PartConsumptionUpsert {
  name: string;
  partCode?: string;
  /** Больше нуля (exclusiveMinimum в openapi). */
  quantity: number;
  /** По умолчанию бэка — «шт». */
  unit?: string;
  unitPrice?: number | null;
  /** До 500 символов (maxLength в openapi). */
  comment?: string;
}

// ================================ Пагинация =====================================

/** Конверт страницы списка (openapi: PageEnvelope + content из PageResponse_<T>).
 *  OpenAPI собирает ответ allOf-ом из PageEnvelope и content: T[] — здесь склеены
 *  в один generic. totalElements — int64, в TS число. */
export interface PageEnvelope<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

// ====================== Админ-контур: пользователи и аудит (W8-1) ==================
// Тела запросов/журнал 1:1 openapi (docs/api/openapi.yaml, теги users/audit).
// UserView/RoleName объявлены выше (W2-1/W1); здесь — Upsert/Patch и журнал аудита.

/** Создание пользователя (openapi: UserUpsert): пароль ≥ 8, ролей ≥ 1 (инвариант
 *  агрегата → иначе 409); скоупы зависят от ролей — см. план W8 §3. */
export interface UserUpsert {
  username: string;
  password: string;
  fullName: string;
  email?: string;
  phone?: string;
  roles: RoleName[];
  networkId?: string | null;
  storeId?: string | null;
  contractorId?: string | null;
}

/** Изменение пользователя (openapi: UserPatch). Семантика бэка — аддитивная:
 *  отсутствующее/null поле = «не менять», очистить email/phone/скоуп через API
 *  нельзя; roles заменяется набором целиком; password (≥ 8) = сброс пароля;
 *  isActive = блокировка/разблокировка. */
export interface UserPatch {
  fullName?: string;
  email?: string;
  phone?: string;
  password?: string;
  roles?: RoleName[];
  networkId?: string | null;
  storeId?: string | null;
  contractorId?: string | null;
  isActive?: boolean;
}

/** Запись журнала аудита (openapi: AuditEntryView), read-only. Пишется AuditWriter'ом
 *  по всем outbox-событиям (action = тип события: wo.*, act.*, user.created/…) и
 *  логинам (action login_success/login_failure, entityType auth). */
export interface AuditEntryView {
  id: number;
  occurredAt: string;
  actorUserId?: string | null;
  actorUsername?: string | null;
  action: string;
  entityType: string;
  entityId?: string | null;
  networkId?: string | null;
  payload?: Record<string, unknown> | null;
}

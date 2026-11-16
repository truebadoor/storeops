// Справочники (docs/api/openapi.yaml, тег directory): селекты экранов W2 — только
// чтение одной страницей (объём пилота заведомо меньше страницы, issue W2-1), и
// полный контракт-слой W3-2 для страниц-справочников — серверная пагинация 20/50,
// CRUD и архивация (DELETE в контракте нет, архивация односторонняя). Функции
// селектов W2 (listNetworks/listStores/listContractors) не менялись; их полные
// аналоги для страниц названы с суффиксом Page.
import { http } from './http';
import { omitEmptyQuery } from './query';
import type {
  ContractorView,
  DirectoryStatus,
  EquipmentKind,
  EquipmentStatus,
  EquipmentUpsert,
  EquipmentView,
  NetworkUpsert,
  NetworkView,
  PageEnvelope,
  SensorUpsert,
  SensorView,
  ServiceZoneUpsert,
  ServiceZoneView,
  StoreUpsert,
  StoreView,
  UserView,
} from './types';

/** Размер одной страницы справочника — покрывает пилот с запасом. */
export const DIRECTORY_PAGE_SIZE = 200;

/** Список сетей (GET /api/networks) — одной страницей. */
export async function listNetworks(): Promise<PageEnvelope<NetworkView>> {
  const { data } = await http.get<PageEnvelope<NetworkView>>('/api/networks', {
    params: { page: 0, size: DIRECTORY_PAGE_SIZE },
  });
  return data;
}

/** Список магазинов (GET /api/stores) — одной страницей; networkId — каскад по сети. */
export async function listStores(networkId?: string): Promise<PageEnvelope<StoreView>> {
  const { data } = await http.get<PageEnvelope<StoreView>>('/api/stores', {
    params: omitEmptyQuery({ page: 0, size: DIRECTORY_PAGE_SIZE, networkId }),
  });
  return data;
}

/** Список подрядчиков (GET /api/contractors) — одной страницей. */
export async function listContractors(): Promise<PageEnvelope<ContractorView>> {
  const { data } = await http.get<PageEnvelope<ContractorView>>('/api/contractors', {
    params: { page: 0, size: DIRECTORY_PAGE_SIZE },
  });
  return data;
}

/** Техники подрядчика (GET /api/users?role=TECHNICIAN&contractorId=<id>) —
 *  каскад для assign/reassign: у подрядчика свои техники. */
export async function listTechnicians(contractorId: string): Promise<PageEnvelope<UserView>> {
  const { data } = await http.get<PageEnvelope<UserView>>('/api/users', {
    params: omitEmptyQuery({ role: 'TECHNICIAN', contractorId, page: 0, size: DIRECTORY_PAGE_SIZE }),
  });
  return data;
}

/** Оборудование по id (GET /api/equipment/{id}) — имя/код оборудования в карточке наряда
 *  (WorkOrderView несёт только equipmentId). */
export async function getEquipment(id: string): Promise<EquipmentView> {
  const { data } = await http.get<EquipmentView>(`/api/equipment/${id}`);
  return data;
}

/** Оборудование магазина (GET /api/equipment?storeId=<id>) — каскад для формы инцидента
 *  (W2-5): у магазина своё оборудование. */
export async function listEquipment(storeId?: string): Promise<PageEnvelope<EquipmentView>> {
  const { data } = await http.get<PageEnvelope<EquipmentView>>('/api/equipment', {
    params: omitEmptyQuery({ storeId, page: 0, size: DIRECTORY_PAGE_SIZE }),
  });
  return data;
}

// ======================= W3-2: контракт-слой справочников ========================
// Серверная пагинация (page/size), пустые фильтры не отправляются (omitEmptyQuery).
// Ошибки наружу отдаёт интерцептор http.ts как ApiError (problem+json): 400 —
// валидация (errors[] «поле: сообщение»), 403 — нет роли, 409 — конфликт
// (дубликат кода/ИНН, активные ссылки при архивации).

/** Фильтры страницы справочника (page/size + фильтры конкретного эндпоинта). */
export interface NetworkListParams {
  status?: DirectoryStatus;
  /** Поиск по code/name (серверный, добавлен в бэк #133); W3-3 использует. */
  q?: string;
  page?: number;
  size?: number;
}

export interface ServiceZoneListParams {
  status?: DirectoryStatus;
  page?: number;
  size?: number;
}

export interface StoreListParams {
  networkId?: string;
  zoneId?: string;
  status?: DirectoryStatus;
  /** Поиск по code/name/address. */
  q?: string;
  page?: number;
  size?: number;
}

export interface EquipmentListParams {
  storeId?: string;
  kind?: EquipmentKind;
  status?: EquipmentStatus;
  /** Поиск по code/name/serial/qr. */
  q?: string;
  page?: number;
  size?: number;
}

export interface SensorListParams {
  storeId?: string;
  equipmentId?: string;
  page?: number;
  size?: number;
}

/** Список сетей страницей (GET /api/networks). */
export async function listNetworksPage(
  params: NetworkListParams = {},
): Promise<PageEnvelope<NetworkView>> {
  const { data } = await http.get<PageEnvelope<NetworkView>>('/api/networks', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Сеть по id (GET /api/networks/{id}). */
export async function getNetwork(id: string): Promise<NetworkView> {
  const { data } = await http.get<NetworkView>(`/api/networks/${id}`);
  return data;
}

/** Создать сеть (POST /api/networks, ADMIN); 409 — дубликат code. */
export async function createNetwork(request: NetworkUpsert): Promise<NetworkView> {
  const { data } = await http.post<NetworkView>('/api/networks', request);
  return data;
}

/** Изменить сеть (PATCH /api/networks/{id}, ADMIN). */
export async function updateNetwork(id: string, request: NetworkUpsert): Promise<NetworkView> {
  const { data } = await http.patch<NetworkView>(`/api/networks/${id}`, request);
  return data;
}

/** Архивировать сеть (POST /api/networks/{id}/archive); 409 — есть активные магазины. */
export async function archiveNetwork(id: string): Promise<NetworkView> {
  const { data } = await http.post<NetworkView>(`/api/networks/${id}/archive`);
  return data;
}

/** Список сервисных зон страницей (GET /api/service-zones). */
export async function listServiceZonesPage(
  params: ServiceZoneListParams = {},
): Promise<PageEnvelope<ServiceZoneView>> {
  const { data } = await http.get<PageEnvelope<ServiceZoneView>>('/api/service-zones', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Сервисная зона по id (GET /api/service-zones/{id}). */
export async function getServiceZone(id: string): Promise<ServiceZoneView> {
  const { data } = await http.get<ServiceZoneView>(`/api/service-zones/${id}`);
  return data;
}

/** Создать зону (POST /api/service-zones, ADMIN). */
export async function createServiceZone(request: ServiceZoneUpsert): Promise<ServiceZoneView> {
  const { data } = await http.post<ServiceZoneView>('/api/service-zones', request);
  return data;
}

/** Изменить зону (PATCH /api/service-zones/{id}, ADMIN). */
export async function updateServiceZone(
  id: string,
  request: ServiceZoneUpsert,
): Promise<ServiceZoneView> {
  const { data } = await http.patch<ServiceZoneView>(`/api/service-zones/${id}`, request);
  return data;
}

/** Архивировать зону (POST /api/service-zones/{id}/archive, W3-1); 409 — активные магазины. */
export async function archiveServiceZone(id: string): Promise<ServiceZoneView> {
  const { data } = await http.post<ServiceZoneView>(`/api/service-zones/${id}/archive`);
  return data;
}

/** Список магазинов страницей (GET /api/stores). */
export async function listStoresPage(
  params: StoreListParams = {},
): Promise<PageEnvelope<StoreView>> {
  const { data } = await http.get<PageEnvelope<StoreView>>('/api/stores', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Магазин по id (GET /api/stores/{id}). */
export async function getStore(id: string): Promise<StoreView> {
  const { data } = await http.get<StoreView>(`/api/stores/${id}`);
  return data;
}

/** Создать магазин (POST /api/stores; ADMIN, NETWORK_MANAGER своей сети); 409 — дубликат. */
export async function createStore(request: StoreUpsert): Promise<StoreView> {
  const { data } = await http.post<StoreView>('/api/stores', request);
  return data;
}

/** Изменить магазин (PATCH /api/stores/{id}; ADMIN, NETWORK_MANAGER своей сети). */
export async function updateStore(id: string, request: StoreUpsert): Promise<StoreView> {
  const { data } = await http.patch<StoreView>(`/api/stores/${id}`, request);
  return data;
}

/** Архивировать магазин (POST /api/stores/{id}/archive); каскадно архивирует
 *  активное оборудование магазина, повторный вызов идемпотентен. */
export async function archiveStore(id: string): Promise<StoreView> {
  const { data } = await http.post<StoreView>(`/api/stores/${id}/archive`);
  return data;
}

/** Список оборудования страницей (GET /api/equipment). */
export async function listEquipmentPage(
  params: EquipmentListParams = {},
): Promise<PageEnvelope<EquipmentView>> {
  const { data } = await http.get<PageEnvelope<EquipmentView>>('/api/equipment', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Создать оборудование (POST /api/equipment; ADMIN, NETWORK_MANAGER); 409 — дубликат. */
export async function createEquipment(request: EquipmentUpsert): Promise<EquipmentView> {
  const { data } = await http.post<EquipmentView>('/api/equipment', request);
  return data;
}

/** Изменить оборудование (PATCH /api/equipment/{id}; ADMIN, NETWORK_MANAGER). */
export async function updateEquipment(
  id: string,
  request: EquipmentUpsert,
): Promise<EquipmentView> {
  const { data } = await http.patch<EquipmentView>(`/api/equipment/${id}`, request);
  return data;
}

/** Архивировать оборудование (POST /api/equipment/{id}/archive); идемпотентно. */
export async function archiveEquipment(id: string): Promise<EquipmentView> {
  const { data } = await http.post<EquipmentView>(`/api/equipment/${id}/archive`);
  return data;
}

/** Список датчиков страницей (GET /api/sensors). */
export async function listSensorsPage(
  params: SensorListParams = {},
): Promise<PageEnvelope<SensorView>> {
  const { data } = await http.get<PageEnvelope<SensorView>>('/api/sensors', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Датчик по id (GET /api/sensors/{id}). */
export async function getSensor(id: string): Promise<SensorView> {
  const { data } = await http.get<SensorView>(`/api/sensors/${id}`);
  return data;
}

/** Создать датчик (POST /api/sensors; ADMIN, NETWORK_MANAGER); 409 — дубликат. */
export async function createSensor(request: SensorUpsert): Promise<SensorView> {
  const { data } = await http.post<SensorView>('/api/sensors', request);
  return data;
}

/** Изменить датчик (PATCH /api/sensors/{id}; ADMIN, NETWORK_MANAGER). */
export async function updateSensor(id: string, request: SensorUpsert): Promise<SensorView> {
  const { data } = await http.patch<SensorView>(`/api/sensors/${id}`, request);
  return data;
}

/** Архивировать датчик (POST /api/sensors/{id}/archive, W3-1); без ссылочных
 *  ограничений, идемпотентно. */
export async function archiveSensor(id: string): Promise<SensorView> {
  const { data } = await http.post<SensorView>(`/api/sensors/${id}/archive`);
  return data;
}

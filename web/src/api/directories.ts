// Справочники для селектов экранов W2 — только чтение (docs/api/openapi.yaml).
// Загрузка одной страницей: объём пилота (3 сети, единицы магазинов/подрядчиков,
// техники по подрядчику) заведомо меньше одной страницы (issue W2-1).
import { http } from './http';
import { omitEmptyQuery } from './query';
import type {
  ContractorView,
  EquipmentView,
  NetworkView,
  PageEnvelope,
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

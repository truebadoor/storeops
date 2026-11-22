// Общие данные экранов «Пользователи» кабинета /admin (W8-2): русские названия
// ролей и словари скоупов. Отдельно от компонентов — react-refresh требует,
// чтобы файл компонента экспортировал только компоненты.
import type { ContractorView, NetworkView, RoleName, StoreView } from '../api';

/** Русские названия ролей (кабинет /admin — единственный потребитель). */
export const ROLE_LABELS: Record<RoleName, string> = {
  DISPATCHER: 'Диспетчер',
  OPERATIONS_HEAD: 'Руководитель операций',
  NETWORK_MANAGER: 'Менеджер сети',
  STORE_DIRECTOR: 'Директор магазина',
  CONTRACTOR_MANAGER: 'Менеджер подрядчика',
  TECHNICIAN: 'Техник',
  ADMIN: 'Администратор',
};

/** Словари скоупов — предзагружены UsersPage (size=100, пилотный масштаб). */
export interface ScopeDictionaries {
  networks: NetworkView[];
  stores: StoreView[];
  contractors: ContractorView[];
}

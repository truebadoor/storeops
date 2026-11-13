// Конфиг «роль → кабинеты» — таблица из issue W1-4. Единственное место, где
// перечисляется соответствие ролей и кабинетов; состав пунктов уточнится в W2–W8.
import type { RoleName } from '../api/types';

/** Кабинет: роут, название в меню и роли, которым он доступен. */
export interface CabinetConfig {
  path: string;
  label: string;
  roles: RoleName[];
}

// Порядок = приоритет: первый доступный пользователю кабинет — дефолтный после логина.
export const CABINETS: readonly CabinetConfig[] = [
  {
    path: '/dispatcher',
    label: 'Диспетчерская',
    roles: ['DISPATCHER', 'OPERATIONS_HEAD', 'NETWORK_MANAGER'],
  },
  { path: '/technician', label: 'Мои наряды', roles: ['TECHNICIAN'] },
  { path: '/store', label: 'Мой магазин', roles: ['STORE_DIRECTOR'] },
  { path: '/contractor', label: 'Подрядчик', roles: ['CONTRACTOR_MANAGER'] },
  { path: '/admin', label: 'Администрирование', roles: ['ADMIN'] },
];

/** Кабинеты пользователя = union по всем его ролям; порядок — приоритет конфига. */
export function cabinetsForRoles(roles: readonly RoleName[]): CabinetConfig[] {
  return CABINETS.filter((cabinet) => cabinet.roles.some((role) => roles.includes(role)));
}

/** Дефолтный кабинет после логина — первый по приоритету конфига. */
export function defaultCabinet(roles: readonly RoleName[]): CabinetConfig | undefined {
  return cabinetsForRoles(roles)[0];
}

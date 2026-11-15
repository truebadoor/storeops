// Конфиг «роль → кабинеты» — таблица из issue W1-4. Единственное место, где
// перечисляется соответствие ролей и кабинетов; состав пунктов уточнится в W2–W8.
// Иконки (#100): нужны свёрнутому Sider — без них AntD показывает первую букву label.
import { AppstoreOutlined, SettingOutlined, ShopOutlined, TeamOutlined, ToolOutlined } from '@ant-design/icons';
import type { ReactElement } from 'react';
import type { RoleName } from '../api/types';

/** Кабинет: роут, название в меню, иконка (Sider collapsed) и роли, которым он доступен. */
export interface CabinetConfig {
  path: string;
  label: string;
  icon: ReactElement;
  roles: RoleName[];
}

// Порядок = приоритет: первый доступный пользователю кабинет — дефолтный после логина.
export const CABINETS: readonly CabinetConfig[] = [
  {
    path: '/dispatcher',
    label: 'Диспетчерская',
    icon: <AppstoreOutlined />,
    roles: ['DISPATCHER', 'OPERATIONS_HEAD', 'NETWORK_MANAGER'],
  },
  { path: '/technician', label: 'Мои наряды', icon: <ToolOutlined />, roles: ['TECHNICIAN'] },
  { path: '/store', label: 'Мой магазин', icon: <ShopOutlined />, roles: ['STORE_DIRECTOR'] },
  { path: '/contractor', label: 'Подрядчик', icon: <TeamOutlined />, roles: ['CONTRACTOR_MANAGER'] },
  { path: '/admin', label: 'Администрирование', icon: <SettingOutlined />, roles: ['ADMIN'] },
];

/** Кабинеты пользователя = union по всем его ролям; порядок — приоритет конфига. */
export function cabinetsForRoles(roles: readonly RoleName[]): CabinetConfig[] {
  return CABINETS.filter((cabinet) => cabinet.roles.some((role) => roles.includes(role)));
}

/** Дефолтный кабинет после логина — первый по приоритету конфига. */
export function defaultCabinet(roles: readonly RoleName[]): CabinetConfig | undefined {
  return cabinetsForRoles(roles)[0];
}

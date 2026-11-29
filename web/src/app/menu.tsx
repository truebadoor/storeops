// Конфиг «роль → кабинеты» — таблица из issue W1-4 + разделы кабинета из issue W3-2.
// Единственное место, где перечислены кабинеты, их разделы (пункты меню) и роли.
// Иконки (#100): нужны свёрнутому Sider — без них AntD показывает первую букву label.
import {
  AppstoreOutlined,
  SettingOutlined,
  ShopOutlined,
  TeamOutlined,
  ToolOutlined,
} from '@ant-design/icons';
import type { ReactElement } from 'react';
import type { RoleName } from '../api/types';

/** Пункт раздела кабинета (issue W3-2): роут страницы справочника/плана ППР. */
export interface CabinetNavItem {
  path: string;
  label: string;
}

/** Раздел кабинета (issue W3-2) — группа пунктов меню (AntD Menu type: 'group'),
 *  без собственного роута: кликабельный пункт — сама страница раздела. */
export interface CabinetGroup {
  key: string;
  label: string;
  items: CabinetNavItem[];
}

/** Кабинет: роут, название в меню, иконка (Sider collapsed), роли и разделы. */
export interface CabinetConfig {
  path: string;
  label: string;
  icon: ReactElement;
  roles: RoleName[];
  /** Разделы кабинета — группы пунктов меню (страницы разделов — реальные экраны). */
  groups?: CabinetGroup[];
}

// Порядок = приоритет: первый доступный пользователю кабинет — дефолтный после логина.
export const CABINETS: readonly CabinetConfig[] = [
  {
    path: '/dispatcher',
    label: 'Диспетчерская',
    icon: <AppstoreOutlined />,
    // ADMIN — решение владельца 2026-11-16 (issue #118, «ADMIN может всё»): запись
    // справочников (POST/PATCH/archive) в контракте доступна только ADMIN, а без
    // этой роли ADMIN не попадал в кабинет (CabinetRouteGate) и не мог ни открыть
    // страницы, ни сохранить запись. Кабинеты W4–W8 (личные «Мои наряды» и т.п.)
    // ADMIN не добавляются.
    roles: ['DISPATCHER', 'OPERATIONS_HEAD', 'NETWORK_MANAGER', 'ADMIN'],
    // Разделы диспетчерской (W3): «Справочники» — 8 страниц W3-3…W3-7,
    // «ППР-планы» — страница W3-8.
    groups: [
      {
        key: 'dispatcher-directories',
        label: 'Справочники',
        items: [
          { path: '/dispatcher/networks', label: 'Сети' },
          { path: '/dispatcher/service-zones', label: 'Зоны обслуживания' },
          { path: '/dispatcher/stores', label: 'Магазины' },
          { path: '/dispatcher/equipment', label: 'Оборудование' },
          { path: '/dispatcher/sensors', label: 'Датчики' },
          { path: '/dispatcher/contractors', label: 'Подрядчики' },
          { path: '/dispatcher/contracts', label: 'Договоры' },
          { path: '/dispatcher/sla-policies', label: 'SLA-политики' },
        ],
      },
      {
        key: 'dispatcher-pm-plans',
        label: 'ППР-планы',
        items: [{ path: '/dispatcher/pm-plans', label: 'Планы ППР' }],
      },
    ],
  },
  { path: '/technician', label: 'Мои наряды', icon: <ToolOutlined />, roles: ['TECHNICIAN'] },
  { path: '/store', label: 'Мой магазин', icon: <ShopOutlined />, roles: ['STORE_DIRECTOR'] },
  { path: '/contractor', label: 'Подрядчик', icon: <TeamOutlined />, roles: ['CONTRACTOR_MANAGER'] },
  {
    path: '/admin',
    label: 'Администрирование',
    icon: <SettingOutlined />,
    roles: ['ADMIN'],
    // #303 (вариант A, решение владельца 2026-11-29): корень кабинета — сама
    // таблица пользователей (раньше /admin редиректил на /admin/users и дублировал
    // пункт меню); из разделов остаётся «Аудит» — страница W8-3. Роут /admin/users
    // редиректит на /admin (App.tsx) для старых глубоких ссылок.
    groups: [
      {
        key: 'admin-audit',
        label: 'Аудит',
        items: [{ path: '/admin/audit', label: 'Журнал аудита' }],
      },
    ],
  },
];

/** Кабинеты пользователя = union по всем его ролям; порядок — приоритет конфига. */
export function cabinetsForRoles(roles: readonly RoleName[]): CabinetConfig[] {
  return CABINETS.filter((cabinet) => cabinet.roles.some((role) => roles.includes(role)));
}

/** Дефолтный кабинет после логина — первый по приоритету конфига. */
export function defaultCabinet(roles: readonly RoleName[]): CabinetConfig | undefined {
  return cabinetsForRoles(roles)[0];
}

/** Пункт раздела кабинета (страница): чей это кабинет — для CabinetRouteGate. */
export interface CabinetNavRoute extends CabinetNavItem {
  cabinetPath: string;
}

/** Плоский список пунктов разделов кабинетов — для роутов разделов в App (W3-2). */
export function cabinetNavRoutes(): CabinetNavRoute[] {
  return CABINETS.flatMap((cabinet) =>
    (cabinet.groups ?? []).flatMap((group) =>
      group.items.map((item) => ({ ...item, cabinetPath: cabinet.path })),
    ),
  );
}

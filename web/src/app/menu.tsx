// Конфиг «роль → кабинеты» — таблица из issue W1-4 + разделы кабинета из issue W3-2.
// Единственное место, где перечислены кабинеты, их разделы (пункты меню) и роли,
// а также порядок пунктов меню (menuItemsForCabinets, #305).
// Иконки (#100): нужны свёрнутому Sider — без них AntD показывает первую букву label.
import {
  AppstoreOutlined,
  SettingOutlined,
  ShopOutlined,
  TeamOutlined,
  ToolOutlined,
} from '@ant-design/icons';
import type { MenuProps } from 'antd';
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
  /** #305: ключ пункта меню-якоря, сразу после которого ставится пункт этого
   *  кабинета в развёрнутом меню — корень другого кабинета (path) или заголовок
   *  группы (её key). Разрыв «корень → его разделы» — только в отображении;
   *  маршруты, гейты и дефолтный кабинет остаются по CABINETS. В свёрнутом
   *  рельсе (#301) порядок кабинетов — всегда по CABINETS. */
  menuAfter?: string;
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
    // #305 (просмотр владельца 2026-11-29, уточнение): пункт кабинета — сразу
    // после «Диспетчерская» (перед разделом «Справочники»).
    menuAfter: '/dispatcher',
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

type MenuItemEntry = NonNullable<MenuProps['items']>[number];

/**
 * Пункты меню AntD из кабинетов пользователя (корень кабинета + разделы).
 *
 * #301 (вариант A, решение владельца 2026-11-29): при collapsed разделы не
 * включаются — antd для пунктов без иконки рисует первую букву label, а заголовки
 * групп оставляет обрезанными; свёрнутый рельс = только иконки кабинетов (#100),
 * порядок — по CABINETS.
 *
 * #305: кабинет с menuAfter вставляется пунктом сразу после пункта-якоря (корень
 * другого кабинета — path, или заголовок группы — её key); кабинет без поля — в
 * своём месте по CABINETS. Якорь работает только в развёрнутом меню. Страховка:
 * якорь не найден (опечатка конфига) — пункт дописывается в конец, из меню не
 * исчезает.
 */
export function menuItemsForCabinets(
  cabinets: readonly CabinetConfig[],
  includeGroups: boolean,
): MenuProps['items'] {
  const deferredRoots = new Map<string, CabinetConfig[]>();
  if (includeGroups) {
    for (const cabinet of cabinets) {
      if (cabinet.menuAfter) {
        const list = deferredRoots.get(cabinet.menuAfter) ?? [];
        list.push(cabinet);
        deferredRoots.set(cabinet.menuAfter, list);
      }
    }
  }

  const items: MenuItemEntry[] = [];
  const injectAfter = (anchorKey: string) => {
    for (const late of deferredRoots.get(anchorKey) ?? []) {
      items.push({ key: late.path, icon: late.icon, label: late.label });
    }
    deferredRoots.delete(anchorKey);
  };
  for (const cabinet of cabinets) {
    const isDeferred = includeGroups && Boolean(cabinet.menuAfter);
    if (!isDeferred) {
      items.push({ key: cabinet.path, icon: cabinet.icon, label: cabinet.label });
    }
    if (includeGroups) {
      // якорь-корень (path) — сразу после пункта кабинета; якорь-группа — после заголовка
      injectAfter(cabinet.path);
      for (const group of cabinet.groups ?? []) {
        items.push({
          key: group.key,
          type: 'group' as const,
          label: group.label,
          children: group.items.map((item) => ({ key: item.path, label: item.label })),
        });
        injectAfter(group.key);
      }
    }
  }
  for (const cabinet of cabinets) {
    if (includeGroups && cabinet.menuAfter && deferredRoots.has(cabinet.menuAfter)) {
      items.push({ key: cabinet.path, icon: cabinet.icon, label: cabinet.label });
    }
  }
  return items;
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

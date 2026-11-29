// Юнит-тесты маппинга «роль → кабинеты» (issue W1-4 п.5): одна роль, комбинация
// ролей (union), без ролей; дефолт — первый по приоритету конфига.
// #305: порядок пунктов меню (menuItemsForCabinets) — тоже здесь.
import { describe, expect, it } from 'vitest';
import {
  CABINETS,
  cabinetNavRoutes,
  cabinetsForRoles,
  defaultCabinet,
  menuItemsForCabinets,
} from './menu';
import type { RoleName } from '../api/types';

const ALL_ROLES: RoleName[] = [
  'DISPATCHER',
  'OPERATIONS_HEAD',
  'NETWORK_MANAGER',
  'STORE_DIRECTOR',
  'CONTRACTOR_MANAGER',
  'TECHNICIAN',
  'ADMIN',
];

describe('cabinetsForRoles', () => {
  it('DISPATCHER → только Диспетчерская', () => {
    expect(cabinetsForRoles(['DISPATCHER']).map((c) => c.path)).toEqual(['/dispatcher']);
  });

  it('OPERATIONS_HEAD и NETWORK_MANAGER тоже ведут в Диспетчерскую (сида ophead, manager-alpha)', () => {
    expect(cabinetsForRoles(['OPERATIONS_HEAD']).map((c) => c.path)).toEqual(['/dispatcher']);
    expect(cabinetsForRoles(['NETWORK_MANAGER']).map((c) => c.path)).toEqual(['/dispatcher']);
  });

  it('остальные роли сида → свой кабинет по таблице issue', () => {
    expect(cabinetsForRoles(['TECHNICIAN']).map((c) => c.path)).toEqual(['/technician']);
    expect(cabinetsForRoles(['STORE_DIRECTOR']).map((c) => c.path)).toEqual(['/store']);
    expect(cabinetsForRoles(['CONTRACTOR_MANAGER']).map((c) => c.path)).toEqual(['/contractor']);
  });

  it('ADMIN → рабочий кабинет + администрирование (issue #118: «ADMIN может всё»)', () => {
    expect(cabinetsForRoles(['ADMIN']).map((c) => c.path)).toEqual(['/dispatcher', '/admin']);
  });

  it('комбинация ролей → union без дублей, порядок по приоритету конфига', () => {
    expect(cabinetsForRoles(['ADMIN', 'DISPATCHER']).map((c) => c.path)).toEqual([
      '/dispatcher',
      '/admin',
    ]);
    expect(cabinetsForRoles(['TECHNICIAN', 'STORE_DIRECTOR']).map((c) => c.path)).toEqual([
      '/technician',
      '/store',
    ]);
  });

  it('все 7 ролей сида дают хотя бы один кабинет; ни одна роль не даёт пусто', () => {
    for (const role of ALL_ROLES) {
      expect(cabinetsForRoles([role]).length).toBeGreaterThanOrEqual(1);
    }
  });

  it('без ролей → пусто (пустое состояние в layout)', () => {
    expect(cabinetsForRoles([])).toEqual([]);
  });
});

describe('defaultCabinet', () => {
  it('первый по приоритету конфига из доступных пользователю', () => {
    expect(defaultCabinet(['DISPATCHER'])?.path).toBe('/dispatcher');
    expect(defaultCabinet(['ADMIN'])?.path).toBe('/dispatcher');
    expect(defaultCabinet(['TECHNICIAN', 'STORE_DIRECTOR'])?.path).toBe('/technician');
  });

  it('без доступных кабинетов → undefined', () => {
    expect(defaultCabinet([])).toBeUndefined();
  });

  it('конфиг: пути уникальны, у каждого кабинета есть роли', () => {
    const paths = CABINETS.map((c) => c.path);
    expect(new Set(paths).size).toBe(paths.length);
    for (const cabinet of CABINETS) {
      expect(cabinet.roles.length).toBeGreaterThanOrEqual(1);
    }
  });
});

describe('разделы кабинета диспетчерской (issue W3-2)', () => {
  const dispatcher = CABINETS.find((cabinet) => cabinet.path === '/dispatcher');

  it('«Справочники» (8 пунктов) и «ППР-планы» (1 пункт)', () => {
    expect(dispatcher?.groups?.map((group) => group.label)).toEqual(['Справочники', 'ППР-планы']);

    const [directories, pmPlans] = dispatcher?.groups ?? [];
    expect(directories.items.map((item) => item.path)).toEqual([
      '/dispatcher/networks',
      '/dispatcher/service-zones',
      '/dispatcher/stores',
      '/dispatcher/equipment',
      '/dispatcher/sensors',
      '/dispatcher/contractors',
      '/dispatcher/contracts',
      '/dispatcher/sla-policies',
    ]);
    expect(pmPlans.items.map((item) => item.path)).toEqual(['/dispatcher/pm-plans']);
  });

  it('пути пунктов уникальны и не пересекаются с роутами кабинетов', () => {
    const paths = cabinetNavRoutes().map((item) => item.path);
    expect(new Set(paths).size).toBe(paths.length);
    for (const path of paths) {
      expect(path.startsWith('/dispatcher/') || path.startsWith('/admin/')).toBe(true);
    }
    expect(paths).not.toContain('/dispatcher');
    expect(paths).not.toContain('/admin');
  });

  // #303 (вариант A, решение владельца 2026-11-29): «Пользователи» — корневой экран
  // кабинета (/admin), а не раздел; из разделов остаётся «Аудит» (роут /admin/users
  // редиректит на /admin, см. App.tsx).
  it('разделы администрирования (issue W8-2, #303): только «Аудит»', () => {
    const admin = CABINETS.find((cabinet) => cabinet.path === '/admin');
    expect(admin?.groups?.map((group) => group.label)).toEqual(['Аудит']);
    const items = (admin?.groups ?? []).flatMap((group) => group.items);
    expect(items.map((item) => item.path)).toEqual(['/admin/audit']);
  });

  it('кабинеты без разделов (личные кабинеты) остаются без пунктов', () => {
    for (const cabinet of CABINETS.filter((c) => c.path !== '/dispatcher' && c.path !== '/admin')) {
      expect(cabinet.groups ?? []).toEqual([]);
    }
  });
});

// #305 (просмотр владельца 2026-11-29, уточнение): «Администрирование» — сразу
// после «Диспетчерская» (menuAfter: '/dispatcher').
describe('порядок пунктов меню (menuItemsForCabinets)', () => {
  const adminCabinets = cabinetsForRoles(['ADMIN']);

  function keysOf(items: NonNullable<ReturnType<typeof menuItemsForCabinets>>): (string | null)[] {
    return items.map((item) => item && 'key' in item ? String(item.key) : null);
  }

  it('развёрнутое меню: «Администрирование» сразу после «Диспетчерская»', () => {
    expect(keysOf(menuItemsForCabinets(adminCabinets, true) ?? [])).toEqual([
      '/dispatcher',
      '/admin',
      'dispatcher-directories',
      'dispatcher-pm-plans',
      'admin-audit',
    ]);
  });

  it('свёрнутый рельс: порядок кабинетов по CABINETS, разделов нет (#301)', () => {
    expect(keysOf(menuItemsForCabinets(adminCabinets, false) ?? [])).toEqual([
      '/dispatcher',
      '/admin',
    ]);
  });

  it('страхровка: кабинет с несуществующим якорем не исчезает из меню', () => {
    const broken = adminCabinets.map((cabinet) =>
      cabinet.path === '/admin'
        ? { ...cabinet, menuAfter: 'no-such-anchor' }
        : cabinet,
    );
    const keys = keysOf(menuItemsForCabinets(broken, true) ?? []);
    expect(keys).toContain('/admin');
    expect(keys[keys.length - 1]).toBe('/admin');
  });
});

// Юнит-тесты маппинга «роль → кабинеты» (issue W1-4 п.5): одна роль, комбинация
// ролей (union), без ролей; дефолт — первый по приоритету конфига.
import { describe, expect, it } from 'vitest';
import { CABINETS, cabinetsForRoles, defaultCabinet } from './menu';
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
    expect(cabinetsForRoles(['ADMIN']).map((c) => c.path)).toEqual(['/admin']);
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
    expect(defaultCabinet(['ADMIN', 'TECHNICIAN'])?.path).toBe('/technician');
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

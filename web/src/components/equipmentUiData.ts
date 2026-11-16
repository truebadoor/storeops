// Справочные данные оборудования (issue W3-5): опции kind (enum 5 значений) и статуса
// (4 значения), формат даты и метка истёкшей гарантии. Без компонентов — экспорт из
// этого файла не ломает fast-refresh (решение W3-5, по образцу workOrderUiData.ts).
import type { EquipmentKind, EquipmentStatus } from '../api';

export const EQUIPMENT_KIND_OPTIONS: Array<{ value: EquipmentKind; label: string }> = [
  { value: 'REFRIGERATION', label: 'Холодильное' },
  { value: 'HVAC', label: 'Климатическое' },
  { value: 'ELECTRICAL', label: 'Электрооборудование' },
  { value: 'SECURITY', label: 'Безопасность' },
  { value: 'OTHER', label: 'Прочее' },
];

export const EQUIPMENT_STATUS_OPTIONS: Array<{ value: EquipmentStatus; label: string }> = [
  { value: 'ACTIVE', label: 'Эксплуатируется' },
  { value: 'UNDER_REPAIR', label: 'В ремонте' },
  { value: 'DECOMMISSIONED', label: 'Выведено из эксплуатации' },
  { value: 'ARCHIVED', label: 'Архив' },
];

/** Дата ГГГГ-ММ-ДД → ДД.ММ.ГГГГ (без времени); пусто → «—». */
export function formatDate(value?: string | null): string {
  if (!value) {
    return '—';
  }
  const [year, month, day] = value.split('-');
  return year && month && day ? `${day}.${month}.${year}` : value;
}

/** Истекла ли гарантия: warrantyUntil раньше сегодняшней даты (ISO-даты сравниваются лексикографически). */
export function isWarrantyExpired(warrantyUntil?: string | null): boolean {
  if (!warrantyUntil) {
    return false;
  }
  const today = new Date();
  const todayIso = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(
    today.getDate(),
  ).padStart(2, '0')}`;
  return warrantyUntil < todayIso;
}

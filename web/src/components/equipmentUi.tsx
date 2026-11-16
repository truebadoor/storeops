// Теги оборудования (issue W3-5): тип (kind-enum) и статус. Подписи/цвета — здесь,
// опции и вспомогательные функции — в equipmentUiData.ts (граница react-refresh).
import { Tag } from 'antd';
import type { EquipmentKind, EquipmentStatus } from '../api';

const KIND_META: Record<EquipmentKind, { label: string; color: string }> = {
  REFRIGERATION: { label: 'Холодильное', color: 'blue' },
  HVAC: { label: 'Климатическое', color: 'cyan' },
  ELECTRICAL: { label: 'Электрооборудование', color: 'gold' },
  SECURITY: { label: 'Безопасность', color: 'purple' },
  OTHER: { label: 'Прочее', color: 'default' },
};

export function EquipmentKindTag({ kind }: { kind: EquipmentKind }) {
  const meta = KIND_META[kind];
  return <Tag color={meta.color}>{meta.label}</Tag>;
}

const STATUS_META: Record<EquipmentStatus, { label: string; color: string }> = {
  ACTIVE: { label: 'Эксплуатируется', color: 'green' },
  UNDER_REPAIR: { label: 'В ремонте', color: 'orange' },
  DECOMMISSIONED: { label: 'Выведено', color: 'default' },
  ARCHIVED: { label: 'Архив', color: 'default' },
};

export function EquipmentStatusTag({ status }: { status: EquipmentStatus }) {
  const meta = STATUS_META[status];
  return <Tag color={meta.color}>{meta.label}</Tag>;
}

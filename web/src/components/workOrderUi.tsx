// Компоненты-метки нарядов: одинаковые бейджи статусов/приоритетов/происхождения и
// SLA-статусов во всех экранах конвейера. Словари подписей — в workOrderUiData.ts
// (react-refresh: файл с компонентами экспортирует только компоненты).
import { Badge, Tag, Tooltip } from 'antd';
import type { Priority, SlaTimerStatus, WorkOrderOrigin, WorkOrderStatus } from '../api';
import {
  PRIORITY_TAGS,
  ORIGIN_TAGS,
  SLA_STATUS_TAGS,
  STATUS_BADGES,
  formatDateTime,
} from './workOrderUiData';

/** Бейдж статуса: семантические статусы AntD для ключевых состояний, цветные — для остальных. */
export function StatusBadge({ status }: { status: WorkOrderStatus }) {
  const config = STATUS_BADGES[status];
  return config.status ? (
    <Badge status={config.status} text={config.label} />
  ) : (
    <Badge color={config.color} text={config.label} />
  );
}

export function PriorityTag({ priority }: { priority: Priority }) {
  return <Tag color={PRIORITY_TAGS[priority].color}>{PRIORITY_TAGS[priority].label}</Tag>;
}

export function OriginTag({ origin }: { origin: WorkOrderOrigin }) {
  return <Tag color={ORIGIN_TAGS[origin].color}>{ORIGIN_TAGS[origin].label}</Tag>;
}

/** Бейдж статуса SLA-таймера: BREACHED — красный, с подсказкой момента нарушения. */
export function SlaStatusTag({
  status,
  breachedAt,
}: {
  status: SlaTimerStatus;
  breachedAt?: string | null;
}) {
  const config = SLA_STATUS_TAGS[status];
  const tag = <Tag color={config.color}>{config.label}</Tag>;
  return breachedAt ? <Tooltip title={`Нарушен ${formatDateTime(breachedAt)}`}>{tag}</Tooltip> : tag;
}

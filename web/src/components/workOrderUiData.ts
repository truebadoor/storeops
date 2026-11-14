// Словари подписей и формат дат для экранов нарядов — единый источник для списка (W2-2),
// карточки (W2-3) и будущих панелей действий (W2-4). Отдельно от компонентов (workOrderUi.tsx):
// react-refresh требует, чтобы файл с компонентами экспортировал только компоненты.
import dayjs from 'dayjs';
import type { BadgeProps } from 'antd';
import type {
  Priority,
  SlaTimerKind,
  SlaTimerStatus,
  WorkOrderOrigin,
  WorkOrderStatus,
} from '../api';

const DATE_TIME_FORMAT = 'DD.MM.YYYY HH:mm';

export function formatDateTime(iso: string | null | undefined): string {
  return iso ? dayjs(iso).format(DATE_TIME_FORMAT) : '—';
}

export interface StatusBadgeConfig {
  label: string;
  /** Семантический статус AntD (пульс processing, success, error…). */
  status?: NonNullable<BadgeProps['status']>;
  /** Цвет из палитры AntD — если семантического статуса нет. */
  color?: BadgeProps['color'];
}

export const STATUS_BADGES: Record<WorkOrderStatus, StatusBadgeConfig> = {
  NEW: { label: 'Новый', status: 'processing' },
  ASSIGNED: { label: 'Назначен', color: 'cyan' },
  ACKNOWLEDGED: { label: 'Подтверждён', color: 'geekblue' },
  EN_ROUTE: { label: 'В пути', color: 'blue' },
  IN_PROGRESS: { label: 'В работе', status: 'processing' },
  SUBMITTED: { label: 'На приёмке', color: 'purple' },
  ACCEPTED: { label: 'Принят', color: 'lime' },
  CLOSED: { label: 'Закрыт', status: 'success' },
  REOPENED: { label: 'Переоткрыт', status: 'error' },
  CANCELLED: { label: 'Отменён', status: 'default' },
};

export const PRIORITY_TAGS: Record<Priority, { label: string; color: string }> = {
  LOW: { label: 'Низкий', color: 'default' },
  MEDIUM: { label: 'Средний', color: 'blue' },
  HIGH: { label: 'Высокий', color: 'orange' },
  CRITICAL: { label: 'Критический', color: 'red' },
};

export const ORIGIN_TAGS: Record<WorkOrderOrigin, { label: string; color: string }> = {
  INCIDENT: { label: 'Инцидент', color: 'volcano' },
  PM: { label: 'ППР', color: 'geekblue' },
};

export const SLA_TIMER_LABELS: Record<SlaTimerKind, string> = {
  REACTION: 'Реакция',
  ARRIVAL: 'Прибытие',
  RESOLUTION: 'Решение',
};

export const SLA_STATUS_TAGS: Record<SlaTimerStatus, { label: string; color: string }> = {
  ACTIVE: { label: 'Активен', color: 'blue' },
  MET: { label: 'Выполнен', color: 'green' },
  BREACHED: { label: 'Нарушен', color: 'red' },
  CANCELLED: { label: 'Отменён', color: 'default' },
};

// Статус записи справочника (issue W3-3): тег «Активна»/«Архив» для списков сетей
// и зон. Формулировка про запись («запись активна»), поэтому подходит и другим
// справочникам W3-4…W3-8.
import { Tag } from 'antd';
import type { DirectoryStatus } from '../api';

const STATUS_META: Record<DirectoryStatus, { label: string; color: string }> = {
  ACTIVE: { label: 'Активна', color: 'green' },
  ARCHIVED: { label: 'Архив', color: 'default' },
};

export function DirectoryStatusTag({ status }: { status: DirectoryStatus }) {
  const meta = STATUS_META[status];
  return <Tag color={meta.color}>{meta.label}</Tag>;
}

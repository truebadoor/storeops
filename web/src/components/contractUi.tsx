// Теги статуса договора (issue W3-6): DRAFT/ACTIVE/EXPIRED/TERMINATED.
import { Tag } from 'antd';
import type { ContractStatus } from '../api';

const STATUS_META: Record<ContractStatus, { label: string; color: string }> = {
  DRAFT: { label: 'Черновик', color: 'default' },
  ACTIVE: { label: 'Активен', color: 'green' },
  EXPIRED: { label: 'Истёк', color: 'red' },
  TERMINATED: { label: 'Расторгнут', color: 'default' },
};

export function ContractStatusTag({ status }: { status: ContractStatus }) {
  const meta = STATUS_META[status];
  return <Tag color={meta.color}>{meta.label}</Tag>;
}

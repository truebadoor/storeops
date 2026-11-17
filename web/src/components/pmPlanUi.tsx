// Тег периодичности плана ППР (issue W3-8). Подписи/цвета — в pmPlanUiData.ts.
import { Tag } from 'antd';
import type { PmPlanKind } from '../api';
import { PM_PLAN_KIND_META } from './pmPlanUiData';

export function PmPlanKindTag({ kind }: { kind: PmPlanKind }) {
  const meta = PM_PLAN_KIND_META[kind];
  return <Tag color={meta.color}>{meta.label}</Tag>;
}

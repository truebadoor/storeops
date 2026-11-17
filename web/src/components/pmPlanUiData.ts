// Справочные данные планов ППР (issue W3-8): периодичность (kind) — опции для формы и
// подписи/цвета для тега. Без компонентов — экспорт не ломает fast-refresh.
import type { PmPlanKind } from '../api';

export const PM_PLAN_KIND_OPTIONS: Array<{ value: PmPlanKind; label: string }> = [
  { value: 'MONTHLY', label: 'Ежемесячно' },
  { value: 'QUARTERLY', label: 'Ежеквартально' },
  { value: 'SEMI_ANNUAL', label: 'Раз в полгода' },
  { value: 'ANNUAL', label: 'Ежегодно' },
  { value: 'CUSTOM', label: 'Произвольный' },
];

export const PM_PLAN_KIND_META: Record<PmPlanKind, { label: string; color: string }> = {
  MONTHLY: { label: 'Ежемесячно', color: 'blue' },
  QUARTERLY: { label: 'Ежеквартально', color: 'cyan' },
  SEMI_ANNUAL: { label: 'Раз в полгода', color: 'geekblue' },
  ANNUAL: { label: 'Ежегодно', color: 'green' },
  CUSTOM: { label: 'Произвольный', color: 'default' },
};

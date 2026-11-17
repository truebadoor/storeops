// Переиспользуемые UI-компоненты и словари подписей нарядов, общие для страниц кабинетов.
export { showProblem } from './notifications';
export { applyProblemErrors } from './problemForm';
export { DirectoryStatusTag } from './directoryUi';
export {
  STATUS_BADGES,
  PRIORITY_TAGS,
  ORIGIN_TAGS,
  SLA_TIMER_LABELS,
  SLA_STATUS_TAGS,
  formatDateTime,
} from './workOrderUiData';
export { StatusBadge, PriorityTag, OriginTag, SlaStatusTag } from './workOrderUi';
export { EquipmentKindTag, EquipmentStatusTag } from './equipmentUi';
export { ContractStatusTag } from './contractUi';
export { PmPlanKindTag } from './pmPlanUi';
export {
  EQUIPMENT_KIND_OPTIONS,
  EQUIPMENT_STATUS_OPTIONS,
  formatDate,
  isWarrantyExpired,
} from './equipmentUiData';
export { PM_PLAN_KIND_OPTIONS } from './pmPlanUiData';

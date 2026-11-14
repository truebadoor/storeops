// Чистая сборка тела assign/reassign из значений формы панели действий (issue W2-4) —
// отдельно от компонента (react-refresh: файл с компонентами экспортирует только
// компоненты) и отдельно для юнит-тестов.
import type { Dayjs } from 'dayjs';
import type { AssignWorkOrderRequest } from '../api';

/** Форма assign/reassign (подмножество значений Form). */
export interface AssignFormValues {
  contractorId: string;
  technicianId?: string;
  /** [from, to] — только для assign. */
  plannedWindow?: [Dayjs | null, Dayjs | null] | null;
  comment?: string;
}

/** Сборка тела assign/reassign из значений формы. Окно — только для assign
 *  (reassign окна не меняет) и только при заполненном from. */
export function buildExecutorRequest(
  values: AssignFormValues,
  withWindow: boolean,
): AssignWorkOrderRequest {
  const request: AssignWorkOrderRequest = {
    contractorId: values.contractorId,
    technicianId: values.technicianId || undefined,
    comment: values.comment?.trim() || undefined,
  };
  if (withWindow && values.plannedWindow?.[0]) {
    request.plannedWindowFrom = values.plannedWindow[0].toISOString();
    request.plannedWindowTo = values.plannedWindow[1]?.toISOString();
  }
  return request;
}

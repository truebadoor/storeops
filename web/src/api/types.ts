// Типы API — перенесены из docs/api/openapi.yaml 1:1 (компонент: schemas.<имя>).
// Контракт b2b и зафиксирован до параллельной разработки; менять только вместе
// с контрактом (docs/plans/web-w1-plan.md §2.5).

/** Роль пользователя (openapi: RoleName). */
export type RoleName =
  | 'DISPATCHER'
  | 'OPERATIONS_HEAD'
  | 'NETWORK_MANAGER'
  | 'STORE_DIRECTOR'
  | 'CONTRACTOR_MANAGER'
  | 'TECHNICIAN'
  | 'ADMIN';

/** Текущий пользователь и его скоуп (openapi: CurrentUserView). */
export interface CurrentUserView {
  id: string;
  username: string;
  fullName: string;
  roles: RoleName[];
  networkId?: string | null;
  storeId?: string | null;
  contractorId?: string | null;
}

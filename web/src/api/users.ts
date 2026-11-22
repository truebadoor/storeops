// Пользователи по контракту (docs/api/openapi.yaml, тег users). Список — ADMIN/
// DISPATCHER (CONTRACTOR_MANAGER — только свои, скоуп форсится бэком); create/patch
// — только ADMIN (чужие роли получают 403 от интерцептора http.ts как ApiError).
// PATCH аддитивный: null = «не менять», roles заменяется набором, password = сброс,
// isActive = блокировка (см. план W8 §3). Экран «Пользователи» — W8-2.
import { http } from './http';
import { omitEmptyQuery } from './query';
import type { PageEnvelope, RoleName, UserPatch, UserUpsert, UserView } from './types';

/** Фильтры GET /api/users. */
export interface UserListParams {
  role?: RoleName;
  networkId?: string;
  contractorId?: string;
  isActive?: boolean;
  page?: number;
  size?: number;
}

/** Список пользователей страницей (GET /api/users). */
export async function listUsersPage(params: UserListParams = {}): Promise<PageEnvelope<UserView>> {
  const { data } = await http.get<PageEnvelope<UserView>>('/api/users', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Создать пользователя (POST /api/users, ADMIN); 409 — дубликат username/email или
 *  инвариант ролей/скоупа. */
export async function createUser(request: UserUpsert): Promise<UserView> {
  const { data } = await http.post<UserView>('/api/users', request);
  return data;
}

/** Изменить пользователя (PATCH /api/users/{id}, ADMIN): сброс пароля (password),
 *  блокировка (isActive), роли набором, скоупы. */
export async function updateUser(id: string, request: UserPatch): Promise<UserView> {
  const { data } = await http.patch<UserView>(`/api/users/${id}`, request);
  return data;
}

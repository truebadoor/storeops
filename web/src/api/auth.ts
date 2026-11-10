// Аутентификация по контракту (docs/api/openapi.yaml): POST /auth/login → {token, user},
// GET /api/me → CurrentUserView. API-слой — чистый HTTP: токен в store кладёт вызывающий
// (AuthProvider), Bearer-заголовок на запросы ставит интерцептор http.ts (issue W1-3).
import { http } from './http';
import type { CurrentUserView } from './types';

/** Ответ POST /auth/login (openapi: inline-схема, required [token, user]). */
export interface LoginResponse {
  token: string;
  user: CurrentUserView;
}

/** Вход по username/password. 401 (неверные данные) приходит как ApiError —
 *  текст для тоста берётся из detail problem+json («Неверное имя пользователя или пароль»). */
export async function login(username: string, password: string): Promise<LoginResponse> {
  const { data } = await http.post<LoginResponse>('/auth/login', { username, password });
  return data;
}

/** Текущий пользователь и скоуп по действующему токену. */
export async function fetchMe(): Promise<CurrentUserView> {
  const { data } = await http.get<CurrentUserView>('/api/me');
  return data;
}

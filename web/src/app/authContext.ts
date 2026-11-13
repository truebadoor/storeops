// Контекст сессии и хук useAuth — отдельно от компонента AuthProvider,
// чтобы файл провайдера экспортировал только компонент (react-refresh).
import { createContext, useContext } from 'react';
import type { CurrentUserView } from '../api/types';

export type AuthStatus =
  /** Сессии нет: показывать /login. */
  | 'anonymous'
  /** Выполняется запрос POST /auth/login. */
  | 'authenticating'
  /** Профиль и токен получены. */
  | 'authenticated';

export interface AuthContextValue {
  status: AuthStatus;
  /** Профиль из POST /auth/login; null, пока вход не выполнен. */
  user: CurrentUserView | null;
  /** Успех — профиль в контексте, токен в памяти. Неуспех — ApiError пробрасывается
   *  (тост показывает страница логина), контекст возвращается в anonymous. */
  login(username: string, password: string): Promise<void>;
  logout(): void;
}

// Значение по умолчанию — только для типов; вне провайдера хук бросает ошибку.
export const AuthContext = createContext<AuthContextValue | undefined>(undefined);

export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext);
  if (!value) {
    throw new Error('useAuth используется вне AuthProvider');
  }
  return value;
}

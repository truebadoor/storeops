import { useCallback, useEffect, useMemo, useState } from 'react';
import type { ReactNode } from 'react';
import { clearToken, login as loginApi, setToken, subscribeUnauthorized } from '../api';
import type { CurrentUserView } from '../api/types';
import { AuthContext } from './authContext';
import type { AuthContextValue, AuthStatus } from './authContext';

// Провайдер сессии (issue W1-3): токен живёт только в памяти процесса — module-scope
// store (src/api/token.ts) + это состояние; F5 = повторный вход, осознанное поведение
// пилота (ADR-8: stateless JWT, refresh-токенов нет).
export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus>('anonymous');
  const [user, setUser] = useState<CurrentUserView | null>(null);

  // Принудительный logout: 401 защищённого запроса перехватил интерцептор http.ts
  // (истёк TTL, отзыв). Редирект на /login с returnTo делает RouteGuard — он видит
  // anonymous и сохраняет исходный путь.
  useEffect(
    () =>
      subscribeUnauthorized(() => {
        setUser(null);
        setStatus('anonymous');
      }),
    [],
  );

  const login = useCallback<AuthContextValue['login']>(async (username, password) => {
    setStatus('authenticating');
    try {
      const { token, user } = await loginApi(username, password);
      setToken(token);
      setUser(user);
      setStatus('authenticated');
    } catch (error) {
      // Ошибка входа — не сессия: остаёмся anonymous, текст покажет страница логина.
      clearToken();
      setUser(null);
      setStatus('anonymous');
      throw error;
    }
  }, []);

  const logout = useCallback(() => {
    clearToken();
    setUser(null);
    setStatus('anonymous');
  }, []);

  const value = useMemo<AuthContextValue>(
    () => ({ status, user, login, logout }),
    [status, user, login, logout],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

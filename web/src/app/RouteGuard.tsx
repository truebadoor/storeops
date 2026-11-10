import { Spin } from 'antd';
import type { ReactNode } from 'react';
import { Navigate, useLocation } from 'react-router';
import { useAuth } from './authContext';

// Защита закрытых маршрутов (issue W1-3): не аутентифицирован → /login с сохранением
// исходного пути в returnTo — после входа возврат на него. Тем же механизмом отрабатывает
// принудительный logout по 401: интерцептор http.ts чистит сессию, статус становится
// anonymous, и закрытый маршрут уводит на /login.
export function RouteGuard({ children }: { children: ReactNode }) {
  const { status } = useAuth();
  const location = useLocation();

  if (status === 'anonymous') {
    const returnTo = `${location.pathname}${location.search}`;
    // '/' не сохраняем: свежий визит (F5-сценарий приёмки) должен видеть чистый /login.
    const search = returnTo === '/' ? '' : `?returnTo=${encodeURIComponent(returnTo)}`;
    return <Navigate to={`/login${search}`} replace />;
  }

  if (status === 'authenticating') {
    // В этом статусе пользователь обычно на /login; здесь бывает только при переходе
    // во время выполняемого входа — показываем ожидание вместо контента.
    return (
      <div style={{ padding: 48, textAlign: 'center' }}>
        <Spin size="large" />
      </div>
    );
  }

  return <>{children}</>;
}

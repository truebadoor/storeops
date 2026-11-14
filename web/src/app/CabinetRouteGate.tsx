import { Navigate } from 'react-router';
import type { ReactNode } from 'react';
import { cabinetsForRoles } from './menu';
import { useAuth } from './authContext';

/** Ролевой гейт кабинета (issue #53). RouteGuard выше по дереву проверяет только
 *  аутентификацию; доступность конкретного кабинета ролям определяет конфиг
 *  `menu.ts` (CabinetConfig.roles). Кабинет не из cabinetsForRoles пользователя —
 *  редирект на «/» (index-маршрут ведёт на его дефолтный кабинет). Инстанция по
 *  данным — бэк (скоупинг по токену), фронт его не дублирует. */
export function CabinetRouteGate({ path, children }: { path: string; children: ReactNode }) {
  const { user } = useAuth();
  const allowed = cabinetsForRoles(user?.roles ?? []).some((cabinet) => cabinet.path === path);
  return allowed ? children : <Navigate to="/" replace />;
}

import { ConfigProvider } from 'antd';
import ruRU from 'antd/locale/ru_RU';
import { Navigate, Route, Routes } from 'react-router';
import { AuthProvider } from './AuthProvider';
import { RouteGuard } from './RouteGuard';
import { AppLayout } from './AppLayout';
import { defaultCabinet, CABINETS } from './menu';
import { useAuth } from './authContext';
import { LoginPage } from '../pages/LoginPage';
import { WorkOrdersPage } from '../pages/WorkOrdersPage';
import { WorkOrderDetailsPage } from '../pages/WorkOrderDetailsPage';
import { CabinetStubPage } from '../pages/CabinetStubPage';
import { CabinetRouteGate } from './CabinetRouteGate';

// '/' → дефолтный кабинет (первый по приоритету конфига). Если кабинетов нет —
// null: layout сам покажет пустое состояние «Нет доступных кабинетов».
function DefaultCabinetRedirect() {
  const { user } = useAuth();
  const first = defaultCabinet(user?.roles ?? []);
  return first ? <Navigate to={first.path} replace /> : null;
}

// Корневой компонент приложения: провайдеры + маршруты.
// /login публичный; закрытая зона (layout + кабинеты) — за RouteGuard (W1-3).
// W1-4: pathless-маршрут с layout, вложенные заглушки кабинетов, catch-all → '/'.
export function App() {
  return (
    <ConfigProvider locale={ruRU}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route
            element={
              <RouteGuard>
                <AppLayout />
              </RouteGuard>
            }
          >
            <Route index element={<DefaultCabinetRedirect />} />
            {CABINETS.map((cabinet) => (
              <Route
                key={cabinet.path}
                path={cabinet.path}
                // W2-2: «Диспетчерская» — реальный экран списка нарядов; остальные
                // кабинеты остаются заглушками до своих итераций (W3–W8). Кабинет
                // гейтится по ролям конфига (issue #53): чужой путь — на дефолтный.
                element={
                  <CabinetRouteGate path={cabinet.path}>
                    {cabinet.path === '/dispatcher' ? <WorkOrdersPage /> : <CabinetStubPage />}
                  </CabinetRouteGate>
                }
              />
            ))}
            {/* W2-3: карточка наряда — общий роут без пункта меню (переиспользуется
                кабинетами W4/W5/W6); гейт по ролям не нужен — скоупинг данных делает бэк. */}
            <Route path="work-orders/:id" element={<WorkOrderDetailsPage />} />
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </AuthProvider>
    </ConfigProvider>
  );
}

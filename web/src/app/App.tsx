import { ConfigProvider } from 'antd';
import ruRU from 'antd/locale/ru_RU';
import { Navigate, Route, Routes } from 'react-router';
import { AuthProvider } from './AuthProvider';
import { RouteGuard } from './RouteGuard';
import { AppLayout } from './AppLayout';
import { cabinetNavRoutes, defaultCabinet, CABINETS } from './menu';
import { useAuth } from './authContext';
import { LoginPage } from '../pages/LoginPage';
import { WorkOrdersPage } from '../pages/WorkOrdersPage';
import { MyWorkOrdersPage } from '../pages/MyWorkOrdersPage';
import { StoreWorkOrdersPage } from '../pages/StoreWorkOrdersPage';
import { ContractorWorkOrdersPage } from '../pages/ContractorWorkOrdersPage';
import { WorkOrderDetailsPage } from '../pages/WorkOrderDetailsPage';
import { NetworksPage } from '../pages/NetworksPage';
import { ServiceZonesPage } from '../pages/ServiceZonesPage';
import { StoresPage } from '../pages/StoresPage';
import { EquipmentPage } from '../pages/EquipmentPage';
import { SensorsPage } from '../pages/SensorsPage';
import { ContractorsPage } from '../pages/ContractorsPage';
import { ContractsPage } from '../pages/ContractsPage';
import { SlaPoliciesPage } from '../pages/SlaPoliciesPage';
import { PmPlansPage } from '../pages/PmPlansPage';
import { UsersPage } from '../pages/UsersPage';
import { AuditPage } from '../pages/AuditPage';
import { CabinetRouteGate } from './CabinetRouteGate';

// W3-3…W3-8, W8-2/W8-3: страницы «Сети», «Зоны обслуживания», «Магазины»,
// «Оборудование», «Датчики», «Подрядчики», «Договоры», «SLA-политики», «Планы ППР»,
// «Пользователи» и «Журнал аудита» — реальные экраны.
function SectionPage({ path }: { path: string }) {
  if (path === '/dispatcher/networks') {
    return <NetworksPage />;
  }
  if (path === '/dispatcher/service-zones') {
    return <ServiceZonesPage />;
  }
  if (path === '/dispatcher/stores') {
    return <StoresPage />;
  }
  if (path === '/dispatcher/equipment') {
    return <EquipmentPage />;
  }
  if (path === '/dispatcher/sensors') {
    return <SensorsPage />;
  }
  if (path === '/dispatcher/contractors') {
    return <ContractorsPage />;
  }
  if (path === '/dispatcher/contracts') {
    return <ContractsPage />;
  }
  if (path === '/dispatcher/sla-policies') {
    return <SlaPoliciesPage />;
  }
  if (path === '/dispatcher/pm-plans') {
    return <PmPlansPage />;
  }
  if (path === '/admin/users') {
    return <UsersPage />;
  }
  if (path === '/admin/audit') {
    return <AuditPage />;
  }
  // Все роуты разделов — реальные экраны (список выше исчерпывающий): путь приходит
  // только из cabinetNavRoutes() — единственного источника SectionPage.
  return null;
}

// '/' → дефолтный кабинет (первый по приоритету конфига). Если кабинетов нет —
// null: layout сам покажет пустое состояние «Нет доступных кабинетов».
function DefaultCabinetRedirect() {
  const { user } = useAuth();
  const first = defaultCabinet(user?.roles ?? []);
  return first ? <Navigate to={first.path} replace /> : null;
}

// Корневой компонент приложения: провайдеры + маршруты.
// /login публичный; закрытая зона (layout + кабинеты) — за RouteGuard (W1-3).
// W1-4: pathless-маршрут с layout; кабинеты наполнены экранами W2–W8, catch-all → '/'.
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
                // W2-2: «Диспетчерская» — реальный экран списка нарядов; W4-2:
                // «Мои наряды» техника — реальный экран своего скоупа; W5-3: кабинет
                // директора /store «Мой магазин» — реальный экран своего магазина;
                // W6-3: кабинет подрядчика /contractor «Подрядчик» — свои наряды
                // (вкладка «Акты» — W6-5); #303 (вариант A, решение владельца
                // 2026-11-29): «Администрирование» — сразу таблица пользователей
                // (раньше редирект на /admin/users дублировал пункт меню и подсветку).
                // Кабинет гейтится по ролям конфига (issue #53): чужой путь — на дефолтный.
                element={
                  <CabinetRouteGate path={cabinet.path}>
                    {cabinet.path === '/dispatcher' ? (
                      <WorkOrdersPage />
                    ) : cabinet.path === '/technician' ? (
                      <MyWorkOrdersPage />
                    ) : cabinet.path === '/store' ? (
                      <StoreWorkOrdersPage />
                    ) : cabinet.path === '/contractor' ? (
                      <ContractorWorkOrdersPage />
                    ) : (
                      <UsersPage />
                    )}
                  </CabinetRouteGate>
                }
              />
            ))}
            {/* W2-3: карточка наряда — общий роут без пункта меню (переиспользуется
                кабинетами W4/W5/W6); гейт по ролям не нужен — скоупинг данных делает бэк. */}
            <Route path="work-orders/:id" element={<WorkOrderDetailsPage />} />
            {/* #303: /admin/users больше не раздел меню (пользователи — корень
                кабинета «Администрирование»); глубокие ссылки → /admin. */}
            <Route path="admin/users" element={<Navigate to="/admin" replace />} />
            {/* Разделы кабинетов (W3-2): «Справочники» и «ППР-планы» (W3),
                «Журнал аудита» (W8; «Пользователи» стали корнем кабинета — #303);
                гейт — по ролям кабинета-владельца (CabinetRouteGate). */}
            {cabinetNavRoutes().map((item) => (
              <Route
                key={item.path}
                path={item.path}
                element={
                  <CabinetRouteGate path={item.cabinetPath}>
                    <SectionPage path={item.path} />
                  </CabinetRouteGate>
                }
              />
            ))}
            <Route path="*" element={<Navigate to="/" replace />} />
          </Route>
        </Routes>
      </AuthProvider>
    </ConfigProvider>
  );
}

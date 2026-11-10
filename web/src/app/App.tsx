import { ConfigProvider } from 'antd';
import ruRU from 'antd/locale/ru_RU';
import { Route, Routes } from 'react-router';
import { AuthProvider } from './AuthProvider';
import { RouteGuard } from './RouteGuard';
import { HomePage } from '../pages/HomePage';
import { LoginPage } from '../pages/LoginPage';

// Корневой компонент приложения: провайдеры + маршруты.
// /login публичный; остальное — за RouteGuard. W1-4 добавит Layout кабинетов.
export function App() {
  return (
    <ConfigProvider locale={ruRU}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route
            path="/"
            element={
              <RouteGuard>
                <HomePage />
              </RouteGuard>
            }
          />
        </Routes>
      </AuthProvider>
    </ConfigProvider>
  );
}

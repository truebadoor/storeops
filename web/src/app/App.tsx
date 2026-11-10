import { ConfigProvider } from 'antd';
import ruRU from 'antd/locale/ru_RU';
import { Route, Routes } from 'react-router';
import { HomePage } from '../pages/HomePage';

// Корневой компонент приложения: провайдеры + маршруты.
// W1-3 добавит AuthProvider и RouteGuard, W1-4 — Layout кабинетов.
export function App() {
  return (
    <ConfigProvider locale={ruRU}>
      <Routes>
        <Route path="/" element={<HomePage />} />
      </Routes>
    </ConfigProvider>
  );
}

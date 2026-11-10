import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { BrowserRouter } from 'react-router';
// Официальный патч AntD 5 под React 19 (статические методы message/notification/Modal).
// Убирается вместе с апгрейдом на antd 6.
import '@ant-design/v5-patch-for-react-19';
import 'dayjs/locale/ru';
import { App } from './app/App';

const rootElement = document.getElementById('root');
if (!rootElement) {
  throw new Error('Root element #root not found');
}

createRoot(rootElement).render(
  <StrictMode>
    <BrowserRouter>
      <App />
    </BrowserRouter>
  </StrictMode>,
);

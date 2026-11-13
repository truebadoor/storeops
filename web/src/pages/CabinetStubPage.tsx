import { Result } from 'antd';
import { useLocation } from 'react-router';
import { CABINETS } from '../app/menu';

// Страница-заглушка кабинета (issue W1-4): название берётся из конфига по текущему
// роуту; бизнес-наполнение кабинетов — W2–W8.
export function CabinetStubPage() {
  const location = useLocation();
  const cabinet = CABINETS.find((c) => c.path === location.pathname);

  return <Result status="info" title={`Кабинет «${cabinet?.label ?? location.pathname}»`} subTitle="Реализация в W2–W8" />;
}

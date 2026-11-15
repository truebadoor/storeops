import { Button, Result } from 'antd';
import { Link } from 'react-router';

// Страница-заглушка раздела кабинета (issue W3-2): пункты меню «Справочники» и
// «ППР-планы» уже ведут на свои роуты, наполнение страниц — W3-3…W3-8.
// Заголовок приходит из конфига меню (src/app/menu.tsx) — единственный источник
// названий пунктов.
export function SectionStubPage({ title }: { title: string }) {
  return (
    <Result
      status="info"
      title={title}
      subTitle="Раздел справочников диспетчерской. Реализация страницы — W3-3…W3-8."
      extra={
        <Link to="/dispatcher">
          <Button>К списку нарядов</Button>
        </Link>
      }
    />
  );
}

import { MenuOutlined } from '@ant-design/icons';
import { Button, Drawer, Flex, Grid, Layout, Menu, Result, Tag, Typography, theme } from 'antd';
import type { MenuProps } from 'antd';
import { useMemo, useState } from 'react';
import { Outlet, useLocation, useNavigate } from 'react-router';
import { cabinetsForRoles } from './menu';
import { useAuth } from './authContext';
// W7-2 (#242): колокольчик уведомлений — для всех ролей (получатели: техник,
// менеджер подрядчика, диспетчер сети, директор — NotificationRule).
import { NotificationBell } from '../components/NotificationBell';

const { Sider, Header, Content } = Layout;

// Пункты меню: кабинет + его разделы (issue W3-2). Разделы — группы AntD (type:
// 'group'): заголовок группы не кликабелен, пункты ведут на роуты-заглушки своих
// страниц; подсветка — по pathname (selectedKeys), поэтому deep-link и F5
// (ре-логин по ADR-8) возвращают пользователя в тот же пункт.
// #301 (вариант A, решение владельца 2026-11-29): при collapsed разделы не
// включаются — antd для пунктов без иконки рисует первую букву label, а заголовки
// групп оставляет обрезанными; свёрнутый рельс = только иконки кабинетов (#100).
function menuItemsForCabinets(
  cabinets: ReturnType<typeof cabinetsForRoles>,
  includeGroups: boolean,
): MenuProps['items'] {
  return cabinets.flatMap((cabinet) => [
    { key: cabinet.path, icon: cabinet.icon, label: cabinet.label },
    ...(includeGroups
      ? (cabinet.groups ?? []).map((group) => ({
          key: group.key,
          type: 'group' as const,
          label: group.label,
          children: group.items.map((item) => ({ key: item.path, label: item.label })),
        }))
      : []),
  ]);
}

// Главный layout кабинета (issue W1-4): Sider с меню, вычисленным из ролей
// (union по конфигу), Header с профилем и logout, Content с вложенными маршрутами.
export function AppLayout() {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const { token } = theme.useToken();
  const cabinets = useMemo(() => cabinetsForRoles(user?.roles ?? []), [user?.roles]);
  // #301: разделы — только в развёрнутом меню; collapsed-рельс из одних иконок.
  const expandedItems = useMemo(() => menuItemsForCabinets(cabinets, true), [cabinets]);
  const collapsedItems = useMemo(() => menuItemsForCabinets(cabinets, false), [cabinets]);
  const [collapsed, setCollapsed] = useState(false);
  // #181 (вариант b, решение владельца 2026-11-22): на <lg Sider не рендерится —
  // меню в Drawer, гамбургер в header. useBreakpoint обновляется в useLayoutEffect,
  // поэтому развилка успевает до первой отрисовки (без прыжка layout).
  const isMobile = !Grid.useBreakpoint().lg;
  const [menuOpen, setMenuOpen] = useState(false);

  const brand = (
    <Typography.Title
      level={5}
      style={{ color: '#fff', margin: 16, textAlign: 'center', whiteSpace: 'nowrap' }}
    >
      storeops
    </Typography.Title>
  );

  // Одно меню в обе ветки: Sider (десктоп) и Drawer (мобильный, #181). В Sider
  // при collapsed — набор без разделов; Drawer всегда развёрнут: мобильный
  // пользователь рельсу не сворачивал (#301).
  const menuFor = (items: MenuProps['items']) => (
    <Menu
      theme="dark"
      mode="inline"
      selectedKeys={[location.pathname]}
      items={items}
      onClick={({ key }) => {
        navigate(String(key));
        setMenuOpen(false);
      }}
    />
  );

  // Пустое состояние: ни одна роль пользователя не даёт кабинета (issue W1-4 п.4).
  if (cabinets.length === 0) {
    return (
      <Flex align="center" justify="center" style={{ minHeight: '100vh' }}>
        <Result
          status="info"
          title="Нет доступных кабинетов"
          subTitle="Вашим ролям не соответствует ни один кабинет. Обратитесь к администратору."
          extra={
            <Button danger onClick={logout}>
              Выйти
            </Button>
          }
        />
      </Flex>
    );
  }

  return (
    <Layout style={{ minHeight: '100vh' }}>
      {!isMobile && (
        /* #100: controlled collapsed — заголовок «storeops» скрывается в свёрнутом виде
           (nowrap не влезает в 80px), пункты меню показывают иконки, а не первые буквы. */
        <Sider collapsible collapsed={collapsed} onCollapse={setCollapsed}>
          {!collapsed && brand}
          {menuFor(collapsed ? collapsedItems : expandedItems)}
        </Sider>
      )}
      {isMobile && (
        /* #181: Drawer вместо Sider на <lg; фон #001529 = siderBg тёмной рельсы,
           closable нет — закрывают маска и выбор пункта. */
        <Drawer
          placement="left"
          open={menuOpen}
          onClose={() => setMenuOpen(false)}
          width={256}
          closable={false}
          styles={{ body: { background: '#001529', padding: 0 } }}
        >
          {brand}
          {menuFor(expandedItems)}
        </Drawer>
      )}
      <Layout>
        {/* #97: paddingInline = padding Content (24) — дефолт AntD «0 50px» вешает
            имя в шапке на 26px глубже контента; правый край (теги ролей, «Выйти»)
            выравнивается симметрично. */}
        <Header style={{ background: token.colorBgContainer, paddingInline: 24 }}>
          <Flex justify="space-between" align="center" style={{ height: '100%' }}>
            <Flex gap="small" align="center">
              {isMobile && (
                <Button
                  type="text"
                  icon={<MenuOutlined />}
                  aria-label="Меню"
                  onClick={() => setMenuOpen(true)}
                />
              )}
              <Typography.Text strong>{user?.fullName}</Typography.Text>
            </Flex>
            <Flex gap="small" align="center">
              <NotificationBell />
              {user?.roles.map((role) => (
                <Tag key={role}>{role}</Tag>
              ))}
              <Button danger onClick={logout}>
                Выйти
              </Button>
            </Flex>
          </Flex>
        </Header>
        <Content style={{ padding: 24 }}>
          <Outlet />
        </Content>
      </Layout>
    </Layout>
  );
}

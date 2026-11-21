import { Button, Flex, Layout, Menu, Result, Tag, Typography, theme } from 'antd';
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
function menuItemsForCabinets(cabinets: ReturnType<typeof cabinetsForRoles>): MenuProps['items'] {
  return cabinets.flatMap((cabinet) => [
    { key: cabinet.path, icon: cabinet.icon, label: cabinet.label },
    ...(cabinet.groups ?? []).map((group) => ({
      key: group.key,
      type: 'group' as const,
      label: group.label,
      children: group.items.map((item) => ({ key: item.path, label: item.label })),
    })),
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
  const items = useMemo(() => menuItemsForCabinets(cabinets), [cabinets]);
  const [collapsed, setCollapsed] = useState(false);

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
      {/* #100: controlled collapsed — заголовок «storeops» скрывается в свёрнутом виде
          (nowrap не влезает в 80px), пункты меню показывают иконки, а не первые буквы. */}
      <Sider collapsible collapsed={collapsed} onCollapse={setCollapsed}>
        {!collapsed && (
          <Typography.Title
            level={5}
            style={{ color: '#fff', margin: 16, textAlign: 'center', whiteSpace: 'nowrap' }}
          >
            storeops
          </Typography.Title>
        )}
        <Menu
          theme="dark"
          mode="inline"
          selectedKeys={[location.pathname]}
          items={items}
          onClick={({ key }) => navigate(String(key))}
        />
      </Sider>
      <Layout>
        {/* #97: paddingInline = padding Content (24) — дефолт AntD «0 50px» вешает
            имя в шапке на 26px глубже контента; правый край (теги ролей, «Выйти»)
            выравнивается симметрично. */}
        <Header style={{ background: token.colorBgContainer, paddingInline: 24 }}>
          <Flex justify="space-between" align="center" style={{ height: '100%' }}>
            <Typography.Text strong>{user?.fullName}</Typography.Text>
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

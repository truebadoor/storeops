import { Button, Card, Flex, Space, Tag, Typography } from 'antd';
import { useAuth } from '../app/authContext';

// Временный защищённый экран (issue W1-3): подтверждение полного цикла аутентификации —
// приветствие с fullName и список ролей из профиля. Заменяется Layout'ом кабинетов в W1-4.
export function HomePage() {
  const { user, logout } = useAuth();

  return (
    <Flex align="center" justify="center" style={{ minHeight: '100vh' }}>
      <Card style={{ width: 480, textAlign: 'center' }}>
        <Typography.Title level={3}>
          Добро пожаловать, {user?.fullName ?? ''}
        </Typography.Title>
        <Space wrap style={{ marginBottom: 24 }}>
          {user?.roles.map((role) => (
            <Tag key={role}>{role}</Tag>
          ))}
        </Space>
        <Button danger block onClick={logout}>
          Выйти
        </Button>
      </Card>
    </Flex>
  );
}

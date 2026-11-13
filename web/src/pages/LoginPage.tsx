import { Button, Card, Flex, Form, Input, Typography } from 'antd';
import { useState } from 'react';
import { Navigate, useNavigate, useSearchParams } from 'react-router';
import { showProblem } from '../components';
import { useAuth } from '../app/authContext';

/** returnTo принимаем только как внутренний относительный путь: начинается с «/» и не «//». */
function safeReturnTo(raw: string | null): string {
  if (raw && raw.startsWith('/') && !raw.startsWith('//')) {
    return raw;
  }
  return '/';
}

// Страница входа (issue W1-3). 401 от /auth/login — тост с detail problem+json
// («Неверное имя пользователя или пароль»), форма остаётся заполненной; успех —
// профиль в контексте и редирект на returnTo (или '/').
export function LoginPage() {
  const { status, login } = useAuth();
  const [params] = useSearchParams();
  const navigate = useNavigate();
  const [submitting, setSubmitting] = useState(false);

  const returnTo = safeReturnTo(params.get('returnTo'));

  // Уже вошли — форма не нужна, на целевой экран. Важно: в статусе authenticating
  // остаёмся на форме (запрос в полёте, кнопка в loading) — редирект только по успеху.
  if (status === 'authenticated') {
    return <Navigate to={returnTo} replace />;
  }

  const onFinish = async ({ username, password }: { username: string; password: string }) => {
    setSubmitting(true);
    try {
      await login(username, password);
      navigate(returnTo, { replace: true });
    } catch (error) {
      showProblem(error);
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <Flex align="center" justify="center" style={{ minHeight: '100vh' }}>
      <Card style={{ width: 360 }}>
        <Typography.Title level={4} style={{ marginTop: 0, marginBottom: 16, textAlign: 'center' }}>
          Вход в storeops
        </Typography.Title>
        <Form layout="vertical" onFinish={onFinish} disabled={submitting} requiredMark={false}>
          <Form.Item
            name="username"
            label="Имя пользователя"
            rules={[{ required: true, message: 'Введите имя пользователя' }]}
          >
            <Input autoComplete="username" autoFocus />
          </Form.Item>
          <Form.Item
            name="password"
            label="Пароль"
            rules={[{ required: true, message: 'Введите пароль' }]}
          >
            <Input.Password autoComplete="current-password" />
          </Form.Item>
          <Button type="primary" htmlType="submit" block loading={submitting}>
            Войти
          </Button>
        </Form>
      </Card>
    </Flex>
  );
}

// Колокольчик уведомлений в Header AppLayout (issue #242, шаг W7-2): Badge с числом
// непрочитанных (polling GET /api/notifications/unread-count каждые 30с — решение
// 05-next-plan; silent-ошибки: шторм тостов при недоступном сервере недопустим, 401
// обрабатывает глобальный logout-интерцептор) + Popover со списком последних 20
// (GET /api/notifications — перечитывается при каждом открытии), «Прочитать все»
// (POST read-all, disabled при 0), клик по элементу: непрочитанное → POST {id}/read,
// переход по entity — все события нарядные (entityType=work_order, у SLA-событий
// entityId составной «<id>.<timerKind>» → берём часть до точки); ошибки явных
// действий — showProblem. Непрочитанность = readAt == null (фактический контракт,
// #245). Компонент рендерится в Header для всех ролей (внутри RouteGuard).
import { Badge, Button, Empty, Flex, Popover, Tag, Typography } from 'antd';
import { BellOutlined } from '@ant-design/icons';
import { useCallback, useEffect, useState } from 'react';
import { useNavigate } from 'react-router';
import {
  getUnreadCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  type NotificationView,
} from '../api';
import { formatDateTime } from './workOrderUiData';
import { showProblem } from './notifications';

const POLL_INTERVAL_MS = 30_000;
const LIST_SIZE = 20;

/** Подписи/цвета событий (словарь; неизвестный тип — сырой eventType). */
const EVENT_TYPE_TAGS: Record<string, { label: string; color: string }> = {
  'wo.assigned': { label: 'Назначен', color: 'blue' },
  'wo.accepted': { label: 'Принят', color: 'green' },
  'wo.rejected': { label: 'Отклонён', color: 'orange' },
  'wo.closed': { label: 'Закрыт', color: 'default' },
  'wo.sla_breached': { label: 'SLA', color: 'red' },
};

/** Навигация по entity: все события — нарядные; SLA-entityId составной
 *  («<workOrderId>.<timerKind>») — берём часть до точки. */
function targetOf(n: NotificationView): string | null {
  if (n.entityType !== 'work_order' || !n.entityId) {
    return null;
  }
  return `/work-orders/${n.entityId.split('.')[0]}`;
}

export function NotificationBell() {
  const [count, setCount] = useState(0);
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<NotificationView[] | null>(null);
  const [loading, setLoading] = useState(false);
  const [readAllBusy, setReadAllBusy] = useState(false);
  const navigate = useNavigate();

  const refreshCount = useCallback(() => {
    // Фоновый polling — silent: ошибки глушатся (шторм тостов каждые 30с при
    // недоступном сервере недопустим); 401 обрабатывает logout-интерцептор.
    getUnreadCount()
      .then((data) => setCount(data.count))
      .catch(() => undefined);
  }, []);

  // Polling 30с + refetch при focus-возврате (#83). Живёт в Header (внутри
  // RouteGuard) — после re-login монтируется заново с свежим токеном.
  useEffect(() => {
    refreshCount();
    const timer = setInterval(refreshCount, POLL_INTERVAL_MS);
    const onVisibility = () => {
      if (document.visibilityState === 'visible') {
        refreshCount();
      }
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => {
      clearInterval(timer);
      document.removeEventListener('visibilitychange', onVisibility);
    };
  }, [refreshCount]);

  const refreshList = useCallback(() => {
    setLoading(true);
    listNotifications({ size: LIST_SIZE })
      .then((page) => setItems(page.content))
      .catch((error) => showProblem(error))
      .finally(() => setLoading(false));
  }, []);

  const handleOpenChange = (next: boolean) => {
    setOpen(next);
    if (next) {
      refreshList();
    }
  };

  const handleReadAll = () => {
    setReadAllBusy(true);
    markAllNotificationsRead()
      .then(() => {
        setCount(0);
        refreshList();
      })
      .catch((error) => showProblem(error))
      .finally(() => setReadAllBusy(false));
  };

  const handleClick = (n: NotificationView) => {
    if (!n.readAt) {
      // оптимистично: счётчик уменьшаем локально (polling через 30с сверит)
      markNotificationRead(n.id)
        .then(() => setCount((c) => Math.max(0, c - 1)))
        .catch((error) => showProblem(error));
    }
    const target = targetOf(n);
    if (target) {
      setOpen(false);
      navigate(target);
    }
  };

  const content = (
    <Flex vertical gap={8} style={{ width: 420 }}>
      <Flex gap={8} align="center" justify="space-between">
        <Typography.Text strong>Уведомления</Typography.Text>
        <Flex gap={8}>
          <Button size="small" onClick={refreshList} disabled={loading}>
            Обновить
          </Button>
          <Button
            size="small"
            onClick={handleReadAll}
            disabled={count === 0 || readAllBusy}
            data-testid="notification-read-all"
          >
            Прочитать все
          </Button>
        </Flex>
      </Flex>
      {items !== null && items.length === 0 ? (
        <Empty description="Уведомлений нет" />
      ) : (
        <Flex vertical gap={4} data-testid="notification-list">
          {(items ?? []).map((n) => {
            const unread = !n.readAt;
            const tag = EVENT_TYPE_TAGS[n.eventType] ?? { label: n.eventType, color: 'default' };
            return (
              <Flex
                key={n.id}
                vertical
                gap={2}
                onClick={() => handleClick(n)}
                style={{
                  padding: '6px 8px',
                  borderRadius: 6,
                  cursor: 'pointer',
                  background: unread ? 'rgba(22,119,255,0.06)' : undefined,
                }}
                data-testid="notification-item"
              >
                <Flex gap={6} align="center">
                  <Tag color={tag.color} style={{ marginInlineEnd: 0 }}>
                    {tag.label}
                  </Tag>
                  <Typography.Text strong={unread}>{n.title}</Typography.Text>
                  {unread && <Tag color="processing">Новое</Tag>}
                </Flex>
                {n.body && (
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    {n.body}
                  </Typography.Text>
                )}
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  {formatDateTime(n.createdAt)}
                </Typography.Text>
              </Flex>
            );
          })}
        </Flex>
      )}
    </Flex>
  );

  return (
    <Badge count={count} size="small">
      <Popover
        open={open}
        onOpenChange={handleOpenChange}
        trigger={['click']}
        placement="bottomRight"
        content={content}
        arrow={false}
      >
        <Button aria-label="Уведомления" icon={<BellOutlined />} />
      </Popover>
    </Badge>
  );
}

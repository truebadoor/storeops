// Уведомления пользователя по контракту (docs/api/openapi.yaml, тег notifications).
// Скоуп = текущий пользователь (задаётся бэком). Ошибки наружу отдаёт интерцептор
// http.ts как ApiError (problem+json; 403 — чужое уведомление). Колокольчик W7-2
// делает read/read-all + polling unread-count (30с, silent-ошибки).
import { http } from './http';
import { omitEmptyQuery } from './query';
import type {
  NotificationListParams,
  NotificationUnreadCount,
  NotificationView,
} from './types';
import type { PageEnvelope } from './types';

/** Список своих уведомлений страницей (GET /api/notifications). */
export async function listNotifications(
  params: NotificationListParams = {},
): Promise<PageEnvelope<NotificationView>> {
  const { data } = await http.get<PageEnvelope<NotificationView>>('/api/notifications', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Количество непрочитанных своих уведомлений (GET /api/notifications/unread-count). */
export async function getUnreadCount(): Promise<NotificationUnreadCount> {
  const { data } = await http.get<NotificationUnreadCount>('/api/notifications/unread-count');
  return data;
}

/** Отметить своё уведомление прочитанным (POST /api/notifications/{id}/read, 204;
 *  повтор по уже прочитанному — идемпотентно 204). */
export async function markNotificationRead(id: string): Promise<void> {
  await http.post(`/api/notifications/${id}/read`);
}

/** Отметить все свои уведомления прочитанными (POST /api/notifications/read-all, 204). */
export async function markAllNotificationsRead(): Promise<void> {
  await http.post('/api/notifications/read-all');
}

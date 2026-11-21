// Юнит-тесты API-модуля уведомлений (issue W7-1): путь/параметры по контракту
// (docs/api/openapi.yaml, тег notifications), разбор ответов по живым фикстурам
// (стенд stand --fresh + пролог ЖЦ до REJECTED: у cm-servis wo.assigned [readAt]
// + wo.rejected [без readAt]), ветки 403 (чужое уведомление) / 204 (read, read-all).
// Сеть не используется — адаптер axios подменяется (см. ../test/apiTestUtils).
import { afterEach, describe, expect, it } from 'vitest';
import {
  getUnreadCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
} from './notifications';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import { adapterCapturing, rejectionOf } from '../test/apiTestUtils';
import list200 from './fixtures/notifications-200.json';
import count200 from './fixtures/notifications-unread-count-200.json';
import empty200 from './fixtures/notifications-empty-200.json';
import read403 from './fixtures/notifications-read-403.json';

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('listNotifications: путь, параметры и разбор PageEnvelope', () => {
  it('GET /api/notifications с size; 200 → PageEnvelope<NotificationView> (живая фикстура cm-servis)', async () => {
    const seen = adapterCapturing({ data: list200, status: 200 });

    const page = await listNotifications({ size: 20 });

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/notifications');
    expect(seen[0].params).toEqual({ size: 20 });
    expect(page.totalElements).toBe(2);
    // порядок ответа бэка не специфицирован — ищем по eventType
    const rejected = page.content.find((n) => n.eventType === 'wo.rejected')!;
    const assigned = page.content.find((n) => n.eventType === 'wo.assigned')!;
    // фактический контракт (расхождение openapi задокументировано #245): вместо
    // isRead — readAt, у непрочитанных ключ отсутствует
    expect(rejected.title).toBe('Наряд отклонён');
    expect(rejected.body).toContain('WO-2026-000006');
    expect(rejected.entityType).toBe('work_order');
    expect(rejected.entityId).toBe('ec278b1e-94af-49c8-9b0c-bf0e2adce4f4');
    expect(rejected.channel).toBe('IN_APP');
    expect(rejected.readAt ?? null).toBeNull(); // непрочитанное — без readAt
    expect(rejected.createdAt).toBeTruthy();
    // прочитанное — readAt проставлен
    expect(assigned.readAt).toBeTruthy();
  });

  it('пустые параметры не отправляются (omitEmptyQuery)', async () => {
    const seen = adapterCapturing({ data: empty200, status: 200 });

    await listNotifications();

    expect(seen[0].params).toEqual({});
  });

  it('unreadOnly=true уходит в query', async () => {
    const seen = adapterCapturing({ data: list200, status: 200 });

    await listNotifications({ unreadOnly: true, page: 0, size: 20 });

    expect(seen[0].params).toEqual({ unreadOnly: true, page: 0, size: 20 });
  });

  it('пустой список пользователя без уведомлений (живая фикстура cm-climat)', async () => {
    adapterCapturing({ data: empty200, status: 200 });

    const page = await listNotifications();

    expect(page.totalElements).toBe(0);
    expect(page.content).toEqual([]);
  });
});

describe('getUnreadCount: путь и разбор', () => {
  it('GET /api/notifications/unread-count → {count} (живая фикстура: 1 непрочитанное)', async () => {
    const seen = adapterCapturing({ data: count200, status: 200 });

    const { count } = await getUnreadCount();

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/notifications/unread-count');
    expect(count).toBe(1);
  });
});

describe('markNotificationRead: путь и ветки', () => {
  it('POST /api/notifications/{id}/read → 204 без тела, void', async () => {
    const seen = adapterCapturing({ data: null, status: 204 });

    const result = await markNotificationRead('n-1');

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/notifications/n-1/read');
    expect(result).toBeUndefined();
  });

  it('403 — чужое уведомление (живая фикстура cm-teplo): ApiError с detail бэка', async () => {
    adapterCapturing({
      data: read403,
      status: 403,
      headers: { 'content-type': 'application/problem+json' },
    });

    const rejection = await rejectionOf(markNotificationRead('n-foreign'));

    expect(rejection).toBeInstanceOf(ApiError);
    const error = rejection as ApiError;
    expect(error.status).toBe(403);
    expect(error.detail).toBe('Отмечать прочитанным можно только свои уведомления');
  });
});

describe('markAllNotificationsRead: путь', () => {
  it('POST /api/notifications/read-all → 204, void', async () => {
    const seen = adapterCapturing({ data: null, status: 204 });

    const result = await markAllNotificationsRead();

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/notifications/read-all');
    // тело POST отсутствует (204 без body)
    expect(seen[0].data ?? null).toBeNull();
    expect(result).toBeUndefined();
  });
});

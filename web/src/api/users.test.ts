// Юнит-тесты API-модуля пользователей (issue W8-1): путь/параметры/тела по контракту
// (docs/api/openapi.yaml, тег users), разбор ответов по живым фикстурам (стенд
// stand --fresh, сид V200: список под admin, 409 дубликат username, 409 инварианта
// ролей, PATCH-блокировка). Сеть не используется — адаптер axios подменяется
// (см. ../test/apiTestUtils).
import { afterEach, describe, expect, it } from 'vitest';
import { createUser, listUsersPage, updateUser } from './users';
import { http } from './http';
import { ApiError } from './problem';
import { clearToken } from './token';
import { adapterCapturing, bodyOf, rejectionOf } from '../test/apiTestUtils';
import users200 from './fixtures/users-200.json';
import created201 from './fixtures/users-201-created.json';
import duplicate409 from './fixtures/users-409-duplicate.json';
import roleScope409 from './fixtures/users-409-role-scope.json';
import patch200 from './fixtures/user-patch-200.json';

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('listUsersPage: путь, параметры и разбор PageEnvelope', () => {
  it('GET /api/users с фильтрами; 200 → PageEnvelope<UserView> (живая фикстура сид-пользователей)', async () => {
    const seen = adapterCapturing({ data: users200, status: 200 });

    const page = await listUsersPage({ role: 'TECHNICIAN', isActive: true, page: 0, size: 20 });

    expect(seen[0].method).toBe('get');
    expect(seen[0].url).toBe('/api/users');
    expect(seen[0].params).toEqual({ role: 'TECHNICIAN', isActive: true, page: 0, size: 20 });
    expect(page.totalElements).toBeGreaterThan(0);
    const technician = page.content.find((u) => u.roles.includes('TECHNICIAN'))!;
    expect(technician.username).toBeTruthy();
    expect(technician.fullName).toBeTruthy();
    expect(technician.isActive).toBe(true);
    // скоуп подрядчика у техники обязателен (инвариант агрегата)
    expect(technician.contractorId).toBeTruthy();
  });

  it('пустые параметры не отправляются (omitEmptyQuery)', async () => {
    const seen = adapterCapturing({ data: users200, status: 200 });

    await listUsersPage();

    expect(seen[0].params).toEqual({});
  });
});

describe('createUser: путь, тело и ветки ошибок', () => {
  it('POST /api/users с телом UserUpsert; 201 → UserView (живая фикстура созданного техника)', async () => {
    const seen = adapterCapturing({ data: created201, status: 201 });
    const request = {
      username: 'tech-demo-1',
      password: 'Demo1234!',
      fullName: 'Демо Техник',
      roles: ['TECHNICIAN' as const],
      contractorId: '3f0f9f53-6f7d-4b1e-9c1a-0f6a1f0b4001',
    };

    const user = await createUser(request);

    expect(seen[0].method).toBe('post');
    expect(seen[0].url).toBe('/api/users');
    expect(bodyOf(seen[0])).toEqual(request);
    expect(user.id).toBeTruthy();
    expect(user.username).toBeTruthy();
    expect(user.isActive).toBe(true);
  });

  it('409 — дубликат username (живая фикстура problem+json): ApiError с detail бэка', async () => {
    adapterCapturing({
      data: duplicate409,
      status: 409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const rejection = await rejectionOf(
      createUser({ username: 'admin', password: 'Demo1234!', fullName: 'Дубль', roles: ['ADMIN'] }),
    );

    expect(rejection).toBeInstanceOf(ApiError);
    const error = rejection as ApiError;
    expect(error.status).toBe(409);
    expect(error.detail).toContain('admin');
  });

  it('409 — инвариант ролей: TECHNICIAN без contractorId (живая фикстура problem+json)', async () => {
    adapterCapturing({
      data: roleScope409,
      status: 409,
      headers: { 'content-type': 'application/problem+json' },
    });

    const rejection = await rejectionOf(
      createUser({
        username: 'tech-noscope',
        password: 'Demo1234!',
        fullName: 'Без скоупа',
        roles: ['TECHNICIAN'],
      }),
    );

    expect(rejection).toBeInstanceOf(ApiError);
    const error = rejection as ApiError;
    expect(error.status).toBe(409);
    expect(error.detail).toContain('contractorId');
  });
});

describe('updateUser: путь, тело и семантика PATCH', () => {
  it('PATCH /api/users/{id} блокировкой; 200 → UserView isActive=false', async () => {
    const seen = adapterCapturing({ data: patch200, status: 200 });

    const user = await updateUser('u-1', { isActive: false });

    expect(seen[0].method).toBe('patch');
    expect(seen[0].url).toBe('/api/users/u-1');
    expect(bodyOf(seen[0])).toEqual({ isActive: false });
    expect(user.isActive).toBe(false);
  });

  it('сброс пароля уходит в теле PATCH, пустые поля не отправляются', async () => {
    const seen = adapterCapturing({ data: patch200, status: 200 });

    await updateUser('u-1', { password: 'NewPass123' });

    expect(bodyOf(seen[0])).toEqual({ password: 'NewPass123' });
  });
});

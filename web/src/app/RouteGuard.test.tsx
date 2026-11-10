import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { describe, expect, it } from 'vitest';
import { RouteGuard } from './RouteGuard';
import { AuthContext } from './authContext';
import type { AuthContextValue } from './authContext';
import type { CurrentUserView } from '../api/types';

// Юнит-тесты RouteGuard (issue W1-3): anonymous → /login с returnTo,
// authenticated → контент, authenticating → ожидание.

const dispatcher: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000002',
  username: 'dispatcher',
  fullName: 'Ирина Смирнова',
  roles: ['DISPATCHER'],
};

function authValue(partial: Partial<AuthContextValue>): AuthContextValue {
  return {
    status: 'anonymous',
    user: null,
    login: () => Promise.resolve(),
    logout: () => {},
    ...partial,
  };
}

// Проба на публичном маршруте: показывает, куда и с какими параметрами ушёл редирект.
function LoginProbe() {
  const location = useLocation();
  return <div>login-at {location.pathname + location.search}</div>;
}

function renderGuard(initialEntry: string, value: AuthContextValue) {
  return render(
    <MemoryRouter initialEntries={[initialEntry]}>
      <AuthContext.Provider value={value}>
        <Routes>
          <Route path="/login" element={<LoginProbe />} />
          <Route
            path="*"
            element={
              <RouteGuard>
                <div>guarded-content</div>
              </RouteGuard>
            }
          />
        </Routes>
      </AuthContext.Provider>
    </MemoryRouter>,
  );
}

describe('RouteGuard', () => {
  it('anonymous → редирект на /login с returnTo исходного пути (включая query)', () => {
    renderGuard('/work-orders?status=OPEN', authValue({ status: 'anonymous' }));

    expect(screen.getByText('login-at /login?returnTo=%2Fwork-orders%3Fstatus%3DOPEN')).toBeInTheDocument();
    expect(screen.queryByText('guarded-content')).not.toBeInTheDocument();
  });

  it('anonymous на «/» → чистый /login без returnTo (свежий визит, F5-сценарий)', () => {
    renderGuard('/', authValue({ status: 'anonymous' }));

    expect(screen.getByText('login-at /login')).toBeInTheDocument();
  });

  it('authenticated → контент закрытого маршрута рендерится', () => {
    renderGuard('/', authValue({ status: 'authenticated', user: dispatcher }));

    expect(screen.getByText('guarded-content')).toBeInTheDocument();
  });

  it('authenticating → вместо контента показывается ожидание (Spin)', () => {
    renderGuard('/', authValue({ status: 'authenticating', user: null }));

    expect(document.querySelector('.ant-spin')).not.toBeNull();
    expect(screen.queryByText('guarded-content')).not.toBeInTheDocument();
  });
});

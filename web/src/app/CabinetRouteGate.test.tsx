import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { MemoryRouter, Route, Routes } from 'react-router';
import { describe, expect, it } from 'vitest';
import { CabinetRouteGate } from './CabinetRouteGate';
import { AuthContext } from './authContext';
import type { AuthContextValue } from './authContext';
import type { CurrentUserView } from '../api/types';

// Юнит-тесты ролевого гейта кабинетов (issue #53): кабинет не из cabinetsForRoles —
// редирект на «/» (дефолтный кабинет), свой — контент. Паттерн — RouteGuard.test.
//
// Пробы: home — куда уходит редирект, content — защищённое содержимое.
function HomeProbe() {
  return <div>home-probe</div>;
}

function renderGate(cabinetPath: string, value: AuthContextValue) {
  return render(
    <MemoryRouter initialEntries={[cabinetPath]}>
      <AuthContext.Provider value={value}>
        <Routes>
          <Route path="/" element={<HomeProbe />} />
          <Route
            path="/dispatcher"
            element={
              <CabinetRouteGate path="/dispatcher">
                <div>dispatcher-content</div>
              </CabinetRouteGate>
            }
          />
          <Route
            path="/technician"
            element={
              <CabinetRouteGate path="/technician">
                <div>technician-content</div>
              </CabinetRouteGate>
            }
          />
        </Routes>
      </AuthContext.Provider>
    </MemoryRouter>,
  );
}

const technician: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000015',
  username: 'tech-servis-1',
  fullName: 'Алексей Морозов',
  roles: ['TECHNICIAN'],
};

const dispatcher: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000002',
  username: 'dispatcher',
  fullName: 'Ирина Смирнова',
  roles: ['DISPATCHER'],
};

// union ролей: кабинет доступен, если он в любом из наборов конфига
const adminAndTech: CurrentUserView = { ...technician, roles: ['TECHNICIAN', 'ADMIN'] };

function authValue(partial: Partial<AuthContextValue>): AuthContextValue {
  return {
    status: 'authenticated',
    user: null,
    login: () => Promise.resolve(),
    logout: () => {},
    ...partial,
  };
}

describe('CabinetRouteGate', () => {
  it('TECHNICIAN на /dispatcher — редирект на «/» (дефолтный кабинет), контент не рендерится', () => {
    renderGate('/dispatcher', authValue({ user: technician }));

    expect(screen.getByText('home-probe')).toBeInTheDocument();
    expect(screen.queryByText('dispatcher-content')).not.toBeInTheDocument();
  });

  it('DISPATCHER на /dispatcher — контент кабинета рендерится', () => {
    renderGate('/dispatcher', authValue({ user: dispatcher }));

    expect(screen.getByText('dispatcher-content')).toBeInTheDocument();
    expect(screen.queryByText('home-probe')).not.toBeInTheDocument();
  });

  it('DISPATCHER на чужом /technician — редирект, свой кабинет после него доступен', () => {
    renderGate('/technician', authValue({ user: dispatcher }));

    expect(screen.getByText('home-probe')).toBeInTheDocument();
  });

  it('union ролей: кабинет доступен, если он в наборе любой из ролей', () => {
    renderGate('/technician', authValue({ user: adminAndTech }));

    expect(screen.getByText('technician-content')).toBeInTheDocument();
  });

  it('без ролей ни один кабинет недоступен — редирект', () => {
    renderGate('/dispatcher', authValue({ user: { ...dispatcher, roles: [] } }));

    expect(screen.getByText('home-probe')).toBeInTheDocument();
  });
});

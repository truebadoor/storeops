import { fireEvent, render, screen, waitFor } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { MemoryRouter } from 'react-router';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { AppLayout } from './AppLayout';
import { AuthContext } from './authContext';
import type { AuthContextValue } from './authContext';
import type { CurrentUserView } from '../api/types';

// Юнит-тесты layout кабинета (issue W1-4): меню = union по ролям пользователя,
// header с профилем и logout, пустое состояние при ролях без кабинетов.
// #181: на <lg меню в Drawer (jsdom-мок matchMedia «узкий экран» из src/test/setup.ts
// отвечает matches:false) — renderLayout открывает Drawer гамбургером перед ассертами.
function stubMediaMatches(matches: boolean) {
  vi.stubGlobal(
    'matchMedia',
    (query: string): MediaQueryList =>
      ({
        matches,
        media: query,
        onchange: null,
        addListener: () => {},
        removeListener: () => {},
        addEventListener: () => {},
        removeEventListener: () => {},
        dispatchEvent: () => false,
      }) as unknown as MediaQueryList,
  );
}

describe('AppLayout', () => {
  const dispatcher: CurrentUserView = {
    id: '80000000-0000-0000-0000-000000000002',
    username: 'dispatcher',
    fullName: 'Ирина Смирнова',
    roles: ['DISPATCHER'],
  };

  const admin: CurrentUserView = {
    id: '80000000-0000-0000-0000-000000000001',
    username: 'admin',
    fullName: 'Системный администратор',
    roles: ['ADMIN'],
  };

  function authValue(partial: Partial<AuthContextValue>): AuthContextValue {
    return {
      status: 'authenticated',
      user: dispatcher,
      login: () => Promise.resolve(),
      logout: () => {},
      ...partial,
    };
  }

  function renderLayout(value: AuthContextValue) {
    const view = render(
      <MemoryRouter initialEntries={['/dispatcher']}>
        <AuthContext.Provider value={value}>
          <AppLayout />
        </AuthContext.Provider>
      </MemoryRouter>,
    );
    // #181: в мобильной ветке меню скрыто в закрытом Drawer — открываем гамбургером,
    // чтобы ассерты W1-4 по пунктам меню работали в обеих ветках без правок.
    const burger = view.queryByRole('button', { name: 'Меню' });
    if (burger) fireEvent.click(burger);
    return view;
  }

  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it('диспетчер: в меню только «Диспетчерская», header с именем, ролями и logout', () => {
    renderLayout(authValue({ user: dispatcher }));

    expect(screen.getByRole('menuitem', { name: /Диспетчерская/ })).toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: 'Администрирование' })).not.toBeInTheDocument();
    expect(screen.getByText('Ирина Смирнова')).toBeInTheDocument();
    expect(screen.getByText('DISPATCHER')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Выйти' })).toBeInTheDocument();
  });

  // W7-2 (#242): колокольчик уведомлений — для всех ролей (получатели: техник,
  // менеджер подрядчика, диспетчер сети, директор). Фоновый unread-count без
  // адаптера падает silent (catch) — рендер не ломается.
  it('колокольчик уведомлений в header для всех ролей', () => {
    renderLayout(authValue({ user: dispatcher }));

    expect(screen.getByRole('button', { name: 'Уведомления' })).toBeInTheDocument();
  });

  // W3-2: разделы диспетчерской — группы пунктов меню, ведущие на роуты-заглушки.
  it('диспетчер: разделы «Справочники» и «ППР-планы» с пунктами меню', () => {
    renderLayout(authValue({ user: dispatcher }));

    expect(screen.getByText('Справочники')).toBeInTheDocument();
    expect(screen.getByText('ППР-планы')).toBeInTheDocument();
    expect(screen.getByRole('menuitem', { name: 'Сети' })).toBeInTheDocument();
    expect(screen.getByRole('menuitem', { name: 'Магазины' })).toBeInTheDocument();
    expect(screen.getByRole('menuitem', { name: 'Планы ППР' })).toBeInTheDocument();
  });

  // issue #118: ADMIN — единственная роль с правом записи справочников, поэтому
  // получает и рабочий кабинет, и «Администрирование» («ADMIN может всё»).
  it('админ: видит рабочий кабинет с разделами диспетчерской и «Администрирование»', () => {
    renderLayout(authValue({ user: admin }));

    expect(screen.getByRole('menuitem', { name: /Диспетчерская/ })).toBeInTheDocument();
    expect(screen.getByText('Справочники')).toBeInTheDocument();
    expect(screen.getByRole('menuitem', { name: 'Сети' })).toBeInTheDocument();
    expect(screen.getByRole('menuitem', { name: /Администрирование/ })).toBeInTheDocument();
  });

  it('пользователь с несколькими кабинетами видит их все', () => {
    const hybrid: CurrentUserView = {
      ...dispatcher,
      username: 'hybrid',
      fullName: 'Смешанные роли',
      roles: ['DISPATCHER', 'ADMIN'],
    };
    renderLayout(authValue({ user: hybrid }));

    expect(screen.getByRole('menuitem', { name: /Диспетчерская/ })).toBeInTheDocument();
    expect(screen.getByRole('menuitem', { name: /Администрирование/ })).toBeInTheDocument();
  });

  it('пустое состояние: роли без кабинетов → «Нет доступных кабинетов» + logout', () => {
    const noCabinet: CurrentUserView = { ...dispatcher, roles: [] };
    const logout = vi.fn();
    renderLayout(authValue({ user: noCabinet, logout }));

    expect(screen.getByText('Нет доступных кабинетов')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Выйти' }));
    expect(logout).toHaveBeenCalledTimes(1);
  });

  it('logout из header вызывает logout контекста', () => {
    const logout = vi.fn();
    renderLayout(authValue({ logout }));

    fireEvent.click(screen.getByRole('button', { name: 'Выйти' }));
    expect(logout).toHaveBeenCalledTimes(1);
  });

  // issue #97: дефолт AntD Header «padding: 0 50px» вешал имя пользователя на 26px
  // глубже контента (Content padding 24). Шапка обязана совпадать с контентом.
  it('шапка выровнена с контентом: paddingInline 24 = padding Content', () => {
    renderLayout(authValue({ user: dispatcher }));

    const header = document.querySelector('.ant-layout-header');
    expect(header).not.toBeNull();
    expect((header as HTMLElement).style.paddingInline).toBe('24px');

    const content = document.querySelector('.ant-layout-content');
    expect(content).not.toBeNull();
    expect((content as HTMLElement).style.padding).toBe('24px');
  });

  // issue #181 (вариант b, решение владельца 2026-11-22): на <lg Sider не рендерится —
  // гамбургер в header открывает Drawer с тем же меню; выбор пункта Drawer закрывает
  // (закрытие с motion — ждём исчезновения пунктов из a11y-дерева).
  it('мобильный: гамбургер открывает Drawer с меню, выбор пункта закрывает Drawer', async () => {
    renderLayout(authValue({ user: dispatcher }));

    expect(screen.getByRole('menuitem', { name: /Диспетчерская/ })).toBeInTheDocument();
    expect(screen.getByRole('menuitem', { name: 'Сети' })).toBeInTheDocument();

    fireEvent.click(screen.getByRole('menuitem', { name: 'Сети' }));
    await waitFor(() => expect(screen.queryByRole('menuitem')).not.toBeInTheDocument());
  });

  it('мобильный: Sider не рендерится — рельса не съедает экран', () => {
    renderLayout(authValue({ user: dispatcher }));

    expect(document.querySelector('.ant-layout-sider')).toBeNull();
    expect(document.querySelector('.ant-drawer')).not.toBeNull();
  });

  // Ветка десктопа (≥lg): меню в Sider, гамбургера нет — как до #181.
  it('десктоп: Sider с меню, гамбургера нет', () => {
    stubMediaMatches(true);
    renderLayout(authValue({ user: dispatcher }));

    expect(screen.queryByRole('button', { name: 'Меню' })).not.toBeInTheDocument();
    expect(screen.getByRole('menuitem', { name: /Диспетчерская/ })).toBeInTheDocument();
    expect(document.querySelector('.ant-layout-sider')).not.toBeNull();
  });

  // #301 (вариант A, решение владельца 2026-11-29): в свёрнутом Sider разделы не
  // рендерятся вовсе — antd для пунктов без иконки рисует первую букву label
  // (ant-menu-inline-collapsed-noicon), а заголовки групп оставляет обрезанными.
  // Свёрнутый рельс = только иконки кабинетов (#100); разделы — после разворачивания.
  it('свёрнутый Sider: разделы скрыты — рельс только из кабинетов', () => {
    stubMediaMatches(true);
    renderLayout(authValue({ user: dispatcher }));

    const trigger = document.querySelector('.ant-layout-sider-trigger');
    expect(trigger).not.toBeNull();
    fireEvent.click(trigger as HTMLElement);

    expect(screen.getByRole('menuitem', { name: /Диспетчерская/ })).toBeInTheDocument();
    expect(screen.queryByText('Справочники')).not.toBeInTheDocument();
    expect(screen.queryByText('ППР-планы')).not.toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: 'Сети' })).not.toBeInTheDocument();
    expect(screen.queryByRole('menuitem', { name: 'Планы ППР' })).not.toBeInTheDocument();
  });
});

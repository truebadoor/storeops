import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { App } from './App';

// Smoke-тест сборки приложения (W1-1 → W1-3): провайдеры и маршруты собираются;
// без сессии закрытый «/» уводит на страницу входа (RouteGuard + AuthProvider).
describe('App', () => {
  it('анонимный пользователь с «/» попадает на страницу логина', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <App />
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Вход в storeops' })).toBeInTheDocument();
  });
});

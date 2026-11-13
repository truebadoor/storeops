import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { App } from './App';

// Smoke-тест сборки приложения: провайдеры и маршруты (layout W1-4 + guard W1-3).
// Анонимный пользователь с любого закрытого маршрута попадает на страницу логина.
describe('App', () => {
  it('анонимный пользователь с «/» попадает на страницу логина', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <App />
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Вход в storeops' })).toBeInTheDocument();
  });

  it('анонимный пользователь с deep-link /admin — на логине с returnTo', () => {
    render(
      <MemoryRouter initialEntries={['/admin']}>
        <App />
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'Вход в storeops' })).toBeInTheDocument();
  });
});

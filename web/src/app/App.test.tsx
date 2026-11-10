import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { App } from './App';

// Smoke-тест каркаса (W1-1): маршруты и провайдеры собираются,
// главная страница-заглушка рендерится.
describe('App', () => {
  it('renders the W1 placeholder home page at "/"', () => {
    render(
      <MemoryRouter initialEntries={['/']}>
        <App />
      </MemoryRouter>,
    );

    expect(screen.getByRole('heading', { name: 'storeops web — W1' })).toBeInTheDocument();
  });
});

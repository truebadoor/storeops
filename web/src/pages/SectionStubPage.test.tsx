import { render, screen } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { MemoryRouter } from 'react-router';
import { describe, expect, it } from 'vitest';
import { SectionStubPage } from './SectionStubPage';

// Юнит-тесты страницы-заглушки раздела (issue W3-2): заголовок из конфига меню,
// подсказка о будущей итерации и возврат в кабинет диспетчерской.
describe('SectionStubPage', () => {
  it('показывает название раздела и ссылку на список нарядов', () => {
    render(
      <MemoryRouter>
        <SectionStubPage title="Сети" />
      </MemoryRouter>,
    );

    expect(screen.getByText('Сети')).toBeInTheDocument();
    expect(screen.getByText(/Реализация страницы — W3-3…W3-8/)).toBeInTheDocument();
    expect(screen.getByRole('link', { name: 'К списку нарядов' })).toHaveAttribute(
      'href',
      '/dispatcher',
    );
  });
});

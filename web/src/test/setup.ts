// Глобальная подготовка тестового окружения vitest (jsdom).
import { afterEach } from 'vitest';
import { cleanup } from '@testing-library/react';

// jsdom не реализует matchMedia, а AntD использует его в responsiveObserver
// (Card/Flex/Grid) — подкладываем заглушку «всегда узкий экран».
if (typeof window.matchMedia !== 'function') {
  Object.defineProperty(window, 'matchMedia', {
    writable: true,
    value: (query: string): MediaQueryList =>
      ({
        matches: false,
        media: query,
        onchange: null,
        addListener: () => {}, // устаревший API — вызывается легаси-кодом библиотек
        removeListener: () => {},
        addEventListener: () => {},
        removeEventListener: () => {},
        dispatchEvent: () => false,
      }) as unknown as MediaQueryList,
  });
}

// vitest запущен без globals: автоочистка testing-library после каждого теста
// сама не включается — DOM между тестами протекает.
afterEach(() => {
  cleanup();
});

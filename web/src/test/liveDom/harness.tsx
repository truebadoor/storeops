// Хелперы живого DOM-прогона (issue #159).
//
// Зачем: в окружении нет браузера (chromium/playwright недоступны), поэтому
// UI-верификация выполняется рендером <App/> в jsdom с реальным axios-адаптером
// на стенд задачи. Раньше (W3-9, #124) такой прогон жил в временном файле с
// ad-hoc хелперами и давал флаки; здесь — стабильные примитивы:
//   * логин ждёт и токен, и размонтирование формы, и появление layout'а;
//   * строки ищутся по тексту в tbody (ссылки на DOM-узлы после reload «мёртвы»);
//   * подтверждение Popconfirm — только в видимом поповере (скрытые/уходящие
//     поповеры других строк живут в DOM и ловят getByRole);
//   * тосты/уведомления захватываются и проверяются через waitFor.
//
// Файлы харнесса не содержат тестов: запуск — только через раннер
// `bash scripts/dom-regression.sh` (STOREOPS_LIVE=1), в обычном `npm test`
// наборы пропускаются (describe.skipIf).
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
// Матчеры jest-dom для харнесса (toBeInTheDocument и др.) — регистрируются на весь граф.
import '@testing-library/jest-dom/vitest';
import { message, notification } from 'antd';
import { MemoryRouter } from 'react-router';
import { expect, vi } from 'vitest';
import { App } from '../../app/App';
import { http } from '../../api/http';
import { clearToken, getToken } from '../../api/token';

/** Демо-пароль сид-пользователей (только для прогона, не секрет). */
export const DEMO_PASSWORD = 'Demo1234!';

/** Захваченный problem+json-тост. */
export interface ProblemToast {
  message: string;
  description: string;
}

const messages: string[] = [];
const errorMessages: string[] = [];
const problems: ProblemToast[] = [];

/** Реальный http-адаптер на стенд + перехват тостов (jsdom не рендерит статические). */
export function installLiveHttp(coreUrl: string): void {
  // В jsdom нужен настоящий http-адаптер (axios по умолчанию берёт XHR).
  // Object.assign — типизированная замена 'http', которую union-тип адаптера не принимает.
  Object.assign(http.defaults, { adapter: 'http' });
  http.defaults.baseURL = coreUrl;
  vi.spyOn(notification, 'error').mockImplementation((config) => {
    const toast = config as { message?: string; description?: string };
    problems.push({ message: String(toast.message), description: String(toast.description) });
  });
  vi.spyOn(message, 'success').mockImplementation(((content: unknown) => {
    messages.push(String(content));
  }) as unknown as typeof message.success);
  // message.error: тосты-ошибки веток действий (например гео-тост панели техника W4-3).
  vi.spyOn(message, 'error').mockImplementation(((content: unknown) => {
    errorMessages.push(String(content));
  }) as unknown as typeof message.error);
}

/** Очистка захваченных тостов между проверками. */
export function resetLiveCapture(): void {
  messages.length = 0;
  errorMessages.length = 0;
  problems.length = 0;
}

export function liveMessages(): readonly string[] {
  return messages;
}

/** Тосты message.error (ветки-ошибки действий). */
export function liveErrorMessages(): readonly string[] {
  return errorMessages;
}

export function liveProblems(): readonly ProblemToast[] {
  return problems;
}

/** Живой DOM-прогон выполняется в ДЕСКТОП-раскладке (≥lg): глобальная заглушка matchMedia
 *  (src/test/setup.ts) отвечает «всегда узкий экран», а с #181 на <lg Sider не рендерится —
 *  меню живёт в закрытом Drawer, и loginAt не дождался бы рельсы (#274).
 *  (min-width: …) → true, (max-width: …) → false: все брейкпоинты от sm «широкие»,
 *  Grid.useBreakpoint().lg = true. Мобильная ветка (гамбургер + Drawer) покрыта
 *  юнит-тестами AppLayout («мобильный: …»). */
function stubDesktopMedia(): void {
  vi.stubGlobal(
    'matchMedia',
    (query: string): MediaQueryList =>
      ({
        matches: query.includes('min-width'),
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

/** Логин через форму + ожидание, что кабинет действительно смонтирован. */
export async function loginAt(path: string, username: string): Promise<void> {
  cleanup();
  clearToken();
  stubDesktopMedia();
  render(
    <MemoryRouter initialEntries={[path]}>
      <App />
    </MemoryRouter>,
  );
  fireEvent.change(screen.getByLabelText('Имя пользователя'), { target: { value: username } });
  fireEvent.change(screen.getByLabelText('Пароль'), { target: { value: DEMO_PASSWORD } });
  fireEvent.click(screen.getByRole('button', { name: 'Войти' }));
  // Токен ставится до setStatus('authenticated') — ждём и его, и размонтирование формы,
  // и появление layout'а: иначе первые getBy* видят пустой DOM.
  await waitFor(() => expect(getToken()).not.toBeNull(), { timeout: 5_000 });
  await waitFor(() => expect(screen.queryByLabelText('Имя пользователя')).not.toBeInTheDocument(), {
    timeout: 5_000,
  });
  // #274: прогон в десктоп-ветке layout (см. stubDesktopMedia) — кабинет смонтирован,
  // когда на месте рельса Sider с меню.
  await waitFor(() => expect(document.querySelector('.ant-layout-sider')).not.toBeNull(), {
    timeout: 5_000,
  });
}

/** Переход по пункту меню (AntD menuitem, без иконок в имени). */
export async function nav(label: string): Promise<void> {
  const item = (await screen.findAllByRole('menuitem')).find(
    (element) => element.textContent?.trim() === label,
  );
  if (!item) throw new Error(`нет пункта меню «${label}»`);
  fireEvent.click(item);
  await waitFor(() =>
    expect(
      Array.from(document.querySelectorAll('.ant-menu-item-selected')).some(
        (element) => element.textContent?.trim() === label,
      ),
    ).toBe(true),
  );
}

/** Выбор опции AntD Select внутри диалога по индексу комбобокса. */
export async function selectOption(dialog: HTMLElement, index: number, name: string): Promise<void> {
  const boxes = within(dialog).getAllByRole('combobox');
  const box = boxes[index];
  if (!box) throw new Error(`в диалоге нет комбобокса #${index}`);
  fireEvent.mouseDown(box);
  const option = await screen.findByRole('option', { name }).catch(() => {
    const rendered = Array.from(document.querySelectorAll('.ant-select-item-option')).map(
      (node) => node.textContent,
    );
    throw new Error(`нет опции «${name}»; в дропдауне: ${rendered.join(' | ')}`);
  });
  fireEvent.click(option);
}

/** Ввод в поле по подписи Form.Item. */
export function typeIn(dialog: HTMLElement, label: string, value: string): void {
  fireEvent.change(within(dialog).getByLabelText(label), { target: { value } });
}

/** Ввод даты AntD DatePicker: ISO-строка + Enter (работает и для datetime). */
export function setDate(dialog: HTMLElement, index: number, value: string): void {
  const input = within(dialog).getAllByPlaceholderText(/дд\.мм\.гггг/)[index];
  if (!input) throw new Error(`в диалоге нет DatePicker #${index}`);
  fireEvent.change(input, { target: { value } });
  fireEvent.keyDown(input, { key: 'Enter', code: 'Enter' });
}

/** Строки таблицы (без «измерительной» пустой строки AntD). */
export async function tableRows(): Promise<string[][]> {
  const table = await screen.findByRole('table');
  return Array.from(table.querySelectorAll('tbody tr'))
    .map((row) =>
      Array.from(row.querySelectorAll('td')).map((cell) => cell.textContent?.trim() ?? ''),
    )
    .filter((cells) => cells.length > 0);
}

/** Строка таблицы по подстроке (перечитывается на каждом вызове — reload её заменяет). */
export async function rowOf(text: string): Promise<HTMLElement> {
  const table = await screen.findByRole('table');
  return waitFor(
    () => {
      const row = Array.from(table.querySelectorAll('tbody tr')).find((candidate) =>
        candidate.textContent?.includes(text),
      );
      if (!row) throw new Error(`нет строки «${text}»`);
      return row as HTMLElement;
    },
    { timeout: 5_000 },
  );
}

export async function expectTotal(text: string): Promise<void> {
  expect(await screen.findByText(text)).toBeInTheDocument();
}

export async function expectMessage(text: string): Promise<void> {
  await waitFor(() => expect(messages).toContain(text), { timeout: 5_000 });
}

/** Кнопка OK открытого Popconfirm (скрытые/уходящие поповеры отсекаются по классам). */
function findPopoverOk(name: string): HTMLElement | null {
  return (
    Array.from(document.querySelectorAll<HTMLElement>('.ant-popover'))
      .filter(
        (node) =>
          !node.className.includes('ant-popover-hidden') && !node.className.includes('-leave'),
      )
      .map((popover) => within(popover).queryByRole('button', { name }))
      .find((candidate): candidate is HTMLElement => candidate !== null) ?? null
  );
}

/** Клик по триггеру + подтверждение; повтор, если jsdom «схлопнул» открытие. */
export async function confirmPopover(trigger: HTMLElement, okName: string): Promise<void> {
  for (let attempt = 0; attempt < 3; attempt += 1) {
    fireEvent.click(trigger);
    const button = await waitFor(
      () => {
        const found = findPopoverOk(okName);
        if (!found) throw new Error(`нет кнопки «${okName}»`);
        return found;
      },
      { timeout: 1_500 },
    ).catch(() => null);
    if (button) {
      fireEvent.click(button);
      return;
    }
  }
  throw new Error(`popconfirm «${okName}» не открылся после 3 попыток`);
}

/** Минимальный валидный PNG 480×320 (аналог make_png из scripts/smoke.sh).
 *  Чистые Uint8Array/DataView + несжатые deflate-блоки (stored) + adler32 —
 *  без node Buffer/zlib, чтобы файл тайпчекался браузерным tsconfig (#228). */
export function pngBytes(): Uint8Array {
  const concat = (parts: Uint8Array[]): Uint8Array => {
    const total = parts.reduce((n, p) => n + p.length, 0);
    const out = new Uint8Array(total);
    let pos = 0;
    for (const part of parts) {
      out.set(part, pos);
      pos += part.length;
    }
    return out;
  };
  const crc32 = (buf: Uint8Array): number => {
    let crc = -1;
    for (const byte of buf) {
      crc = (crc >>> 8) ^ (0xedb88320 & ((crc ^ byte) << 24 ? crc ^ byte : (crc ^ byte) & 0xff));
    }
    return (crc ^ -1) >>> 0;
  };
  const chunk = (type: string, data: Uint8Array): Uint8Array => {
    const out = new Uint8Array(12 + data.length);
    const view = new DataView(out.buffer);
    view.setUint32(0, data.length);
    for (let i = 0; i < 4; i++) {
      out[4 + i] = type.charCodeAt(i);
    }
    out.set(data, 8);
    view.setUint32(8 + data.length, crc32(out.subarray(4, 8 + data.length)));
    return out;
  };
  const ihdr = new Uint8Array(13);
  const ihdrView = new DataView(ihdr.buffer);
  ihdrView.setUint32(0, 480);
  ihdrView.setUint32(4, 320);
  ihdr[8] = 8; // bit depth
  ihdr[9] = 2; // color type RGB

  // несжатый zlib-поток: 0x78 0x01, stored-блоки ≤65535 байт, adler32
  const rowLen = 1 + 480 * 3;
  const raw = new Uint8Array(320 * rowLen);
  for (let y = 0; y < 320; y++) {
    raw[y * rowLen] = 0; // filter type 0
    raw.fill(200, y * rowLen + 1, (y + 1) * rowLen);
  }
  const blocks = Math.ceil(raw.length / 65535);
  const idat = new Uint8Array(2 + raw.length + blocks * 5 + 4);
  const idatView = new DataView(idat.buffer);
  idat[0] = 0x78;
  idat[1] = 0x01;
  let pos = 2;
  for (let b = 0; b < blocks; b++) {
    const start = b * 65535;
    const len = Math.min(65535, raw.length - start);
    idat[pos] = b === blocks - 1 ? 1 : 0; // BFINAL/BTYPE=stored
    idat[pos + 1] = len & 0xff;
    idat[pos + 2] = len >>> 8;
    idat[pos + 3] = (len & 0xff) ^ 0xff;
    idat[pos + 4] = ((len >>> 8) & 0xff) ^ 0xff;
    idat.set(raw.subarray(start, start + len), pos + 5);
    pos += 5 + len;
  }
  let a = 1;
  let sum = 0;
  for (const byte of raw) {
    a = (a + byte) % 65521;
    sum = (sum + a) % 65521;
  }
  idatView.setUint32(pos, ((sum << 16) | a) >>> 0);
  return concat([
    new Uint8Array([137, 80, 78, 71, 13, 10, 26, 10]),
    chunk('IHDR', ihdr),
    chunk('IDAT', idat),
    chunk('IEND', new Uint8Array(0)),
  ]);
}

// postPhotoMultipart — node-only (require('form-data') + Buffer + axios http-адаптер) —
// вынесен в harness.node.ts (#237): этот файл тайпчекается браузерным tsconfig
// (types: ["node"] убран из проекта в #237).

/** Счётчики сид-списков напрямую через API — preflight «стенд чистый». */
export async function seedCounts(coreUrl: string): Promise<Record<string, number>> {
  const login = await fetch(`${coreUrl}/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username: 'admin', password: DEMO_PASSWORD }),
  });
  if (!login.ok) throw new Error(`preflight: login admin → HTTP ${login.status}`);
  const { token } = (await login.json()) as { token: string };
  const endpoints: Record<string, string> = {
    networks: 'networks',
    zones: 'service-zones',
    stores: 'stores',
    equipment: 'equipment',
    sensors: 'sensors',
    contractors: 'contractors',
    contracts: 'contracts',
    slaPolicies: 'sla-policies',
    pmPlans: 'pm-plans',
  };
  const counts: Record<string, number> = {};
  for (const [key, path] of Object.entries(endpoints)) {
    const response = await fetch(`${coreUrl}/api/${path}?page=0&size=1`, {
      headers: { Authorization: `Bearer ${token}` },
    });
    if (!response.ok) throw new Error(`preflight: GET /api/${path} → HTTP ${response.status}`);
    const page = (await response.json()) as { totalElements: number };
    counts[key] = page.totalElements;
  }
  return counts;
}

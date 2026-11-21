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
import axiosDefault from 'axios';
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

/** Логин через форму + ожидание, что кабинет действительно смонтирован. */
export async function loginAt(path: string, username: string): Promise<void> {
  cleanup();
  clearToken();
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

/** Минимальный валидный PNG 480×320 (аналог make_png из scripts/smoke.sh). */
export function pngBytes(): Uint8Array {
  const W = 480;
  const H = 320;
  const crc32 = (buf: Uint8Array): number => {
    let crc = -1;
    for (const byte of buf) {
      crc = (crc >>> 8) ^ (0xedb88320 & ((crc ^ byte) << 24 ? crc ^ byte : (crc ^ byte) & 0xff));
    }
    return (crc ^ -1) >>> 0;
  };
  const chunk = (type: string, data: Uint8Array): Uint8Array => {
    const len = Buffer.alloc(4);
    len.writeUInt32BE(data.length);
    const body = Buffer.concat([Buffer.from(type, 'ascii'), data]);
    const crcBuf = Buffer.alloc(4);
    crcBuf.writeUInt32BE(crc32(body));
    return Buffer.concat([len, body, crcBuf]);
  };
  const ihdr = Buffer.alloc(13);
  ihdr.writeUInt32BE(W, 0);
  ihdr.writeUInt32BE(H, 4);
  ihdr[8] = 8;
  ihdr[9] = 2;
  const row = Buffer.concat([Buffer.from([0]), Buffer.alloc(W * 3, 200)]);
  return new Uint8Array(
    Buffer.concat([
      Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]),
      chunk('IHDR', ihdr),
      chunk('IDAT', require('zlib').deflateSync(Buffer.concat(Array.from({ length: H }, () => row)))),
      chunk('IEND', new Uint8Array(0)),
    ]),
  );
}

/** POST фото multipart'ом через form-data (штатный node-путь axios http-адаптера):
 *  jsdom-FormData/File не сериализуются, а ручной boundary — 413 (наблюдение
 *  liveDom-прогона W4-4). Возвращает HTTP-код. */
export async function postPhotoMultipart(
  coreUrl: string,
  token: string,
  visitId: string,
  kind: 'PHOTO_BEFORE' | 'PHOTO_AFTER' | 'CHECKLIST_PHOTO',
  clientOperationId: string,
): Promise<number> {
  // eslint-disable-next-line @typescript-eslint/no-require-imports
  const NodeFormData = require('form-data');
  const form = new NodeFormData();
  form.append('file', Buffer.from(pngBytes()), { filename: 'live.png', contentType: 'image/png' });
  form.append('kind', kind);
  form.append('clientOperationId', clientOperationId);
  const response = await axiosDefault.post(`${coreUrl}/api/visits/${visitId}/photos`, form, {
    headers: { Authorization: `Bearer ${token}`, ...form.getHeaders() },
    adapter: 'http',
  });
  return response.status;
}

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

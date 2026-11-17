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
}

/** Очистка захваченных тостов между проверками. */
export function resetLiveCapture(): void {
  messages.length = 0;
  problems.length = 0;
}

export function liveMessages(): readonly string[] {
  return messages;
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

// Живой демо-сценарий W3 (issue #159, фаза 6 ранбука). Запускается только
// раннером на **свежем томе** (`scripts/dom-regression.sh` пересоздаёт стенд
// перед этим набором). В обычном `npm test` пропускается.
//
// Цепочка: сеть → зона → магазин → оборудование → датчик → подрядчик →
// договор + зона → activate → SLA → ППР-план → «Сгенерировать наряды» →
// наряд origin=PM в списке.
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { http } from '../../api/http';
import {
  confirmPopover,
  expectMessage,
  installLiveHttp,
  liveMessages,
  loginAt,
  nav,
  rowOf,
  selectOption,
  setDate,
  tableRows,
  typeIn,
} from './harness';

const LIVE = import.meta.env.VITE_STOREOPS_LIVE === '1';
const CORE = import.meta.env.VITE_STOREOPS_CORE_URL ?? '';

describe.skipIf(!LIVE)('W3 · демо-сценарий (чистый том)', () => {
  beforeAll(() => {
    if (!LIVE) return;
    if (!CORE) throw new Error('STOREOPS_CORE_URL не задан — запускать через scripts/dom-regression.sh');
    installLiveHttp(CORE);
  });

  afterAll(() => {
    http.defaults.adapter = undefined;
  });

  it('сеть → … → ППР-план → generate → наряд origin=PM', async () => {
    await loginAt('/dispatcher/networks', 'admin');

    fireEvent.click(screen.getByRole('button', { name: '+ Сеть' }));
    let dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Код', 'DEMO-W3');
    typeIn(dialog, 'Название', 'Демо W3');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Сеть создана');

    await nav('Зоны обслуживания');
    fireEvent.click(screen.getByRole('button', { name: '+ Зона' }));
    dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Название', 'Демо-зона');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Зона создана');

    await nav('Магазины');
    fireEvent.click(screen.getByRole('button', { name: '+ Магазин' }));
    dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'Демо W3');
    typeIn(dialog, 'Код', 'DEMO-001');
    typeIn(dialog, 'Название', 'Демо W3 — магазин');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Магазин создан');

    await nav('Оборудование');
    fireEvent.click(screen.getByRole('button', { name: '+ Оборудование' }));
    dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'Демо W3 — магазин');
    typeIn(dialog, 'Код', 'DEMO-001-RF-01');
    typeIn(dialog, 'Название', 'Демо W3 — морозильный ларь');
    await selectOption(dialog, 1, 'Холодильное');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Оборудование создано');

    await nav('Датчики');
    fireEvent.click(screen.getByRole('button', { name: '+ Датчик' }));
    dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'Демо W3 — магазин');
    await selectOption(dialog, 1, 'Демо W3 — морозильный ларь (DEMO-001-RF-01)');
    typeIn(dialog, 'Код', 'DEMO-001-RF-01-T1');
    typeIn(dialog, 'Тип', 'TEMPERATURE');
    typeIn(dialog, 'Единица измерения', '°C');
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[0], { target: { value: '-20' } });
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[1], { target: { value: '-16' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Датчик создан');

    await nav('Подрядчики');
    fireEvent.click(screen.getByRole('button', { name: '+ Подрядчик' }));
    dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Название', 'ООО «ДемоСервис»');
    typeIn(dialog, 'ИНН', '7712345678');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Подрядчик создан');

    await nav('Договоры');
    fireEvent.click(screen.getByRole('button', { name: '+ Договор' }));
    dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'ООО «ДемоСервис»');
    await selectOption(dialog, 1, 'Демо W3');
    typeIn(dialog, 'Номер', 'DEMO-2026/001');
    setDate(dialog, 0, '2026-11-01');
    setDate(dialog, 1, '2027-11-01');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[2]);
    fireEvent.click(await screen.findByRole('option', { name: 'Демо-зона' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Договор создан');

    const draftRow = await rowOf('DEMO-2026/001');
    expect(within(draftRow).getByText('Черновик')).toBeInTheDocument();
    fireEvent.click(within(draftRow).getByRole('button', { name: 'Активировать' }));
    await expectMessage('Договор «DEMO-2026/001» активирован');
    const activeRow = await rowOf('DEMO-2026/001');
    await waitFor(() => expect(within(activeRow).getByText('Активен')).toBeInTheDocument());

    await nav('SLA-политики');
    fireEvent.click(screen.getByRole('button', { name: '+ Политика' }));
    dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Код', 'SLA-DEMO');
    typeIn(dialog, 'Название', 'Демо SLA');
    await selectOption(dialog, 0, 'Высокий');
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[0], { target: { value: '30' } });
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[1], { target: { value: '120' } });
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[2], { target: { value: '480' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('SLA-политика создана');

    await nav('Планы ППР');
    fireEvent.click(screen.getByRole('button', { name: '+ План' }));
    dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'Демо W3');
    typeIn(dialog, 'Название', 'Демо W3 — план ППР');
    await selectOption(dialog, 1, 'Ежемесячно');
    await selectOption(dialog, 2, 'Холодильное');
    await selectOption(dialog, 3, 'SLA-DEMO — Демо SLA');
    fireEvent.click(within(dialog).getByRole('button', { name: '+ Пункт' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Идентификатор'), {
      target: { value: 'clean' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Текст пункта чек-листа'), {
      target: { value: 'Очистить конденсатор' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('План ППР создан');

    const planRow = await rowOf('Демо W3 — план ППР');
    await confirmPopover(
      within(planRow).getByRole('button', { name: 'Сгенерировать наряды Демо W3 — план ППР' }),
      'Сгенерировать',
    );
    await waitFor(() =>
      expect(liveMessages().some((m) => m.startsWith('Сгенерировано нарядов:'))).toBe(true),
    );
    expect(liveMessages().find((m) => m.startsWith('Сгенерировано нарядов:'))).toBe(
      'Сгенерировано нарядов: 1',
    );

    await screen.findByText('Наряды');
    await waitFor(async () => {
      expect((await tableRows()).length).toBeGreaterThan(1);
    });
    const orders = await tableRows();
    expect(orders[0][0]).toMatch(/^WO-/);
    expect(orders[0][1]).toBe('Демо W3 — план ППР');
    expect(orders[0][2]).toBe('ППР');
  });
});

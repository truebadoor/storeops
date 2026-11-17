// Живой DOM-регресс W3 (issue #159). Запускается только раннером
// (`bash scripts/dom-regression.sh`), который поднимает чистый стенд и задаёт
// STOREOPS_LIVE=1 + STOREOPS_CORE_URL. В обычном `npm test` набор пропускается,
// поэтому локальные/CI-прогоны не зависят от стенда.
//
// Порядок фаз совпадает с ранбуком docs/plans/web-w3-regression.md §5:
// read-only → справочники → договоры/SLA → ППР → роли.
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import { afterAll, afterEach, beforeAll, beforeEach, describe, expect, it } from 'vitest';
import { http } from '../../api/http';
import { clearToken } from '../../api/token';
import {
  confirmPopover,
  expectMessage,
  expectTotal,
  installLiveHttp,
  liveMessages,
  liveProblems,
  loginAt,
  nav,
  resetLiveCapture,
  rowOf,
  seedCounts,
  selectOption,
  setDate,
  tableRows,
  typeIn,
} from './harness';

const LIVE = import.meta.env.VITE_STOREOPS_LIVE === '1';
const CORE = import.meta.env.VITE_STOREOPS_CORE_URL ?? '';

const SEED_COUNTS = {
  networks: 3,
  zones: 3,
  stores: 12,
  equipment: 32,
  sensors: 16,
  contractors: 3,
  contracts: 5,
  slaPolicies: 4,
  pmPlans: 2,
} as const;

describe.skipIf(!LIVE)('W3 · живой DOM-регресс (фазы 1–5)', () => {
  beforeAll(async () => {
    if (!LIVE) return;
    if (!CORE) throw new Error('STOREOPS_CORE_URL не задан — запускать через scripts/dom-regression.sh');
    installLiveHttp(CORE);
    // Preflight: на «грязном» стенде падаем сразу и с внятным diff, а не каскадом.
    const counts = await seedCounts(CORE);
    expect(counts, `стенд не чистый (пересоздайте: stand.sh up --fresh): ${JSON.stringify(counts)}`).toEqual(
      SEED_COUNTS,
    );
  });

  afterAll(() => {
    http.defaults.adapter = undefined;
  });

  beforeEach(() => resetLiveCapture());
  afterEach(() => clearToken());

  it('Фаза 1: меню, девять списков, фильтры и URL-sync (admin)', async () => {
    await loginAt('/dispatcher', 'admin');
    await screen.findByText('Системный администратор');

    const menu = (await screen.findAllByRole('menuitem')).map((item) => item.textContent?.trim());
    expect(menu).toEqual(
      expect.arrayContaining([
        'Диспетчерская',
        'Сети',
        'Зоны обслуживания',
        'Магазины',
        'Оборудование',
        'Датчики',
        'Подрядчики',
        'Договоры',
        'SLA-политики',
        'Планы ППР',
      ]),
    );

    await nav('Сети');
    await expectTotal('Всего сетей: 3');
    expect(await tableRows()).toHaveLength(3);

    await nav('Зоны обслуживания');
    await expectTotal('Всего зон: 3');

    await nav('Магазины');
    await expectTotal('Всего магазинов: 12');

    await nav('Оборудование');
    await expectTotal('Всего единиц оборудования: 32');

    await nav('Датчики');
    await expectTotal('Всего датчиков: 16');

    await nav('Подрядчики');
    await expectTotal('Всего подрядчиков: 3');

    await nav('Договоры');
    await expectTotal('Всего договоров: 5');

    await nav('SLA-политики');
    await expectTotal('Всего SLA-политик: 4');

    await nav('Планы ППР');
    await expectTotal('Всего планов ППР: 2');

    // фильтр + URL-sync
    await nav('Сети');
    const search = screen.getByPlaceholderText('Код или название');
    fireEvent.change(search, { target: { value: 'Альфа' } });
    fireEvent.keyDown(search, { key: 'Enter', code: 'Enter' });
    await expectTotal('Всего сетей: 1');
    expect((await tableRows())[0][0]).toBe('NET-ALPHA');

    fireEvent.mouseDown(screen.getAllByRole('combobox')[0]);
    fireEvent.click(await screen.findByRole('option', { name: 'Архив' }));
    expect(await screen.findByText('Сети не найдены')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Сбросить' }));
    await expectTotal('Всего сетей: 3');
  });

  it('Фаза 1: deep-link восстанавливает фильтр из URL', async () => {
    await loginAt('/dispatcher/networks?q=Бета', 'admin');
    await expectTotal('Всего сетей: 1');
    expect((await tableRows())[0][1]).toBe('Бета Март');

    await loginAt('/dispatcher/networks?status=ARCHIVED', 'admin');
    expect(await screen.findByText('Сети не найдены')).toBeInTheDocument();
  });

  it('Фаза 2: сеть — создание и редактирование', async () => {
    await loginAt('/dispatcher/networks', 'admin');
    await expectTotal('Всего сетей: 3');

    fireEvent.click(screen.getByRole('button', { name: '+ Сеть' }));
    const dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Код', 'NET-W39');
    typeIn(dialog, 'Название', 'Регресс W3-9');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await expectMessage('Сеть создана');
    await expectTotal('Всего сетей: 4');

    fireEvent.click(within(await rowOf('NET-W39')).getByRole('button', { name: 'Изменить' }));
    const editDialog = await screen.findByRole('dialog');
    typeIn(editDialog, 'Название', 'Регресс W3-9 (2)');
    fireEvent.click(within(editDialog).getByRole('button', { name: 'Сохранить' }));

    await expectMessage('Сеть изменена');
    expect(await screen.findByText('Регресс W3-9 (2)')).toBeInTheDocument();
  });

  it('Фаза 2: зона — создание, архивация, 409 при активных магазинах', async () => {
    await loginAt('/dispatcher/service-zones', 'admin');
    await expectTotal('Всего зон: 3');

    fireEvent.click(screen.getByRole('button', { name: '+ Зона' }));
    const dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Название', 'Регресс W3-9');
    typeIn(dialog, 'Описание', 'Тестовая зона регресса');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Зона создана');

    const zoneRow = await rowOf('Регресс W3-9');
    await confirmPopover(
      within(zoneRow).getByRole('button', { name: 'Архивировать зону Регресс W3-9' }),
      'Архивировать',
    );
    await expectMessage('Зона «Регресс W3-9» архивирована');
    await waitFor(() => expect(within(zoneRow).getByText('Архив')).toBeInTheDocument());

    const northRow = await rowOf('Север');
    await confirmPopover(
      within(northRow).getByRole('button', { name: 'Архивировать зону Север' }),
      'Архивировать',
    );
    await waitFor(() => expect(liveProblems().length).toBeGreaterThan(0));
    expect(liveProblems().at(-1)?.message).toContain('409');
    expect(liveProblems().at(-1)?.description).toContain('4 активных магазинов');
  });

  it('Фаза 2: магазин → оборудование → датчик, 409 сети, каскад архивации', async () => {
    await loginAt('/dispatcher/stores', 'admin');
    await expectTotal('Всего магазинов: 12');

    fireEvent.click(screen.getByRole('button', { name: '+ Магазин' }));
    let dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'Регресс W3-9 (2)');
    typeIn(dialog, 'Код', 'W39-001');
    typeIn(dialog, 'Название', 'Регресс W39 — магазин');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Магазин создан');

    // 409: сеть с активным магазином
    await nav('Сети');
    await confirmPopover(
      within(await rowOf('NET-W39')).getByRole('button', { name: 'Архивировать сеть NET-W39' }),
      'Архивировать',
    );
    await waitFor(() => expect(liveProblems().length).toBeGreaterThan(0));
    expect(liveProblems().at(-1)?.message).toContain('409');

    // оборудование
    await nav('Оборудование');
    fireEvent.click(screen.getByRole('button', { name: '+ Оборудование' }));
    dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'Регресс W39 — магазин');
    typeIn(dialog, 'Код', 'W39-001-RF-01');
    typeIn(dialog, 'Название', 'Регресс W39 — морозильный ларь');
    await selectOption(dialog, 1, 'Холодильное');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Оборудование создано');

    // датчик (каскад магазин → оборудование)
    await nav('Датчики');
    fireEvent.click(screen.getByRole('button', { name: '+ Датчик' }));
    dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'Регресс W39 — магазин');
    await selectOption(dialog, 1, 'Регресс W39 — морозильный ларь (W39-001-RF-01)');
    typeIn(dialog, 'Код', 'W39-001-RF-01-T1');
    typeIn(dialog, 'Тип', 'TEMPERATURE');
    typeIn(dialog, 'Единица измерения', '°C');
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[0], { target: { value: '-20' } });
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[1], { target: { value: '-16' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Датчик создан');

    // архивация оборудования: датчик остаётся активным
    await nav('Оборудование');
    const equipmentSearch = screen.getByPlaceholderText('Код, название, серийник или QR');
    fireEvent.change(equipmentSearch, { target: { value: 'W39-001-RF-01' } });
    fireEvent.keyDown(equipmentSearch, { key: 'Enter', code: 'Enter' });
    await confirmPopover(
      within(await rowOf('W39-001-RF-01')).getByRole('button', {
        name: 'Архивировать оборудование W39-001-RF-01',
      }),
      'Архивировать',
    );
    expect(
      await screen.findByText(
        'Датчики оборудования не архивируются каскадно и останутся в справочнике. Действие необратимо.',
      ),
    ).toBeInTheDocument();
    await expectMessage('Оборудование «Регресс W39 — морозильный ларь» архивировано');

    await nav('Датчики');
    expect(within(await rowOf('W39-001-RF-01-T1')).getByText('Активна')).toBeInTheDocument();

    // архивация датчика
    await confirmPopover(
      within(await rowOf('W39-001-RF-01-T1')).getByRole('button', {
        name: 'Архивировать датчик W39-001-RF-01-T1',
      }),
      'Архивировать',
    );
    await expectMessage('Датчик «W39-001-RF-01-T1» архивирован');

    // каскад: архивация магазина → архивация сети
    await nav('Магазины');
    await confirmPopover(
      within(await rowOf('W39-001')).getByRole('button', { name: 'Архивировать магазин W39-001' }),
      'Архивировать',
    );
    await expectMessage('Магазин «Регресс W39 — магазин» архивирован');

    await nav('Сети');
    const networkRow = await rowOf('NET-W39');
    await confirmPopover(
      within(networkRow).getByRole('button', { name: 'Архивировать сеть NET-W39' }),
      'Архивировать',
    );
    await expectMessage('Сеть «Регресс W3-9 (2)» архивирована');
    await waitFor(() => expect(within(networkRow).getByText('Архив')).toBeInTheDocument());
  });

  it('Фаза 3: 409 подрядчика, договор DRAFT → ACTIVE → TERMINATED', async () => {
    await loginAt('/dispatcher/contractors', 'admin');
    await expectTotal('Всего подрядчиков: 3');

    await confirmPopover(
      within(await rowOf('ООО «СервисПро»')).getByRole('button', {
        name: 'Архивировать подрядчика ООО «СервисПро»',
      }),
      'Архивировать',
    );
    await waitFor(() => expect(liveProblems().length).toBeGreaterThan(0));
    expect(liveProblems().at(-1)?.message).toContain('409');
    expect(liveProblems().at(-1)?.description).toContain('незавершённый договор');

    fireEvent.click(screen.getByRole('button', { name: '+ Подрядчик' }));
    let dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Название', 'ООО «Регресс W3-9»');
    typeIn(dialog, 'ИНН', '7712345678');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Подрядчик создан');

    await nav('Договоры');
    fireEvent.click(screen.getByRole('button', { name: '+ Договор' }));
    dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'ООО «Регресс W3-9»');
    await selectOption(dialog, 1, 'Альфа Ритейл');
    typeIn(dialog, 'Номер', 'W39-2026/001');
    setDate(dialog, 0, '2026-11-01');
    setDate(dialog, 1, '2027-11-01');
    fireEvent.mouseDown(within(dialog).getAllByRole('combobox')[2]);
    fireEvent.click(await screen.findByRole('option', { name: 'Север' }));
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('Договор создан');

    const draftRow = await rowOf('W39-2026/001');
    expect(within(draftRow).getByText('Черновик')).toBeInTheDocument();

    fireEvent.click(within(draftRow).getByRole('button', { name: 'Активировать' }));
    await expectMessage('Договор «W39-2026/001» активирован');
    const activeRow = await rowOf('W39-2026/001');
    await waitFor(() => expect(within(activeRow).getByText('Активен')).toBeInTheDocument());

    await confirmPopover(
      within(activeRow).getByRole('button', { name: 'Расторгнуть договор W39-2026/001' }),
      'Расторгнуть',
    );
    await expectMessage('Договор «W39-2026/001» расторгнут');
    const terminatedRow = await rowOf('W39-2026/001');
    await waitFor(() => expect(within(terminatedRow).getByText('Расторгнут')).toBeInTheDocument());
  });

  it('Фаза 3: SLA-политика — создание, архивация, 409 при активных планах', async () => {
    await loginAt('/dispatcher/sla-policies', 'admin');
    await expectTotal('Всего SLA-политик: 4');

    fireEvent.click(screen.getByRole('button', { name: '+ Политика' }));
    const dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Код', 'SLA-W39');
    typeIn(dialog, 'Название', 'Регресс W3-9');
    await selectOption(dialog, 0, 'Средний');
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[0], { target: { value: '45' } });
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[1], { target: { value: '180' } });
    fireEvent.change(within(dialog).getAllByRole('spinbutton')[2], { target: { value: '600' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('SLA-политика создана');

    const policyRow = await rowOf('SLA-W39');
    expect(within(policyRow).getByText('00:45')).toBeInTheDocument();

    await confirmPopover(
      within(policyRow).getByRole('button', { name: 'Архивировать SLA-политику SLA-W39' }),
      'Архивировать',
    );
    await expectMessage('SLA-политика «Регресс W3-9» архивирована');
    const archivedRow = await rowOf('SLA-W39');
    await waitFor(() => expect(within(archivedRow).getByText('Архив')).toBeInTheDocument());

    await confirmPopover(
      within(await rowOf('SLA-MEDIUM')).getByRole('button', {
        name: 'Архивировать SLA-политику SLA-MEDIUM',
      }),
      'Архивировать',
    );
    await waitFor(() => expect(liveProblems().length).toBeGreaterThan(0));
    expect(liveProblems().at(-1)?.message).toContain('409');
    expect(liveProblems().at(-1)?.description).toContain('2 активных ППР-планов');
  });

  it('Фаза 4: ППР-план → generate → наряды origin=PM', async () => {
    await loginAt('/dispatcher/pm-plans', 'admin');
    await expectTotal('Всего планов ППР: 2');

    fireEvent.click(screen.getByRole('button', { name: '+ План' }));
    const dialog = await screen.findByRole('dialog');
    await selectOption(dialog, 0, 'Альфа Ритейл');
    typeIn(dialog, 'Название', 'Регресс W3-9 — план ППР');
    await selectOption(dialog, 1, 'Ежемесячно');
    await selectOption(dialog, 2, 'Холодильное');
    fireEvent.change(within(dialog).getByLabelText('Длительность (ч)'), {
      target: { value: '2' },
    });
    await selectOption(dialog, 3, 'SLA-MEDIUM — Средний (реакция 1ч / прибытие 4ч / устранение 24ч)');
    fireEvent.click(within(dialog).getByRole('button', { name: '+ Пункт' }));
    fireEvent.change(within(dialog).getByPlaceholderText('Идентификатор'), {
      target: { value: 'clean' },
    });
    fireEvent.change(within(dialog).getByPlaceholderText('Текст пункта чек-листа'), {
      target: { value: 'Очистить конденсатор' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));
    await expectMessage('План ППР создан');

    await confirmPopover(
      within(await rowOf('Регресс W3-9 — план ППР')).getByRole('button', {
        name: 'Сгенерировать наряды Регресс W3-9 — план ППР',
      }),
      'Сгенерировать',
    );
    await waitFor(() =>
      expect(liveMessages().some((m) => m.startsWith('Сгенерировано нарядов:'))).toBe(true),
    );

    await screen.findByText('Наряды');
    await waitFor(async () => {
      expect((await tableRows()).length).toBeGreaterThan(1);
    });
    const rows = await tableRows();
    expect(rows.filter((row) => row.includes('Регресс W3-9 — план ППР')).length).toBe(4);
    expect(rows[0][0]).toMatch(/^WO-/);
  });

  it('Фаза 5: manager-alpha — своя сеть и 403 на запись справочника', async () => {
    await loginAt('/dispatcher/stores', 'manager-alpha');
    await expectTotal('Всего магазинов: 4');
    await waitFor(async () => {
      const rows = await tableRows();
      expect(rows).toHaveLength(4);
      expect(rows.every((row) => row.includes('Альфа Ритейл'))).toBe(true);
    });

    await nav('Сети');
    fireEvent.click(screen.getByRole('button', { name: '+ Сеть' }));
    const dialog = await screen.findByRole('dialog');
    typeIn(dialog, 'Код', 'NET-W39-FORBIDDEN');
    typeIn(dialog, 'Название', 'Не должно создаться');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Создать' }));

    await waitFor(() => expect(liveProblems().length).toBeGreaterThan(0));
    expect(liveProblems().at(-1)?.message).toContain('403');
  });

  it('Фаза 5: dispatcher — ППР-планы доступны; tech-servis-1 — гвард кабинета', async () => {
    await loginAt('/dispatcher/pm-plans', 'dispatcher');
    await expectTotal('Всего планов ППР: 3');
    fireEvent.click(screen.getByRole('button', { name: '+ План' }));
    expect(await screen.findByRole('dialog')).toBeInTheDocument();

    await loginAt('/dispatcher/networks', 'tech-servis-1');
    await screen.findByText('Мои наряды');
    const menu = (await screen.findAllByRole('menuitem')).map((item) => item.textContent?.trim());
    expect(menu).not.toContain('Справочники');
    expect(screen.queryByText('Всего сетей: 3')).not.toBeInTheDocument();
  });
});

// Юнит-тесты секции «Выполнение работ» техника (issue W4-4/#171): гейтинг (техник +
// свой наряд + активный визит IN_PROGRESS; после submit — скрыта), чек-лист по шаблону
// (предзаполнение из visit.checklistResult, блокировка сохранения без ответов, PUT payload
// 1:1 контракту) и свободный (добавить/удалить пункт, текст пункта = label без id, ≥1 пункт), фото
// ДО/ПОСЛЕ (multipart: kind + clientOperationId на попытку; 413 → тост), запчасти
// (валидация модала, addPart payload, удаление только своей записи; 409 → тост).
// Сеть не используется — pageAdapter отвечает по URL (pageAdapter W3-3).
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { message as antdMessage, notification } from 'antd';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import { AuthContext, type AuthContextValue } from '../app/authContext';
import {
  callsTo,
  installPageAdapter,
  type PageRoute,
  type RecordedRequest,
  type StubResponse,
} from '../test/pageAdapter';
import { VisitExecutionPanel } from './VisitExecutionPanel';
import type { ChecklistTemplateItem, CurrentUserView, VisitView, WorkOrderView } from '../api';
import visitInProgressJson from '../api/fixtures/visit-checkin-201.json';
import part201 from '../api/fixtures/visit-part-201.json';

// showProblem зовёт статический notification.error, успех — message.success:
// рендер тостов в тестах не нужен, проверяется сам факт (конвенция W2-4).
vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);

const TECHNICIAN_ID = '80000000-0000-0000-0000-000000000015';
const OTHER_TECH_ID = '80000000-0000-0000-0000-000000000099';
const TECHNICIAN: CurrentUserView = {
  id: TECHNICIAN_ID,
  username: 'tech-servis-1',
  fullName: 'Алексей Морозов',
  roles: ['TECHNICIAN'],
  networkId: null,
  storeId: null,
  contractorId: '60000000-0000-0000-0000-000000000001',
};
const DISPATCHER: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000002',
  username: 'dispatcher',
  fullName: 'Ирина Смирнова',
  roles: ['DISPATCHER'],
  networkId: null,
  storeId: null,
  contractorId: null,
};

// Активный визит — фикстура чек-ина W4-1 (IN_PROGRESS); JSON-импорт приходит без
// контракта (status: string) — приводим к VisitView, чтобы спреды типизировались.
const visitInProgress = visitInProgressJson as unknown as VisitView;
const VISIT_ID = visitInProgress.id;

// Шаблон ППР (как в сиде WO-3, другими id).
const TEMPLATE: ChecklistTemplateItem[] = [
  { id: 'visual', label: 'Внешний осмотр' },
  { id: 'temp_check', label: 'Контроль температуры' },
];

/** Базовый наряд техника в IN_PROGRESS — дополняется тестом. */
function orderWith(overrides: Partial<WorkOrderView>): WorkOrderView {
  return {
    id: 'a0000000-0000-0000-0000-000000000001',
    number: 'WO-2026-000001',
    networkId: '10000000-0000-0000-0000-000000000001',
    storeId: '30000000-0000-0000-0000-000000000001',
    storeName: 'Альфа Ритейл — Химки',
    origin: 'INCIDENT',
    title: 'Ремонт морозильного ларя — ALFA-001 (Химки)',
    priority: 'HIGH',
    status: 'IN_PROGRESS',
    createdAt: '2026-11-17T10:00:00Z',
    technicianId: TECHNICIAN_ID,
    checklistTemplate: [],
    visits: [visitInProgress],
    parts: [],
    ...overrides,
  };
}

const PHOTO_201: StubResponse = {
  ok: true,
  data: {
    id: 'f7437c9b-b28a-4f67-bc02-42eb81b347fa',
    kind: 'PHOTO_BEFORE',
    contentType: 'image/png',
    sizeBytes: 4,
    uploadedAt: '2026-11-17T16:37:03Z',
    downloadUrl: `/api/attachments/f7437c9b-b28a-4f67-bc02-42eb81b347fa`,
  },
};
const CHECKLIST_200: StubResponse = { ok: true, data: { ...visitInProgress } };
const PART_201: StubResponse = { ok: true, data: part201 };
const DELETE_204: StubResponse = { ok: true, data: undefined };
const PROBLEM_413: StubResponse = {
  ok: false,
  status: 413,
  body: { title: 'Payload Too Large', status: 413, detail: 'Файл больше лимита 25 МБ' },
};
const PROBLEM_409: StubResponse = {
  ok: false,
  status: 409,
  body: { title: 'Conflict', status: 409, detail: 'Наряд уже сдан — изменение запрещено' },
};

const seen: RecordedRequest[] = [];

/** Маршруты исполнителя: фото/чек-лист/запчасти активного визита + удаление части. */
function installRoutes(overrides: { photos?: StubResponse[]; deletePart?: StubResponse[] } = {}): void {
  const routes: PageRoute[] = [
    { method: 'post', url: `/api/visits/${VISIT_ID}/photos`, responses: overrides.photos ?? [PHOTO_201] },
    { method: 'put', url: `/api/visits/${VISIT_ID}/checklist`, responses: [CHECKLIST_200] },
    { method: 'post', url: `/api/visits/${VISIT_ID}/parts`, responses: [PART_201] },
    { method: 'delete', url: '/api/parts/*', responses: overrides.deletePart ?? [DELETE_204] },
  ];
  installPageAdapter(routes, seen);
}

function authValue(user: CurrentUserView): AuthContextValue {
  return {
    status: 'authenticated',
    user,
    login: () => Promise.resolve(),
    logout: () => undefined,
  };
}

function renderPanel(
  order: WorkOrderView,
  onUpdated: () => void = () => undefined,
  user: CurrentUserView = TECHNICIAN,
): void {
  render(
    <AuthContext.Provider value={authValue(user)}>
      <VisitExecutionPanel order={order} onUpdated={onUpdated} />
    </AuthContext.Provider>,
  );
}

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i;

/** Файл для input[type=file] (JSdom: подстановка в files события change). */
function pngFile(name: string): File {
  return new File([new Uint8Array([137, 80, 78, 71])], name, { type: 'image/png' });
}

/** Выбранный ответ строки чек-листа. В тестовой сборке rc-util (useId) отдаёт всем Segmented
 *  одно имя radio — «test-id», — jsdom считает их одной группой, и `.checked` остаётся только
 *  у последней отмеченной строки (в production имя уникально). Состояние читаем по классу пункта. */
function selectedAnswer(row: HTMLElement): string | null {
  return row.querySelector('.ant-segmented-item-selected')?.textContent ?? null;
}

/** Загрузка фото через скрытый input AntD Upload (мобильная камера = capture). */
function dropFile(uploadTestId: string, file: File): void {
  const input = document.querySelector(`[data-testid="${uploadTestId}"] input[type="file"]`);
  expect(input).not.toBeNull();
  expect(input).toHaveAttribute('accept', 'image/*');
  expect(input).toHaveAttribute('capture', 'environment');
  fireEvent.change(input as Element, { target: { files: [file] } });
}

beforeEach(() => {
  seen.length = 0;
  vi.mocked(notification.error).mockClear();
  vi.mocked(antdMessage.success).mockClear();
});

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('VisitExecutionPanel: гейтинг видимости', () => {
  it('видна технику на своём наряде с активным визитом IN_PROGRESS: фото/чек-лист/запчасти', () => {
    installRoutes();
    renderPanel(orderWith({ checklistTemplate: TEMPLATE }));

    expect(screen.getByTestId('visit-execution-panel')).toBeInTheDocument();
    expect(screen.getByText('Выполнение работ')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Фото ДО работ/ })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Фото ПОСЛЕ работ/ })).toBeInTheDocument();
    expect(screen.getByText('Чек-лист')).toBeInTheDocument();
    expect(screen.getByText('Запчасти')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: /Добавить запчасть/ })).toBeInTheDocument();
  });

  it('скрыта для не-техника (диспетчер)', () => {
    installRoutes();
    renderPanel(orderWith({}), () => undefined, DISPATCHER);

    expect(screen.queryByTestId('visit-execution-panel')).not.toBeInTheDocument();
  });

  it('скрыта для чужого наряда (technicianId ≠ user.id)', () => {
    installRoutes();
    renderPanel(orderWith({ technicianId: OTHER_TECH_ID }));

    expect(screen.queryByTestId('visit-execution-panel')).not.toBeInTheDocument();
  });

  it('скрыта после submit: визит COMPLETED — активного IN_PROGRESS нет', () => {
    installRoutes();
    renderPanel(orderWith({ status: 'SUBMITTED', visits: [{ ...visitInProgress, status: 'COMPLETED' }] }));

    expect(screen.queryByTestId('visit-execution-panel')).not.toBeInTheDocument();
  });

  it('активный визит — последний из IN_PROGRESS (в списке после завершённых)', () => {
    installRoutes();
    renderPanel(
      orderWith({
        visits: [{ ...visitInProgress, id: 'e0000000-0000-0000-0000-000000000009', status: 'COMPLETED' }, visitInProgress],
      }),
    );

    // Кнопка фото бьёт в URL именно активного (последнего IN_PROGRESS) визита.
    expect(screen.getByTestId('visit-execution-panel')).toBeInTheDocument();
    dropFile('upload-photo-before', pngFile('photo-before.png'));
    return waitFor(() => {
      expect(callsTo(seen, `/api/visits/${VISIT_ID}/photos`)).toHaveLength(1);
    });
  });
});

describe('VisitExecutionPanel: чек-лист по шаблону (ППР)', () => {
  it('предзаполнение из visit.checklistResult: сохранённый ответ и комментарий', () => {
    installRoutes();
    renderPanel(
      orderWith({
        checklistTemplate: TEMPLATE,
        visits: [
          {
            ...visitInProgress,
            checklistResult: [{ id: 'visual', answer: 'OK', comment: 'внешних повреждений нет' }],
          },
        ],
      }),
    );

    const answeredRow = screen.getByTestId('checklist-item-visual');
    expect(within(answeredRow).getByText('Внешний осмотр')).toBeInTheDocument();
    expect(within(answeredRow).getByRole('radio', { name: 'OK' })).toBeChecked();
    expect(within(answeredRow).getByPlaceholderText('Комментарий (опционально)')).toHaveValue(
      'внешних повреждений нет',
    );

    const openRow = screen.getByTestId('checklist-item-temp_check');
    expect(within(openRow).getByText('Контроль температуры')).toBeInTheDocument();
    expect(within(openRow).getByRole('radio', { name: 'OK' })).not.toBeChecked();
    expect(within(openRow).getByRole('radio', { name: 'FAIL' })).not.toBeChecked();
    expect(within(openRow).getByRole('radio', { name: 'N/A' })).not.toBeChecked();
  });

  it('кнопка «Сохранить чек-лист» заблокирована, пока не все пункты шаблона отвечены', () => {
    installRoutes();
    renderPanel(
      orderWith({
        checklistTemplate: TEMPLATE,
        visits: [
          {
            ...visitInProgress,
            checklistResult: [{ id: 'visual', answer: 'OK' }],
          },
        ],
      }),
    );

    expect(screen.getByRole('button', { name: 'Сохранить чек-лист' })).toBeDisabled();

    fireEvent.click(within(screen.getByTestId('checklist-item-temp_check')).getByRole('radio', { name: 'FAIL' }));
    expect(screen.getByRole('button', { name: 'Сохранить чек-лист' })).toBeEnabled();
  });

  it('сохранение: PUT payload 1:1 контракту (id/answer/comment без null), после 200 — перечитывание', async () => {
    installRoutes();
    const onUpdated = vi.fn();
    renderPanel(
      orderWith({
        checklistTemplate: TEMPLATE,
        visits: [
          {
            ...visitInProgress,
            checklistResult: [{ id: 'visual', answer: 'OK', comment: 'внешних повреждений нет' }],
          },
        ],
      }),
      onUpdated,
    );

    fireEvent.click(within(screen.getByTestId('checklist-item-temp_check')).getByRole('radio', { name: 'FAIL' }));
    fireEvent.click(screen.getByRole('button', { name: 'Сохранить чек-лист' }));

    await waitFor(() => {
      expect(callsTo(seen, `/api/visits/${VISIT_ID}/checklist`)).toHaveLength(1);
    });
    const call = callsTo(seen, `/api/visits/${VISIT_ID}/checklist`)[0];
    expect(call.method).toBe('put');
    expect(call.url).toBe(`/api/visits/${VISIT_ID}/checklist`);
    // axios передаёт в адаптер уже сериализованное тело (JSON-строка) — парсим.
    expect(JSON.parse(call.data as string)).toEqual({
      items: [
        { id: 'visual', answer: 'OK', comment: 'внешних повреждений нет' },
        { id: 'temp_check', answer: 'FAIL' },
      ],
    });
    await waitFor(() => expect(onUpdated).toHaveBeenCalledTimes(1));
  });
});

describe('VisitExecutionPanel: свободный чек-лист (инцидент, без шаблона)', () => {
  it('без пунктов сохранение заблокировано; «Добавить пункт» создаёт строку с текстом и ответом', () => {
    installRoutes();
    renderPanel(orderWith({ checklistTemplate: [] }));

    expect(screen.queryByTestId(/^checklist-item-/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Сохранить чек-лист' })).toBeDisabled();

    fireEvent.click(screen.getByRole('button', { name: /Добавить пункт/ }));

    const row = screen.getByTestId('checklist-item-0');
    expect(within(row).getByPlaceholderText('Текст пункта')).toBeInTheDocument();
    // строка без ответа — сохранение по-прежнему заблокировано
    expect(screen.getByRole('button', { name: 'Сохранить чек-лист' })).toBeDisabled();
  });

  it('два пункта с ответами → PUT: {label, answer, comment} без id, payload 1:1 контракту', async () => {
    installRoutes();
    const onUpdated = vi.fn();
    renderPanel(orderWith({ checklistTemplate: null }), onUpdated);

    fireEvent.click(screen.getByRole('button', { name: /Добавить пункт/ }));
    fireEvent.click(screen.getByRole('button', { name: /Добавить пункт/ }));

    expect(screen.getAllByTestId(/^checklist-item-/)).toHaveLength(2);
    // свободный пункт идентифицируется позицией — отдельного id у него нет (#183)
    expect(screen.getByTestId('checklist-item-0')).toBeInTheDocument();
    expect(screen.getByTestId('checklist-item-1')).toBeInTheDocument();

    fireEvent.change(within(screen.getByTestId('checklist-item-0')).getByPlaceholderText('Текст пункта'), {
      target: { value: '  Замена фильтра  ' },
    });
    fireEvent.click(within(screen.getByTestId('checklist-item-0')).getByRole('radio', { name: 'OK' }));
    fireEvent.change(
      within(screen.getByTestId('checklist-item-0')).getByPlaceholderText('Комментарий (опционально)'),
      { target: { value: 'норм' } },
    );
    fireEvent.change(within(screen.getByTestId('checklist-item-1')).getByPlaceholderText('Текст пункта'), {
      target: { value: 'Осмотр установки' },
    });
    fireEvent.click(within(screen.getByTestId('checklist-item-1')).getByRole('radio', { name: 'FAIL' }));

    fireEvent.click(screen.getByRole('button', { name: 'Сохранить чек-лист' }));

    await waitFor(() => {
      expect(callsTo(seen, `/api/visits/${VISIT_ID}/checklist`)).toHaveLength(1);
    });
    const call = callsTo(seen, `/api/visits/${VISIT_ID}/checklist`)[0];
    expect(call.method).toBe('put');
    expect(call.url).toBe(`/api/visits/${VISIT_ID}/checklist`);
    // axios передаёт в адаптер уже сериализованное тело (JSON-строка) — парсим; текст — как
    // комментарий, обрезан по краям.
    expect(JSON.parse(call.data as string)).toEqual({
      items: [
        { label: 'Замена фильтра', answer: 'OK', comment: 'норм' },
        { label: 'Осмотр установки', answer: 'FAIL' },
      ],
    });
    await waitFor(() => expect(onUpdated).toHaveBeenCalledTimes(1));
  });

  // #183: до контракта label текст свободного пункта жил только в форме — после перечитывания
  // карточки (фото, запчасть) техник видел в поле сырой UUID.
  it('предзаполнение из visit.checklistResult: после перечитывания карточки тексты пунктов на месте', () => {
    installRoutes();
    renderPanel(
      orderWith({
        checklistTemplate: [],
        visits: [
          {
            ...visitInProgress,
            checklistResult: [
              { label: 'Замена фильтра', answer: 'OK', comment: 'норм' },
              { label: 'Осмотр установки', answer: 'FAIL' },
            ],
          },
        ],
      }),
    );

    const first = screen.getByTestId('checklist-item-0');
    expect(within(first).getByPlaceholderText('Текст пункта')).toHaveValue('Замена фильтра');
    expect(selectedAnswer(first)).toBe('OK');
    expect(within(first).getByPlaceholderText('Комментарий (опционально)')).toHaveValue('норм');
    const second = screen.getByTestId('checklist-item-1');
    expect(within(second).getByPlaceholderText('Текст пункта')).toHaveValue('Осмотр установки');
    expect(selectedAnswer(second)).toBe('FAIL');
  });

  it('текст пункта ограничен 200 символами — предел контракта недостижим из UI', () => {
    installRoutes();
    renderPanel(orderWith({ checklistTemplate: [] }));

    fireEvent.click(screen.getByRole('button', { name: /Добавить пункт/ }));

    expect(within(screen.getByTestId('checklist-item-0')).getByPlaceholderText('Текст пункта')).toHaveAttribute(
      'maxlength',
      '200',
    );
  });

  it('«Удалить пункт» убирает строку; после удаления единственного пункта сохранение снова заблокировано', () => {
    installRoutes();
    renderPanel(orderWith({ checklistTemplate: [] }));

    fireEvent.click(screen.getByRole('button', { name: /Добавить пункт/ }));
    expect(screen.getAllByTestId(/^checklist-item-/)).toHaveLength(1);

    fireEvent.click(within(screen.getByTestId('checklist-item-0')).getByRole('button', { name: 'Удалить пункт' }));

    expect(screen.queryByTestId(/^checklist-item-/)).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Сохранить чек-лист' })).toBeDisabled();
  });

  it('удаление пункта посередине не путает тексты в остальных строках', () => {
    installRoutes();
    renderPanel(orderWith({ checklistTemplate: [] }));

    const addRowWithText = (text: string, answer: string): void => {
      fireEvent.click(screen.getByRole('button', { name: /Добавить пункт/ }));
      const rows = screen.getAllByTestId(/^checklist-item-/);
      fireEvent.change(within(rows[rows.length - 1]).getByPlaceholderText('Текст пункта'), {
        target: { value: text },
      });
      fireEvent.click(within(rows[rows.length - 1]).getByRole('radio', { name: answer }));
    };
    addRowWithText('Первый', 'OK');
    addRowWithText('Второй', 'FAIL');
    addRowWithText('Третий', 'N/A');

    fireEvent.click(within(screen.getByTestId('checklist-item-1')).getByRole('button', { name: 'Удалить пункт' }));

    const texts = screen
      .getAllByPlaceholderText('Текст пункта')
      .map((input) => (input as HTMLInputElement).value);
    expect(texts).toEqual(['Первый', 'Третий']);
    // ответы сдвинувшихся строк не перепутались вместе с текстами
    expect(screen.getAllByTestId(/^checklist-item-/).map(selectedAnswer)).toEqual(['OK', 'N/A']);
  });

  it('пункты без текста или без ответа блокируют сохранение (answer без null)', () => {
    installRoutes();
    renderPanel(orderWith({ checklistTemplate: [] }));

    fireEvent.click(screen.getByRole('button', { name: /Добавить пункт/ }));
    const row = screen.getByTestId('checklist-item-0');

    // ответ есть, текста нет
    fireEvent.click(within(row).getByRole('radio', { name: 'OK' }));
    expect(screen.getByRole('button', { name: 'Сохранить чек-лист' })).toBeDisabled();

    // текст появился, ответ убран — тоже блокировка
    fireEvent.change(within(row).getByPlaceholderText('Текст пункта'), { target: { value: 'Проверка' } });
    expect(screen.getByRole('button', { name: 'Сохранить чек-лист' })).toBeEnabled();

    // только пробелы — текста по-прежнему нет
    fireEvent.change(within(row).getByPlaceholderText('Текст пункта'), { target: { value: '   ' } });
    expect(screen.getByRole('button', { name: 'Сохранить чек-лист' })).toBeDisabled();
  });
});

describe('VisitExecutionPanel: фото ДО/ПОСЛЕ', () => {
  it('beforeUpload → POST multipart: kind, clientOperationId (UUID), file; после 201 — перечитывание', async () => {
    installRoutes();
    const onUpdated = vi.fn();
    renderPanel(orderWith({}), onUpdated);

    const file = pngFile('photo-before.png');
    dropFile('upload-photo-before', file);

    await waitFor(() => {
      expect(callsTo(seen, `/api/visits/${VISIT_ID}/photos`)).toHaveLength(1);
    });
    const call = callsTo(seen, `/api/visits/${VISIT_ID}/photos`)[0];
    expect(call.method).toBe('post');
    const form = call.data as FormData;
    expect(form).toBeInstanceOf(FormData);
    expect(form.get('kind')).toBe('PHOTO_BEFORE');
    expect(String(form.get('clientOperationId'))).toMatch(UUID_RE);
    expect(form.get('file')).toBeInstanceOf(File);
    await waitFor(() => expect(onUpdated).toHaveBeenCalledTimes(1));
  });

  it('фото ПОСЛЕ уходит с kind=PHOTO_AFTER в тот же визит', async () => {
    installRoutes();
    renderPanel(orderWith({}));

    dropFile('upload-photo-after', pngFile('photo-after.png'));

    await waitFor(() => {
      expect(callsTo(seen, `/api/visits/${VISIT_ID}/photos`)).toHaveLength(1);
    });
    const form = callsTo(seen, `/api/visits/${VISIT_ID}/photos`)[0].data as FormData;
    expect(form.get('kind')).toBe('PHOTO_AFTER');
  });

  // #179: третья кнопка — фото-доказательство по пункту чек-листа (CHECKLIST_PHOTO)
  it('фото чек-листа уходит с kind=CHECKLIST_PHOTO в тот же визит', async () => {
    installRoutes();
    const onUpdated = vi.fn();
    renderPanel(orderWith({}), onUpdated);

    expect(screen.getByRole('button', { name: /Фото чек-листа/ })).toBeInTheDocument();
    dropFile('upload-checklist-photo', pngFile('checklist.png'));

    await waitFor(() => {
      expect(callsTo(seen, `/api/visits/${VISIT_ID}/photos`)).toHaveLength(1);
    });
    const form = callsTo(seen, `/api/visits/${VISIT_ID}/photos`)[0].data as FormData;
    expect(form.get('kind')).toBe('CHECKLIST_PHOTO');
    expect(String(form.get('clientOperationId'))).toMatch(UUID_RE);
    expect(form.get('file')).toBeInstanceOf(File);
    await waitFor(() => expect(onUpdated).toHaveBeenCalledTimes(1));
  });

  it('повторная загрузка — новый clientOperationId на попытку', async () => {
    installRoutes();
    renderPanel(orderWith({}));

    dropFile('upload-photo-before', pngFile('photo-1.png'));
    await waitFor(() => expect(callsTo(seen, `/api/visits/${VISIT_ID}/photos`)).toHaveLength(1));
    dropFile('upload-photo-before', pngFile('photo-2.png'));
    await waitFor(() => expect(callsTo(seen, `/api/visits/${VISIT_ID}/photos`)).toHaveLength(2));

    const forms = callsTo(seen, `/api/visits/${VISIT_ID}/photos`).map((call) => call.data as FormData);
    const first = String(forms[0].get('clientOperationId'));
    const second = String(forms[1].get('clientOperationId'));
    expect(first).toMatch(UUID_RE);
    expect(second).toMatch(UUID_RE);
    expect(first).not.toBe(second);
  });

  it('413 → тост showProblem, перечитывания нет', async () => {
    installRoutes({ photos: [PROBLEM_413] });
    const onUpdated = vi.fn();
    renderPanel(orderWith({}), onUpdated);

    dropFile('upload-photo-before', pngFile('photo-big.png'));

    await waitFor(() => {
      expect(vi.mocked(notification.error).mock.calls.length).toBeGreaterThan(0);
    });
    const calledWith413 = vi.mocked(notification.error).mock.calls.some(([arg]) => {
      const options = arg as { message?: unknown };
      return String(options.message).includes('413');
    });
    expect(calledWith413).toBe(true);
    expect(onUpdated).not.toHaveBeenCalled();
  });
});

describe('VisitExecutionPanel: запчасти', () => {
  const OWN_PART = { ...part201, id: '0ba9a6a3-a807-44db-98e1-1f107a0c6732', recordedBy: TECHNICIAN_ID };
  const FOREIGN_PART = {
    ...part201,
    id: '1ba9a6a3-a807-44db-98e1-1f107a0c6999',
    name: 'Манометр',
    recordedBy: OTHER_TECH_ID,
  };

  it('компактный список частей наряда; удаление доступно только у своей записи', () => {
    installRoutes();
    renderPanel(orderWith({ parts: [OWN_PART, FOREIGN_PART] }));

    expect(screen.getByText('Фильтр-осушитель 12 мм')).toBeInTheDocument();
    expect(screen.getByText('Манометр')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: `Удалить запчасть ${OWN_PART.name}` })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: `Удалить запчасть ${FOREIGN_PART.name}` })).not.toBeInTheDocument();
  });

  // #271: без scroll.x таблица запчастей шире контента (359px на 390-экране) —
  // распирает страницу; фикс = внутренний скролл таблицы (как у «Мои наряды»).
  it('таблица запчастей со scroll.x — свой скролл, страница не шире экрана (#271)', () => {
    installRoutes();
    renderPanel(orderWith({ parts: [OWN_PART] }));

    const table = document.querySelector(
      '[data-testid="visit-execution-panel"] .ant-table table',
    ) as HTMLElement | null;
    expect(table).not.toBeNull();
    expect(table).toHaveStyle({ width: '520px' });
  });

  it('удаление своей записи через Popconfirm → DELETE /api/parts/{id}, после 204 — перечитывание', async () => {
    installRoutes();
    const onUpdated = vi.fn();
    renderPanel(orderWith({ parts: [OWN_PART] }), onUpdated);

    fireEvent.click(screen.getByRole('button', { name: `Удалить запчасть ${OWN_PART.name}` }));
    fireEvent.click(await screen.findByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      const calls = seen.filter((request) => (request.url ?? '').startsWith(`/api/parts/${OWN_PART.id}`));
      expect(calls).toHaveLength(1);
      expect(calls[0].method).toBe('delete');
    });
    await waitFor(() => expect(onUpdated).toHaveBeenCalledTimes(1));
  });

  it('удаление после submit (данные устарели) — 409 → тост showProblem, перечитывания нет', async () => {
    installRoutes({ deletePart: [PROBLEM_409] });
    const onUpdated = vi.fn();
    renderPanel(orderWith({ parts: [OWN_PART] }), onUpdated);

    fireEvent.click(screen.getByRole('button', { name: `Удалить запчасть ${OWN_PART.name}` }));
    fireEvent.click(await screen.findByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(vi.mocked(notification.error).mock.calls.length).toBeGreaterThan(0);
    });
    expect(onUpdated).not.toHaveBeenCalled();
  });

  it('модал «Добавить запчасть»: пустая форма не отправляется (валидация name и quantity)', async () => {
    installRoutes();
    renderPanel(orderWith({ parts: [] }));

    fireEvent.click(screen.getByRole('button', { name: /Добавить запчасть/ }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Добавить' }));

    expect(await within(dialog).findByText('Укажите наименование запчасти')).toBeInTheDocument();
    expect(await within(dialog).findByText('Укажите количество (больше нуля)')).toBeInTheDocument();
    expect(callsTo(seen, `/api/visits/${VISIT_ID}/parts`)).toHaveLength(0);
  });

  it('модал: quantity ≤ 0 не проходит валидацию', async () => {
    installRoutes();
    renderPanel(orderWith({ parts: [] }));

    fireEvent.click(screen.getByRole('button', { name: /Добавить запчасть/ }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Наименование'), { target: { value: 'Хомут' } });
    fireEvent.change(within(dialog).getByLabelText('Количество'), { target: { value: '0' } });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Добавить' }));

    expect(await within(dialog).findByText('Укажите количество (больше нуля)')).toBeInTheDocument();
    expect(callsTo(seen, `/api/visits/${VISIT_ID}/parts`)).toHaveLength(0);
  });

  it('заполненная форма → POST /api/visits/{visitId}/parts payload 1:1 (unit default «шт»), перечитывание', async () => {
    installRoutes();
    const onUpdated = vi.fn();
    renderPanel(orderWith({ parts: [] }), onUpdated);

    fireEvent.click(screen.getByRole('button', { name: /Добавить запчасть/ }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Наименование'), { target: { value: 'Фильтр-осушитель 14 мм' } });
    fireEvent.change(within(dialog).getByLabelText('Код запчасти'), { target: { value: 'FD-14' } });
    fireEvent.change(within(dialog).getByLabelText('Количество'), { target: { value: '2' } });
    fireEvent.change(within(dialog).getByLabelText('Цена за единицу'), { target: { value: '3400' } });
    fireEvent.change(within(dialog).getByLabelText('Комментарий'), { target: { value: 'замена при дозаправке' } });
    // unit не трогаем — default «шт» из initialValues
    fireEvent.click(within(dialog).getByRole('button', { name: 'Добавить' }));

    await waitFor(() => {
      expect(callsTo(seen, `/api/visits/${VISIT_ID}/parts`)).toHaveLength(1);
    });
    const call = callsTo(seen, `/api/visits/${VISIT_ID}/parts`)[0];
    expect(call.method).toBe('post');
    expect(call.url).toBe(`/api/visits/${VISIT_ID}/parts`);
    expect(JSON.parse(call.data as string)).toEqual({
      name: 'Фильтр-осушитель 14 мм',
      partCode: 'FD-14',
      quantity: 2,
      unit: 'шт',
      unitPrice: 3400,
      comment: 'замена при дозаправке',
    });
    await waitFor(() => expect(onUpdated).toHaveBeenCalledTimes(1));
  });
});

// Юнит-тесты карточки наряда (issue W2-3): рендер всех секций по живым фикстурам
// W2-1 (WO-3 SUBMITTED — визит/чек-лист/запчасть, WO-4 ACCEPTED — приёмка/акт),
// BREACHED-таймеры, миним-наряд (пустые секции как у сида WO-1), 404-ветка и
// ошибка загрузки → «Повторить». Сеть не используется — адаптер axios маршрутизирует
// по URL (карточка — по очереди ответов, справочники/оборудование — конверты).
import { cleanup, fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { notification } from 'antd';
import { MemoryRouter, Route, Routes, useLocation } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { AxiosResponse, InternalAxiosRequestConfig } from 'axios';
import { AxiosError } from 'axios';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import type { CurrentUserView, SlaTimerView, VisitView, WorkOrderView } from '../api';
import { AuthContext, type AuthContextValue } from '../app/authContext';
import { WorkOrderDetailsPage } from './WorkOrderDetailsPage';
import wo3 from '../api/fixtures/work-order-200-details.json';
import wo4 from '../api/fixtures/work-order-200-accepted.json';
import problem404 from '../api/fixtures/work-order-404.json';
import visitInProgress from '../api/fixtures/visit-checkin-201.json';
import actConfirm200 from '../api/fixtures/act-confirm-200.json';

// showProblem зовёт статический notification.error — рендер тостов в тестах не нужен.
vi.spyOn(notification, 'error').mockImplementation(() => undefined);

type DetailsResponse =
  | { ok: true; data: unknown }
  | { ok: false; status: number; body: unknown };

// Справочники/оборудование — минимальные ответы для секций карточки.
const NETWORKS_PAGE = {
  content: [
    { id: '10000000-0000-0000-0000-000000000001', code: 'ALFA', name: 'Альфа Ритейл', status: 'ACTIVE', createdAt: '2026-11-01T00:00:00Z' },
  ],
  page: 0,
  size: 200,
  totalElements: 1,
  totalPages: 1,
};
const CONTRACTORS_PAGE = {
  content: [{ id: 'c-1', name: 'ХолодСервис', status: 'ACTIVE' }],
  page: 0,
  size: 200,
  totalElements: 1,
  totalPages: 1,
};
const EQUIPMENT = {
  id: '40000000-0000-0000-0000-000000000005',
  storeId: '30000000-0000-0000-0000-000000000003',
  code: 'ALFA-002-RF-01',
  name: 'Холодильная камера',
  kind: 'REFRIGERATION',
  status: 'ACTIVE',
};

let seen: string[] = [];

/** Ответ POST /api/acts/{id}/confirm для тестов W6-5 (по умолчанию — живая фикстура). */
let actConfirmResponse: DetailsResponse = { ok: true, data: actConfirm200 };

/** Адаптер: справочники и оборудование отвечают всегда, /api/work-orders/{id} —
 *  по очереди ответов (последний повторяется), что даёт сценарий «ошибка → повтор». */
function installAdapter(detailsResponses: DetailsResponse[]): void {
  let detailsCall = 0;
  http.defaults.adapter = (config: InternalAxiosRequestConfig) => {
    seen.push(`${config.method ?? 'get'} ${config.url}`);
    const url = config.url ?? '';
    if (url.startsWith('/api/networks')) {
      return resolveWith(config, NETWORKS_PAGE);
    }
    if (url.startsWith('/api/contractors')) {
      return resolveWith(config, CONTRACTORS_PAGE);
    }
    if (url.startsWith('/api/equipment/')) {
      return resolveWith(config, EQUIPMENT);
    }
    if (url.startsWith('/api/acts/')) {
      if (actConfirmResponse.ok) {
        return resolveWith(config, actConfirmResponse.data);
      }
      return Promise.reject(
        new AxiosError(
          `Request failed with status code ${actConfirmResponse.status}`,
          AxiosError.ERR_BAD_RESPONSE,
          config,
          undefined,
          {
            status: actConfirmResponse.status,
            statusText: '',
            headers: { 'content-type': 'application/problem+json' },
            data: actConfirmResponse.body,
            config,
          } as AxiosResponse,
        ),
      );
    }
    if (url.startsWith('/api/work-orders/')) {
      const response = detailsResponses[Math.min(detailsCall, detailsResponses.length - 1)];
      detailsCall += 1;
      if (response.ok) {
        return resolveWith(config, response.data);
      }
      return Promise.reject(
        new AxiosError(
          `Request failed with status code ${response.status}`,
          AxiosError.ERR_BAD_RESPONSE,
          config,
          undefined,
          {
            status: response.status,
            statusText: '',
            headers: { 'content-type': 'application/problem+json' },
            data: response.body,
            config,
          } as AxiosResponse,
        ),
      );
    }
    return Promise.reject(new AxiosError('unexpected request', AxiosError.ERR_BAD_REQUEST, config));
  };
}

function resolveWith(
  config: InternalAxiosRequestConfig | undefined,
  data: unknown,
): Promise<AxiosResponse> {
  return Promise.resolve({ status: 200, statusText: '', headers: {}, data, config } as AxiosResponse);
}

/** WO-3 фикстура с подменой: breached-таймеры с breachedAt (красная ветка SLA-панели). */
function withBreachedTimers(order: WorkOrderView): WorkOrderView {
  const breached: SlaTimerView[] = (order.slaTimers ?? []).map((timer) => ({
    ...timer,
    status: 'BREACHED',
    breachedAt: '2026-11-10T12:00:00Z',
  }));
  return { ...order, slaTimers: breached };
}

/** Миним-наряд — форма сида WO-1: NEW без исполнителя, без таймеров/визитов/акта. */
const MINIMAL_ORDER: WorkOrderView = {
  id: 'a0000000-0000-0000-0000-000000000001',
  number: 'WO-2026-000001',
  networkId: '10000000-0000-0000-0000-000000000001',
  storeId: '30000000-0000-0000-0000-000000000001',
  storeName: 'Альфа Ритейл — Химки',
  equipmentId: null,
  origin: 'INCIDENT',
  incidentId: '90000000-0000-0000-0000-000000000001',
  title: 'Ремонт морозильного ларя — ALFA-001 (Химки)',
  priority: 'HIGH',
  status: 'NEW',
  createdAt: '2026-11-08T22:45:50Z',
  createdBy: '80000000-0000-0000-0000-000000000002',
  checklistTemplate: [],
  statusHistory: [{ id: 1, fromStatus: null, toStatus: 'NEW', occurredAt: '2026-11-08T22:45:50Z', comment: 'Наряд создан из инцидента' }],
  slaTimers: [],
  visits: [],
  parts: [],
  acceptances: [],
  attachments: [],
};

// Зонд адреса: возврат к списку проверяется по pathname.
let lastPathname = '';
function LocationProbe(): null {
  const { pathname } = useLocation();
  lastPathname = pathname;
  return null;
}

// Пользователь карточки (W4-3): от роли зависит выбор панели действий;
// страница также рендерит VisitExecutionPanel (W4-4), читающую useAuth.
const DISPATCHER_USER: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000002',
  username: 'dispatcher',
  fullName: 'Ирина Смирнова',
  roles: ['DISPATCHER'],
};
const TECHNICIAN_USER: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000015',
  username: 'tech-servis-1',
  fullName: 'Алексей Морозов',
  roles: ['TECHNICIAN'],
};

// W5-5 (issue #209): директор магазина — панель приёмки в карточке; storeId = WO-3
// (ALFA-002, сид-наряд SUBMITTED из фикстуры work-order-200-details).
const DIRECTOR_USER: CurrentUserView = {
  id: '80000000-0000-0000-0000-000000000008',
  username: 'director-alfa-002',
  fullName: 'Директор Альфа-002',
  roles: ['STORE_DIRECTOR'],
  networkId: '10000000-0000-0000-0000-000000000001',
  storeId: '30000000-0000-0000-0000-000000000002',
  contractorId: null,
};

function authValue(user: CurrentUserView): AuthContextValue {
  return {
    status: 'authenticated',
    user,
    login: () => Promise.resolve(),
    logout: () => undefined,
  };
}

function renderPage(
  id = 'a0000000-0000-0000-0000-000000000003',
  user: CurrentUserView = DISPATCHER_USER,
): void {
  render(
    <AuthContext.Provider value={authValue(user)}>
      <MemoryRouter initialEntries={[`/work-orders/${id}`]}>
        {/* Route обязателен: useParams читает id только из совпавшего паттерна. */}
        <Routes>
          <Route path="/work-orders/:id" element={<WorkOrderDetailsPage />} />
        </Routes>
        <LocationProbe />
      </MemoryRouter>
    </AuthContext.Provider>,
  );
}

beforeEach(() => {
  seen = [];
  lastPathname = '';
  actConfirmResponse = { ok: true, data: actConfirm200 };
});

afterEach(() => {
  http.defaults.adapter = undefined;
  clearToken();
});

describe('WorkOrderDetailsPage: рендер секций по фикстурам W2-1', () => {
  it('WO-3: шапка, Descriptions, SLA MET, таймлайн, визит с чек-листом, запчасть; пустые приёмки/акт/вложения', async () => {
    installAdapter([{ ok: true, data: wo3 }]);

    renderPage();

    // Шапка: номер, статус «На приёмке» (SUBMITTED), приоритет «Средний», origin «ППР»
    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(screen.getByText('На приёмке')).toBeInTheDocument();
    expect(screen.getByText('Средний')).toBeInTheDocument();
    expect(screen.getByText('ППР')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Назад к списку' })).toBeInTheDocument();

    // Descriptions: магазин, сеть по справочнику, оборудование дозапрошено, исполнители
    expect(screen.getByText('Альфа Ритейл — Мытищи')).toBeInTheDocument();
    expect(screen.getByText('Альфа Ритейл')).toBeInTheDocument();
    expect(screen.getByText('Холодильная камера (ALFA-002-RF-01)')).toBeInTheDocument();
    expect(screen.getByText('ООО «СервисПро»')).toBeInTheDocument();
    expect(screen.getByText('Алексей Морозов')).toBeInTheDocument();

    // SLA-панель: три таймера MET «Выполнен» + метки вида
    expect(screen.getByText('Реакция')).toBeInTheDocument();
    expect(screen.getByText('Прибытие')).toBeInTheDocument();
    expect(screen.getByText('Решение')).toBeInTheDocument();
    expect(screen.getAllByText('Выполнен')).toHaveLength(3);

    // Таймлайн: комментарии переходов из сида + имена инициаторов (#79: actorUserName, fallback UUID)
    expect(screen.getByText('Принято в работу')).toBeInTheDocument();
    expect(screen.getByText('Чек-ин на объекте')).toBeInTheDocument();
    expect(screen.getByText('Работы выполнены, сдано на приёмку')).toBeInTheDocument();
    expect(screen.getAllByText('Инициатор: Ирина Смирнова').length).toBeGreaterThan(0);
    expect(screen.getAllByText('Инициатор: Алексей Морозов').length).toBeGreaterThan(0);
    expect(screen.queryByText(/Инициатор: 80000000-/)).not.toBeInTheDocument();

    // Визит: гео-бейдж, дистанция, пункты чек-листа подписями шаблона + комментарий
    expect(screen.getByText('Гео OK')).toBeInTheDocument();
    // GPS-чек-ин сида не помечен как ручной (#180)
    expect(screen.queryByText('Координаты введены вручную')).not.toBeInTheDocument();
    expect(screen.getByText('12 м от объекта')).toBeInTheDocument();
    expect(screen.getByText('Чистка конденсатора')).toBeInTheDocument();
    expect(screen.getByText('Контроль температуры')).toBeInTheDocument();
    expect(screen.getByText('Температура камеры -18.2°C')).toBeInTheDocument();

    // Запчасть: таблица с полями сида
    expect(screen.getByText('Фильтр-осушитель 12 мм')).toBeInTheDocument();
    expect(screen.getByText('FD-12')).toBeInTheDocument();

    // #271: таблица запчастей со scroll.x — свой скролл на узком экране,
    // не распирает страницу (фикс 120+80+70+120 + две flex-колонки).
    const partsTable = document.querySelector('.ant-table table') as HTMLElement | null;
    expect(partsTable).not.toBeNull();
    expect(partsTable).toHaveStyle({ width: '700px' });

    // Пустые секции WO-3
    expect(screen.getByText('Приёмок нет')).toBeInTheDocument();
    expect(screen.getByText('Акт ещё не сформирован')).toBeInTheDocument();
    expect(screen.getByText('Вложений нет')).toBeInTheDocument();
  });

  // #183: у инцидентного наряда шаблона нет — подпись свободного пункта читается из label
  // пункта (раньше в истории визита был виден только сгенерированный id).
  it('инцидент без шаблона: чек-лист в истории визита читается текстами пунктов', async () => {
    const order = wo3 as unknown as WorkOrderView;
    installAdapter([
      {
        ok: true,
        data: {
          ...order,
          checklistTemplate: [],
          visits: [
            {
              ...(order.visits ?? [])[0],
              checklistResult: [
                { label: 'Замена фильтра', answer: 'OK' },
                { label: 'Проверка температуры', answer: 'FAIL', comment: '+12°C' },
              ],
            },
          ],
        },
      },
    ]);

    renderPage();

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(screen.getByText('Замена фильтра')).toBeInTheDocument();
    expect(screen.getByText('Проверка температуры')).toBeInTheDocument();
    expect(screen.getByText('+12°C')).toBeInTheDocument();
    expect(screen.queryByText(/Пункт \d/)).not.toBeInTheDocument();
  });

  it('MANUAL-чек-ин помечен в карточке: «Координаты введены вручную» (#180)', async () => {
    const order = wo3 as unknown as WorkOrderView;
    installAdapter([
      {
        ok: true,
        data: {
          ...order,
          visits: [{ ...(order.visits ?? [])[0], coordinateSource: 'MANUAL' }],
        },
      },
    ]);

    renderPage();

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(screen.getByText('Координаты введены вручную')).toBeInTheDocument();
    expect(screen.getByText('Гео OK')).toBeInTheDocument();
  });

  it('BREACHED-таймеры: красные метки «Нарушен» и момент нарушения', async () => {
    installAdapter([{ ok: true, data: withBreachedTimers(wo3 as unknown as WorkOrderView) }]);

    renderPage();

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(await screen.findAllByText('Нарушен')).toHaveLength(3);
    expect(screen.getAllByText('Нарушен в')).toHaveLength(3);
  });

  it('WO-4: приёмка (решение/комментарий) и акт DRAFT с суммой', async () => {
    installAdapter([{ ok: true, data: wo4 }]);

    renderPage('a0000000-0000-0000-0000-000000000004');

    expect(await screen.findByText('WO-2026-000004')).toBeInTheDocument();
    // «Принят» трижды: бейдж статуса ACCEPTED, итог последнего перехода таймлайна,
    // тег решения приёмки
    expect(screen.getAllByText('Принят')).toHaveLength(3);
    expect(screen.getByText('Работы выполнены в полном объёме')).toBeInTheDocument();
    expect(screen.getByText('ACT-2026-000001')).toBeInTheDocument();
    expect(screen.getByText('Черновик — на подтверждении')).toBeInTheDocument();
    expect(screen.getByText('0 RUB')).toBeInTheDocument();
  });

  it('миним-наряд WO-1: пустые исполнители/таймеры/визиты/запчасти, таймлайн из одной записи', async () => {
    installAdapter([{ ok: true, data: MINIMAL_ORDER }]);

    renderPage('a0000000-0000-0000-0000-000000000001');

    expect(await screen.findByText('WO-2026-000001')).toBeInTheDocument();
    // «Новый» дважды: бейдж статуса и итог первого перехода в таймлайне
    expect(screen.getAllByText('Новый')).toHaveLength(2);
    expect(screen.getByText('Высокий')).toBeInTheDocument();
    expect(screen.getByText('Инцидент')).toBeInTheDocument();
    // без исполнителя и оборудования: прочерки в Descriptions
    expect(screen.getAllByText('—').length).toBeGreaterThanOrEqual(4);
    expect(screen.getByText('SLA-таймеры не заведены — дедлайны появятся после назначения исполнителя')).toBeInTheDocument();
    expect(screen.getByText('Визитов нет')).toBeInTheDocument();
    expect(screen.getByText('Запчасти не зафиксированы')).toBeInTheDocument();
    // единственная запись истории «→ Новый»
    expect(screen.getByText('Наряд создан из инцидента')).toBeInTheDocument();
  });
});

describe('WorkOrderDetailsPage: ошибки', () => {
  it('404 → Result «Наряд не найден», возврат к списку', async () => {
    installAdapter([{ ok: false, status: 404, body: problem404 }]);

    renderPage('00000000-0000-0000-0000-00000000dead');

    expect(await screen.findByText('Наряд не найден')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'К списку нарядов' }));
    await waitFor(() => {
      expect(lastPathname).toBe('/dispatcher');
    });
  });

  it('500 → Result «Повторить»; повтор выдаёт новый запрос и рендерит карточку', async () => {
    installAdapter([
      { ok: false, status: 500, body: { title: 'Internal Server Error', status: 500, detail: 'boom' } },
      { ok: true, data: wo3 },
    ]);

    renderPage();

    expect(await screen.findByText('Не удалось загрузить наряд')).toBeInTheDocument();

    fireEvent.click(screen.getByRole('button', { name: 'Повторить' }));

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(seen.filter((url) => url.includes('/api/work-orders/'))).toHaveLength(2);
  });
});

describe('WorkOrderDetailsPage: выбор панели действий по ролям (W4-3)', () => {
  /** Наём наряда: ASSIGNED, назначен текущему технику. */
  const TECH_ORDER: WorkOrderView = {
    ...MINIMAL_ORDER,
    status: 'ASSIGNED',
    technicianId: TECHNICIAN_USER.id,
    technicianName: 'Алексей Морозов',
  };

  it('техник на своём наряде — панель техника видна, панель диспетчера скрыта', async () => {
    installAdapter([{ ok: true, data: TECH_ORDER }]);

    renderPage('a0000000-0000-0000-0000-000000000001', TECHNICIAN_USER);

    expect(await screen.findByText('WO-2026-000001')).toBeInTheDocument();
    expect(screen.getByTestId('technician-actions')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Принять наряд' })).toBeInTheDocument();
    expect(screen.queryByTestId('work-order-actions')).not.toBeInTheDocument();
  });

  it('техник на чужом наряде — обе панели скрыты', async () => {
    installAdapter([{ ok: true, data: { ...TECH_ORDER, technicianId: '80000000-0000-0000-0000-000000000099' } }]);

    renderPage('a0000000-0000-0000-0000-000000000001', TECHNICIAN_USER);

    expect(await screen.findByText('WO-2026-000001')).toBeInTheDocument();
    expect(screen.queryByTestId('technician-actions')).not.toBeInTheDocument();
    expect(screen.queryByTestId('work-order-actions')).not.toBeInTheDocument();
  });

  it('диспетчер — панель диспетчера как раньше (W2-4), панель техника скрыта', async () => {
    installAdapter([{ ok: true, data: MINIMAL_ORDER }]);

    renderPage('a0000000-0000-0000-0000-000000000001');

    expect(await screen.findByText('WO-2026-000001')).toBeInTheDocument();
    expect(screen.getByTestId('work-order-actions')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Назначить' })).toBeInTheDocument();
    expect(screen.queryByTestId('technician-actions')).not.toBeInTheDocument();
  });
});

// W4-4 (#171): интеграция секции «Выполнение работ» в карточку (детальное поведение
// панели — в VisitExecutionPanel.test.tsx). Гейтинг: TECHNICIAN + свой наряд + визит IN_PROGRESS.
describe('WorkOrderDetailsPage: секция «Выполнение работ» (W4-4)', () => {
  const ACTIVE_ORDER: WorkOrderView = {
    ...MINIMAL_ORDER,
    status: 'IN_PROGRESS',
    technicianId: TECHNICIAN_USER.id,
    visits: [visitInProgress as unknown as VisitView],
  };

  it('техник на своём наряде с активным визитом видит «Выполнение работ»', async () => {
    installAdapter([{ ok: true, data: ACTIVE_ORDER }]);

    renderPage(ACTIVE_ORDER.id, TECHNICIAN_USER);

    expect(await screen.findByText('WO-2026-000001')).toBeInTheDocument();
    expect(screen.getByTestId('visit-execution-panel')).toBeInTheDocument();
    expect(screen.getByText('Выполнение работ')).toBeInTheDocument();
  });

  it('диспетчер — секция скрыта, read-only секции карточки не изменились', async () => {
    installAdapter([{ ok: true, data: ACTIVE_ORDER }]);

    renderPage(ACTIVE_ORDER.id);

    expect(await screen.findByText('WO-2026-000001')).toBeInTheDocument();
    expect(screen.queryByTestId('visit-execution-panel')).not.toBeInTheDocument();
    expect(screen.getByText('Гео OK')).toBeInTheDocument();
  });
});


describe('WorkOrderDetailsPage: панель директора (W5-5)', () => {
  it('директор на своём SUBMITTED — панель приёмки видна, панель диспетчера скрыта', async () => {
    installAdapter([{ ok: true, data: wo3 }]);

    renderPage('a0000000-0000-0000-0000-000000000003', DIRECTOR_USER);

    expect(await screen.findByText('Приёмка магазина')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Принять наряд' })).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Отклонить наряд' })).toBeInTheDocument();
    expect(screen.queryByTestId('work-order-actions')).not.toBeInTheDocument();
  });

  it('директор чужого магазина — панель приёмки скрыта (диспетчерской тоже нет)', async () => {
    installAdapter([{ ok: true, data: wo3 }]);

    renderPage('a0000000-0000-0000-0000-000000000003', {
      ...DIRECTOR_USER,
      storeId: '30000000-0000-0000-0000-000000000001',
    });

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(screen.queryByTestId('director-acceptance')).not.toBeInTheDocument();
    expect(screen.queryByTestId('work-order-actions')).not.toBeInTheDocument();
  });

  it('директор на не-SUBMITTED (NEW) — панель приёмки скрыта', async () => {
    installAdapter([{ ok: true, data: MINIMAL_ORDER }]);

    renderPage('a0000000-0000-0000-0000-000000000001', DIRECTOR_USER);

    expect(await screen.findByText('WO-2026-000001')).toBeInTheDocument();
    expect(screen.queryByTestId('director-acceptance')).not.toBeInTheDocument();
  });
});

describe('WorkOrderDetailsPage: панель подрядчика (W6-4)', () => {
  // WO-3 фикстура (SUBMITTED ALFA-002) принадлежит подрядчику СервисПро
  // (contractorId 60000000-…-0001) — подрядчик переопределяет статус в копии.
  const CONTRACTOR_USER: CurrentUserView = {
    id: '80000000-0000-0000-0000-000000000012',
    username: 'cm-servis',
    fullName: 'Николай Прохоров',
    roles: ['CONTRACTOR_MANAGER'],
    contractorId: '60000000-0000-0000-0000-000000000001',
  };

  it('подрядчик на своём REOPENED — панель назначения видна, диспетчерская скрыта', async () => {
    installAdapter([{ ok: true, data: { ...wo3, status: 'REOPENED' } }]);

    renderPage('a0000000-0000-0000-0000-000000000003', CONTRACTOR_USER);

    expect(await screen.findByTestId('contractor-assign')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Назначить техника' })).toBeInTheDocument();
    expect(screen.queryByTestId('work-order-actions')).not.toBeInTheDocument();
    expect(screen.queryByTestId('director-acceptance')).not.toBeInTheDocument();
  });

  it('подрядчик на чужом наряде — панель назначения скрыта (диспетчерской тоже нет)', async () => {
    installAdapter([{ ok: true, data: wo3 }]);

    renderPage('a0000000-0000-0000-0000-000000000003', {
      ...CONTRACTOR_USER,
      contractorId: '60000000-0000-0000-0000-000000000002',
    });

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(screen.queryByTestId('contractor-assign')).not.toBeInTheDocument();
    expect(screen.queryByTestId('work-order-actions')).not.toBeInTheDocument();
  });

  it('подрядчик на не-actionable статусе (SUBMITTED) — панель назначения скрыта', async () => {
    installAdapter([{ ok: true, data: wo3 }]);

    renderPage('a0000000-0000-0000-0000-000000000003', CONTRACTOR_USER);

    expect(await screen.findByText('WO-2026-000003')).toBeInTheDocument();
    expect(screen.queryByTestId('contractor-assign')).not.toBeInTheDocument();
  });
});

describe('WorkOrderDetailsPage: подтверждение акта диспетчером (W6-5)', () => {
  it('диспетчер на ACCEPTED с DRAFT-актом — кнопка «Подтвердить акт» видна; POST confirm {} → карточка перечитана', async () => {
    installAdapter([{ ok: true, data: wo4 }]);

    renderPage('a0000000-0000-0000-0000-000000000004', DISPATCHER_USER);

    expect(await screen.findByText('ACT-2026-000001')).toBeInTheDocument();
    fireEvent.click(screen.getByRole('button', { name: 'Подтвердить акт' }));
    const dialog = await screen.findByRole('dialog');
    expect(within(dialog).getByText(/Подтвердить акт ACT-2026-000001/)).toBeInTheDocument();

    // сумма акта 0 → предзаполнения нет; подтверждение с пустой суммой = {}
    fireEvent.click(within(dialog).getByRole('button', { name: 'Подтвердить' }));

    await waitFor(() => expect(screen.queryByRole('dialog')).not.toBeInTheDocument());
    const confirms = seen.filter((line) => line.startsWith('post /api/acts/'));
    expect(confirms).toHaveLength(1);
    // успех → перечитывание карточки GET'ом (урок W2-4)
    await waitFor(() =>
      expect(seen.filter((line) => line.startsWith('get /api/work-orders/a0000000')).length).toBeGreaterThanOrEqual(2),
    );
  });

  it('директор и техник — кнопки подтверждения нет (операционные роли)', async () => {
    installAdapter([{ ok: true, data: wo4 }]);

    renderPage('a0000000-0000-0000-0000-000000000004', DIRECTOR_USER);
    expect(await screen.findByText('ACT-2026-000001')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Подтвердить акт' })).not.toBeInTheDocument();

    cleanup();
    installAdapter([{ ok: true, data: wo4 }]);
    renderPage('a0000000-0000-0000-0000-000000000004', TECHNICIAN_USER);
    expect(await screen.findByText('ACT-2026-000001')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Подтвердить акт' })).not.toBeInTheDocument();
  });

  it('CONFIRMED акт — кнопки нет (409 бэка из UI недостижим)', async () => {
    installAdapter([
      { ok: true, data: { ...wo4, act: { ...(wo4 as { act: object }).act, status: 'CONFIRMED' } } },
    ]);

    renderPage('a0000000-0000-0000-0000-000000000004', DISPATCHER_USER);

    expect(await screen.findByText('ACT-2026-000001')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Подтвердить акт' })).not.toBeInTheDocument();
  });
});

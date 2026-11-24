// Юнит-тесты панели действий техника (issue #170, шаг W4-3): гейтинг по статусам
// конвейера (ASSIGNED → принять, ACKNOWLEDGED → выехал, EN_ROUTE|REOPENED → чек-ин,
// IN_PROGRESS → сдать), доступ только назначенному технику на своём наряде (чужой —
// панель скрыта), чек-ин через Geolocation API (успех → POST с координатами и
// clientOperationId-UUID; ошибки гео — человекочитаемые тосты БЕЗ запроса), ветка
// 409 submit-gate (detail целиком, модал остаётся открытым). Сеть не используется —
// pageAdapter отвечает по URL. Панель диспетчера/выбор панели по ролям — в тестах
// WorkOrderDetailsPage.
import { fireEvent, render, screen, waitFor, within } from '@testing-library/react';
import '@testing-library/jest-dom/vitest';
import { message as antdMessage, notification } from 'antd';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import type { Mock } from 'vitest';
import { http } from '../api/http';
import { clearToken } from '../api/token';
import type { CurrentUserView, VisitView, WorkOrderStatus, WorkOrderView } from '../api';
import { AuthContext, type AuthContextValue } from '../app/authContext';
import {
  callsTo,
  installPageAdapter,
  type RecordedRequest,
  type StubResponse,
} from '../test/pageAdapter';
import { TechnicianActionsPanel } from './TechnicianActionsPanel';
import visit201 from '../api/fixtures/visit-checkin-201.json';
import problem409Submit from '../api/fixtures/work-order-409-submit-gate.json';
import submittedView from '../api/fixtures/work-order-200-submitted.json';

// showProblem зовёт статический notification.error, действия — message.success —
// рендер тостов в тестах не нужен, проверяется сам факт и текст.
vi.spyOn(notification, 'error').mockImplementation(() => undefined);
vi.spyOn(antdMessage, 'success').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.success,
);
vi.spyOn(antdMessage, 'error').mockImplementation(
  (() => undefined) as unknown as typeof antdMessage.error,
);

const ORDER_ID = 'a0000000-0000-0000-0000-000000000001';
const TECHNICIAN_ID = '80000000-0000-0000-0000-000000000015';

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

/** Миним-наряд, назначенный текущему технику; статус подставляется тестом. */
function ownOrder(status: WorkOrderStatus): WorkOrderView {
  return {
    id: ORDER_ID,
    number: 'WO-2026-000001',
    networkId: '10000000-0000-0000-0000-000000000001',
    storeId: '30000000-0000-0000-0000-000000000001',
    origin: 'INCIDENT',
    title: 'Ремонт морозильного ларя',
    priority: 'HIGH',
    status,
    technicianId: TECHNICIAN_ID,
    technicianName: 'Алексей Морозов',
    createdAt: '2026-11-08T22:45:50Z',
  };
}

const seen: RecordedRequest[] = [];

/** Маршрут POST-действия наряда (очередь ответов, последний повторяется). */
function installActionRoutes(url: string, responses: StubResponse[]): void {
  installPageAdapter([{ method: 'post', url, responses }], seen);
}

const actionCalls = (): RecordedRequest[] => callsTo(seen, '/api/work-orders');

type GeoSuccess = (position: GeolocationPosition) => void;
type GeoError = (error: GeolocationPositionError) => void;

/** Подмена navigator.geolocation (jsdom его не реализует). */
function installGeo(behavior: (success: GeoSuccess, error: GeoError) => void): void {
  Object.defineProperty(navigator, 'geolocation', {
    configurable: true,
    value: { getCurrentPosition: vi.fn(behavior) as unknown as Geolocation['getCurrentPosition'] },
  });
}

const geoMock = (): Mock => (navigator as unknown as { geolocation: { getCurrentPosition: Mock } }).geolocation.getCurrentPosition;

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
  user: CurrentUserView = TECHNICIAN,
  onUpdated: (result: WorkOrderView | VisitView) => void = () => undefined,
): { onUpdated: (result: WorkOrderView | VisitView) => void } {
  render(
    <AuthContext.Provider value={authValue(user)}>
      <TechnicianActionsPanel order={order} onUpdated={onUpdated} />
    </AuthContext.Provider>,
  );
  return { onUpdated };
}

beforeEach(() => {
  seen.length = 0;
});

afterEach(() => {
  Reflect.deleteProperty(navigator, 'geolocation');
  Reflect.deleteProperty(window, 'isSecureContext');
  http.defaults.adapter = undefined;
  clearToken();
});

describe('TechnicianActionsPanel: гейтинг по статусам', () => {
  const cases: Array<[WorkOrderStatus, string | null]> = [
    ['ASSIGNED', 'Принять наряд'],
    ['ACKNOWLEDGED', 'Выехал'],
    ['EN_ROUTE', 'Чек-ин'],
    ['REOPENED', 'Чек-ин'],
    ['IN_PROGRESS', 'Сдать работу'],
    ['NEW', null],
    ['SUBMITTED', null],
    ['ACCEPTED', null],
    ['CLOSED', null],
    ['CANCELLED', null],
  ];
  it.each(cases)('статус %s — кнопка: %j', (status, expected) => {
    renderPanel(ownOrder(status));
    for (const label of ['Принять наряд', 'Выехал', 'Чек-ин', 'Сдать работу']) {
      const buttons = screen.queryAllByRole('button', { name: label });
      if (expected === label) {
        expect(buttons).toHaveLength(1);
      } else {
        expect(buttons).toHaveLength(0);
      }
    }
  });
});

describe('TechnicianActionsPanel: доступ', () => {
  it('чужой наряд (technicianId ≠ user.id) — панель скрыта', () => {
    const { container } = render(
      <AuthContext.Provider value={authValue(TECHNICIAN)}>
        <TechnicianActionsPanel
          order={{ ...ownOrder('ASSIGNED'), technicianId: '80000000-0000-0000-0000-000000000099' }}
          onUpdated={() => undefined}
        />
      </AuthContext.Provider>,
    );
    expect(container.textContent).toBe('');
  });

  it('не-техник (диспетчер) — панель скрыта (выбор панели делает карточка, здесь страховка)', () => {
    const { container } = render(
      <AuthContext.Provider value={authValue(DISPATCHER)}>
        <TechnicianActionsPanel order={ownOrder('ASSIGNED')} onUpdated={() => undefined} />
      </AuthContext.Provider>,
    );
    expect(container.textContent).toBe('');
  });
});

describe('TechnicianActionsPanel: принять / выехал', () => {
  it('ASSIGNED → «Принять наряд»: POST acknowledge, success-тост, onUpdated', async () => {
    installActionRoutes(`/api/work-orders/${ORDER_ID}/acknowledge`, [
      { ok: true, data: ownOrder('ACKNOWLEDGED') },
    ]);
    const { onUpdated } = renderPanel(ownOrder('ASSIGNED'), TECHNICIAN, vi.fn());

    fireEvent.click(screen.getByRole('button', { name: 'Принять наряд' }));

    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    expect(actionCalls()[0].url).toBe(`/api/work-orders/${ORDER_ID}/acknowledge`);
    expect(actionCalls()[0].method).toBe('post');
    expect(vi.mocked(antdMessage.success)).toHaveBeenCalledWith('Наряд принят');
    await waitFor(() => {
      expect(onUpdated).toHaveBeenCalledWith(expect.objectContaining({ status: 'ACKNOWLEDGED' }));
    });
  });

  it('ACKNOWLEDGED → «Выехал»: POST en-route, success-тост, onUpdated', async () => {
    installActionRoutes(`/api/work-orders/${ORDER_ID}/en-route`, [
      { ok: true, data: ownOrder('EN_ROUTE') },
    ]);
    const { onUpdated } = renderPanel(ownOrder('ACKNOWLEDGED'), TECHNICIAN, vi.fn());

    fireEvent.click(screen.getByRole('button', { name: 'Выехал' }));

    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    expect(actionCalls()[0].url).toBe(`/api/work-orders/${ORDER_ID}/en-route`);
    expect(vi.mocked(antdMessage.success)).toHaveBeenCalledWith('Выезд отмечен');
    await waitFor(() => {
      expect(onUpdated).toHaveBeenCalledWith(expect.objectContaining({ status: 'EN_ROUTE' }));
    });
  });

  it('403 на действии — showProblem, кнопка не блокируется навсегда', async () => {
    installActionRoutes(`/api/work-orders/${ORDER_ID}/acknowledge`, [
      { ok: false, status: 403, body: { title: 'Forbidden', status: 403, detail: 'Принять в работу может только назначенный техник' } },
    ]);
    renderPanel(ownOrder('ASSIGNED'));

    fireEvent.click(screen.getByRole('button', { name: 'Принять наряд' }));

    await waitFor(() => {
      expect(vi.mocked(notification.error)).toHaveBeenCalled();
    });
    // Повторный клик возможен — навсегда задизейбленной кнопки нет (pending сброшен).
    // Имя по regex: сходящая спиннер-иконка rc-motion (aria-label «loading») в jsdom
    // не доигрывает анимацию и остаётся в accessible name.
    await waitFor(() => {
      expect(screen.getByRole('button', { name: /Принять наряд/ })).toBeEnabled();
    });
    expect(actionCalls()).toHaveLength(1);
  });
});

describe('TechnicianActionsPanel: чек-ин (гео)', () => {
  const CHECKIN_URL = `/api/work-orders/${ORDER_ID}/check-in`;

  it('гео-успех: POST check-in с координатами, accuracyM и clientOperationId-UUID', async () => {
    installActionRoutes(CHECKIN_URL, [{ ok: true, data: visit201 }]);
    const { onUpdated } = renderPanel(ownOrder('EN_ROUTE'), TECHNICIAN, vi.fn());
    installGeo((success) => {
      success({ coords: { latitude: 55.897045, longitude: 37.429038, accuracy: 5 } } as GeolocationPosition);
    });

    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин' }));

    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    expect(actionCalls()[0].url).toBe(CHECKIN_URL);
    const body = JSON.parse(String(actionCalls()[0].data)) as {
      latitude: number;
      longitude: number;
      source?: string;
      accuracyM?: number;
      clientOperationId?: string;
    };
    expect(body.latitude).toBe(55.897045);
    expect(body.longitude).toBe(37.429038);
    expect(body.accuracyM).toBe(5);
    // #180: GPS-чек-ин честно помечает источник координат
    expect(body.source).toBe('GPS');
    expect(body.clientOperationId).toMatch(
      /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i,
    );
    // опции геолокации: высокая точность и таймаут
    expect(geoMock()).toHaveBeenCalledWith(
      expect.any(Function),
      expect.any(Function),
      expect.objectContaining({ enableHighAccuracy: true, timeout: 10000 }),
    );
    expect(vi.mocked(antdMessage.success)).toHaveBeenCalledWith('Чек-ин выполнен');
    await waitFor(() => {
      expect(onUpdated).toHaveBeenCalledWith(expect.objectContaining({ id: (visit201 as { id: string }).id }));
    });
    // GPS-успех — форма ручного ввода не появляется
    expect(screen.queryByLabelText('Широта')).not.toBeInTheDocument();
  });

  it.each([
    [1, 'Доступ к геолокации запрещён — проверьте настройки браузера'],
    [2, 'Геолокация недоступна'],
    [3, 'Не удалось получить координаты — попробуйте ещё раз'],
  ])('гео-ошибка %i — тост и форма ручного ввода, запрос НЕ отправлен', async (code, expectedText) => {
    renderPanel(ownOrder('EN_ROUTE'));
    installGeo((_, error) => {
      error({ code, message: 'stub' } as GeolocationPositionError);
    });

    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин' }));

    await waitFor(() => {
      expect(vi.mocked(antdMessage.error)).toHaveBeenCalledWith(expectedText);
    });
    expect(actionCalls()).toHaveLength(0);
    // #180: техник не блокируется — предлагается ручной ввод с пометкой источника
    expect(screen.getByLabelText('Широта')).toBeInTheDocument();
    expect(screen.getByLabelText('Долгота')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Чек-ин вручную' })).toBeInTheDocument();
  });

  it('navigator.geolocation отсутствует — тост, форма ручного ввода, запроса нет', () => {
    renderPanel(ownOrder('EN_ROUTE'));

    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин' }));

    expect(vi.mocked(antdMessage.error)).toHaveBeenCalledWith(
      'Геолокация не поддерживается этим браузером или соединением',
    );
    expect(actionCalls()).toHaveLength(0);
    expect(screen.getByLabelText('Широта')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Чек-ин вручную' })).toBeInTheDocument();
  });

  it('ручной ввод: POST {latitude, longitude, source: MANUAL, clientOperationId} БЕЗ accuracyM', async () => {
    installActionRoutes(CHECKIN_URL, [{ ok: true, data: visit201 }]);
    const { onUpdated } = renderPanel(ownOrder('EN_ROUTE'), TECHNICIAN, vi.fn());
    installGeo((_, error) => {
      error({ code: 1, message: 'stub' } as GeolocationPositionError);
    });

    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин' }));
    await waitFor(() => {
      expect(screen.getByLabelText('Широта')).toBeInTheDocument();
    });
    fireEvent.change(screen.getByLabelText('Широта'), { target: { value: '55.9' } });
    fireEvent.change(screen.getByLabelText('Долгота'), { target: { value: '37.6' } });
    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин вручную' }));

    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    const body = JSON.parse(String(actionCalls()[0].data)) as Record<string, unknown>;
    // payload 1:1: координаты + честный источник; accuracyM у ручного ввода отсутствует
    expect(Object.keys(body)).toEqual(
      expect.arrayContaining(['latitude', 'longitude', 'source', 'clientOperationId']),
    );
    expect(body).toEqual({
      latitude: 55.9,
      longitude: 37.6,
      source: 'MANUAL',
      clientOperationId: expect.stringMatching(/^[0-9a-f-]{36}$/i),
    });
    expect(vi.mocked(antdMessage.success)).toHaveBeenCalledWith('Чек-ин выполнен');
    await waitFor(() => {
      expect(onUpdated).toHaveBeenCalledWith(expect.objectContaining({ id: (visit201 as { id: string }).id }));
    });
  });

  it('валидация диапазонов: широта вне [-90; 90] не отправляет запрос', async () => {
    renderPanel(ownOrder('EN_ROUTE'));
    installGeo((_, error) => {
      error({ code: 2, message: 'stub' } as GeolocationPositionError);
    });

    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин' }));
    await waitFor(() => {
      expect(screen.getByLabelText('Широта')).toBeInTheDocument();
    });
    fireEvent.change(screen.getByLabelText('Широта'), { target: { value: '95' } });
    fireEvent.change(screen.getByLabelText('Долгота'), { target: { value: '37.6' } });
    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин вручную' }));

    // AntD-правила перехватывают отправку — запроса нет
    expect(actionCalls()).toHaveLength(0);
  });

  it('небезопасный контекст (isSecureContext=false) — тост «не поддерживается», getCurrentPosition не вызван', () => {
    renderPanel(ownOrder('EN_ROUTE'));
    installGeo(() => undefined);
    Object.defineProperty(window, 'isSecureContext', { configurable: true, value: false });

    fireEvent.click(screen.getByRole('button', { name: 'Чек-ин' }));

    expect(vi.mocked(antdMessage.error)).toHaveBeenCalledWith(
      'Геолокация не поддерживается этим браузером или соединением',
    );
    expect(geoMock()).not.toHaveBeenCalled();
    expect(actionCalls()).toHaveLength(0);
  });
});

describe('TechnicianActionsPanel: сдать работу (submit)', () => {
  const SUBMIT_URL = `/api/work-orders/${ORDER_ID}/submit`;

  it('успех: POST submit с комментарием, success-тост, модал закрыт, onUpdated', async () => {
    installActionRoutes(SUBMIT_URL, [{ ok: true, data: submittedView }]);
    const { onUpdated } = renderPanel(ownOrder('IN_PROGRESS'), TECHNICIAN, vi.fn());

    fireEvent.click(screen.getByRole('button', { name: 'Сдать работу' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.change(within(dialog).getByLabelText('Комментарий (опционально)'), {
      target: { value: 'Заменён компрессор' },
    });
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сдать работу' }));

    await waitFor(() => {
      expect(actionCalls()).toHaveLength(1);
    });
    expect(actionCalls()[0].url).toBe(SUBMIT_URL);
    expect(JSON.parse(String(actionCalls()[0].data))).toEqual({ comment: 'Заменён компрессор' });
    expect(vi.mocked(antdMessage.success)).toHaveBeenCalledWith('Работа сдана на приёмку');
    await waitFor(() => {
      expect(onUpdated).toHaveBeenCalledWith(expect.objectContaining({ status: 'SUBMITTED' }));
    });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('409 submit-gate: detail показан целиком, модал остаётся открытым; повтор — успех', async () => {
    installActionRoutes(SUBMIT_URL, [
      { ok: false, status: 409, body: problem409Submit },
      { ok: true, data: submittedView },
    ]);
    const { onUpdated } = renderPanel(ownOrder('IN_PROGRESS'), TECHNICIAN, vi.fn());

    fireEvent.click(screen.getByRole('button', { name: 'Сдать работу' }));
    const dialog = await screen.findByRole('dialog');
    fireEvent.click(within(dialog).getByRole('button', { name: 'Сдать работу' }));

    // 409 → человекочитаемый перечень недостающего (detail целиком), модал открыт
    await waitFor(() => {
      expect(vi.mocked(notification.error)).toHaveBeenCalled();
    });
    const lastToast = vi.mocked(notification.error).mock.calls.at(-1)?.[0] as {
      description?: string;
    };
    expect(lastToast?.description).toContain('Наряд нельзя сдать');
    expect(lastToast?.description).toContain('Чек-лист не может быть пустым');
    expect(screen.getByRole('dialog')).toBeInTheDocument();

    // повтор после 409 возможен (кнопка не заблокирована навсегда) → успех
    fireEvent.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Сдать работу' }));
    await waitFor(() => {
      expect(actionCalls()).toHaveLength(2);
    });
    expect(JSON.parse(String(actionCalls()[1].data))).toEqual({});
    await waitFor(() => {
      expect(onUpdated).toHaveBeenCalledWith(expect.objectContaining({ status: 'SUBMITTED' }));
    });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
});

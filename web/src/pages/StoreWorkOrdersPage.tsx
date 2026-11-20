// Экран кабинета директора магазина /store «Мой магазин» (issue #207, итерация W5):
// вкладка «Наряды» — список нарядов СВОЕГО магазина — GET /api/work-orders с
// обязательным storeId=user.storeId (useAuth; фронт дублирует скоуп явно, как
// technicianId в W4-2: не полагаться на read-scope бэка). SUBMITTED подсвечен
// «Ждёт приёмки» — actionable-статус директора (панель приёмки — W5-5 в карточке).
// Номер — ссылка в карточку /work-orders/:id (общий роут W2-3). Колонка «Магазин»
// не нужна (список одного магазина). Фильтры status/overdueOnly, серверная
// пагинация 20/50 и URL-sync (включая активную вкладку ?tab=) — механика W4-2:
// F5 (ре-логин по ADR-8) и возврат на вкладку возвращают состояние. «Обновить» +
// refetch-on-focus — механика #83 (троттлинг 5с). Имя оборудования в агрегате
// списка не отдаётся (только equipmentId) — из справочника (одна страница, W2-1).
// Вкладка «Инциденты» (W5-4, issue #208): список инцидентов своего магазина —
// GET /api/incidents с обязательным storeId; имя регистратора из обогащения W5-1
// (registeredByName ?? registeredBy), ссылка на авто-наряд; регистрация через
// IncidentCreateModal с fixedStoreId (чужой магазин из UI недостижим); после
// создания — refetch (тост с номером авто-наряда в модале). Фильтр статуса и
// пагинация инцидентов — в памяти (URL-sync для вкладки инцидентов не заявлен;
// ?tab= по-прежнему в URL — механика W5-3).
import {
  Button,
  Empty,
  Flex,
  Result,
  Select,
  Space,
  Switch,
  Table,
  Tabs,
  Tag,
  Tooltip,
  Typography,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { listEquipment, listIncidents, listWorkOrders } from '../api';
import type {
  EquipmentView,
  IncidentListParams,
  IncidentSource,
  IncidentStatus,
  IncidentView,
  PageEnvelope,
  WorkOrderListParams,
  WorkOrderStatus,
  WorkOrderView,
} from '../api';
import { IncidentCreateModal } from './IncidentCreateModal';
import { useAuth } from '../app/authContext';
import {
  PriorityTag,
  StatusBadge,
  formatDateTime,
  STATUS_BADGES,
  showProblem,
} from '../components';

const DEFAULT_PAGE_SIZE = 20;
const PAGE_SIZE_OPTIONS = [20, 50];
/** Верхний предел size из URL: deep-link с мусором не уходит гигантской страницей на бэк. */
const MAX_PAGE_SIZE = 100;

// Список для валидации URL и опций селекта — порядок = конвейер.
const STATUS_VALUES = [
  'NEW',
  'ASSIGNED',
  'ACKNOWLEDGED',
  'EN_ROUTE',
  'IN_PROGRESS',
  'SUBMITTED',
  'ACCEPTED',
  'CLOSED',
  'REOPENED',
  'CANCELLED',
] as const satisfies readonly WorkOrderStatus[];

const STATUS_OPTIONS = STATUS_VALUES.map((value) => ({ value, label: STATUS_BADGES[value].label }));

/** Вкладки кабинета (URL ?tab=): «Наряды» — W5-3, «Инциденты» — каркас W5-4. */
type StoreTab = 'orders' | 'incidents';

/** Фильтры списка нарядов магазина (подмножество WorkOrderListParams без page/size). */
interface StoreOrderFilters {
  status?: WorkOrderStatus;
  overdueOnly?: boolean;
}

/** Полное состояние вкладки «Наряды» из URL: фильтры + страница (0-based) + размер. */
interface ListViewState {
  filters: StoreOrderFilters;
  page: number;
  size: number;
}

/** Разбор состояния из URL: enums валидируются по контрактным спискам, мусор
 *  в deep-link (неизвестный статус/вкладка, нечисловая страница) молча игнорируется. */
function parseListViewState(params: URLSearchParams): { tab: StoreTab; list: ListViewState } {
  const intIn = (key: string, fallback: number, min: number, max: number): number => {
    const raw = params.get(key);
    if (raw === null || !/^\d+$/.test(raw)) {
      return fallback;
    }
    const value = Number(raw);
    return value >= min && value <= max ? value : fallback;
  };
  const statusRaw = params.get('status');
  const tabRaw = params.get('tab');
  return {
    tab: tabRaw === 'incidents' ? 'incidents' : 'orders',
    list: {
      filters: {
        status:
          statusRaw !== null && (STATUS_VALUES as readonly string[]).includes(statusRaw)
            ? (statusRaw as WorkOrderStatus)
            : undefined,
        overdueOnly: params.get('overdueOnly') === 'true',
      },
      page: intIn('page', 0, 0, Number.MAX_SAFE_INTEGER),
      size: intIn('size', DEFAULT_PAGE_SIZE, 1, MAX_PAGE_SIZE),
    },
  };
}

/** Обратная сборка URL: дефолты (tab=orders, page 0, size 20) и пустые фильтры не пишутся. */
function serializeStoreState(tab: StoreTab, list: ListViewState): URLSearchParams {
  const params = new URLSearchParams();
  if (tab !== 'orders') params.set('tab', tab);
  const { filters, page, size } = list;
  if (filters.status) params.set('status', filters.status);
  if (filters.overdueOnly) params.set('overdueOnly', 'true');
  if (page > 0) params.set('page', String(page));
  if (size !== DEFAULT_PAGE_SIZE) params.set('size', String(size));
  return params;
}

/** Красная метка SLA в колонке «Срок решения» — при нарушении любого из трёх таймеров;
 *  в подсказке — какие именно (reactionBreached/arrivalBreached/resolutionBreached). */
function SlaBreachedMark({ order }: { order: WorkOrderView }) {
  const breached: string[] = [];
  if (order.reactionBreached) breached.push('реакция');
  if (order.arrivalBreached) breached.push('прибытие');
  if (order.resolutionBreached) breached.push('решение');
  if (breached.length === 0) {
    return null;
  }
  return (
    <Tooltip title={`Нарушен SLA (${breached.join(', ')})`}>
      <Tag color="red" style={{ marginInlineEnd: 0 }}>
        SLA
      </Tag>
    </Tooltip>
  );
}

/** Статусы/источники инцидентов для рендера (openapi IncidentStatus/IncidentSource). */
const INCIDENT_STATUS_TAGS: Record<IncidentStatus, { label: string; color: string }> = {
  REGISTERED: { label: 'Зарегистрирован', color: 'blue' },
  IN_PROGRESS: { label: 'В работе', color: 'orange' },
  RESOLVED: { label: 'Решён', color: 'green' },
  CANCELLED: { label: 'Отменён', color: 'default' },
};

const INCIDENT_STATUS_OPTIONS = (
  Object.keys(INCIDENT_STATUS_TAGS) as IncidentStatus[]
).map((value) => ({ value, label: INCIDENT_STATUS_TAGS[value].label }));

const INCIDENT_SOURCE_LABELS: Record<IncidentSource, string> = {
  MANUAL: 'Ручной',
  TELEMETRY: 'Датчик',
  PM: 'ППР',
};

/** Вкладка «Инциденты» (W5-4): список инцидентов магазина + регистрация.
 *  Фильтр статуса и пагинация — в памяти (URL-sync не заявлен планом).
 *  reloadSignal — счётчик смены вкладки в родителе: панели AntD остаются
 *  смонтированными, поэтому при возврате на вкладку данные перезапрашиваются
 *  (без этого список стагнирует до «Обновить»/#83). */
function StoreIncidentsTab({ storeId, reloadSignal }: { storeId: string; reloadSignal: number }) {
  const [pageData, setPageData] = useState<PageEnvelope<IncidentView> | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [statusFilter, setStatusFilter] = useState<IncidentStatus | undefined>(undefined);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(DEFAULT_PAGE_SIZE);
  const [modalOpen, setModalOpen] = useState(false);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setLoadFailed(false);
    const request: IncidentListParams = { storeId, status: statusFilter, page, size };
    listIncidents(request)
      .then((data) => {
        if (!cancelled) {
          setPageData(data);
        }
      })
      .catch((error) => {
        if (cancelled) {
          return;
        }
        setLoadFailed(true);
        showProblem(error);
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [storeId, statusFilter, page, size, reloadKey, reloadSignal]);

  const columns = useMemo<ColumnsType<IncidentView>>(
    () => [
      {
        title: 'Статус',
        dataIndex: 'status',
        key: 'status',
        width: 160,
        render: (status: IncidentStatus) => (
          <Tag color={INCIDENT_STATUS_TAGS[status]?.color ?? 'default'}>
            {INCIDENT_STATUS_TAGS[status]?.label ?? status}
          </Tag>
        ),
      },
      {
        title: 'Приоритет',
        dataIndex: 'priority',
        key: 'priority',
        width: 120,
        render: (priority) => <PriorityTag priority={priority} />,
      },
      {
        title: 'Категория',
        dataIndex: 'category',
        key: 'category',
        width: 200,
        ellipsis: true,
      },
      {
        title: 'Описание',
        dataIndex: 'description',
        key: 'description',
        width: 260,
        ellipsis: true,
      },
      {
        title: 'Источник',
        dataIndex: 'source',
        key: 'source',
        width: 110,
        render: (source: IncidentSource) => INCIDENT_SOURCE_LABELS[source] ?? source,
      },
      {
        title: 'Дата регистрации',
        dataIndex: 'registeredAt',
        key: 'registeredAt',
        width: 180,
        render: (iso: string) => formatDateTime(iso),
      },
      {
        title: 'Кто зарегистрировал',
        key: 'registeredBy',
        width: 200,
        ellipsis: true,
        render: (_, incident) => incident.registeredByName ?? incident.registeredBy ?? '—',
      },
      {
        title: 'Наряд',
        dataIndex: 'workOrderId',
        key: 'workOrderId',
        width: 120,
        render: (workOrderId?: string | null) =>
          workOrderId ? <Link to={`/work-orders/${workOrderId}`}>Открыть</Link> : '—',
      },
    ],
    [],
  );

  return (
    <Flex vertical gap={12}>
      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setModalOpen(true)}>
          Зарегистрировать инцидент
        </Button>
        <Select<IncidentStatus>
          style={{ width: 180 }}
          placeholder="Статус"
          allowClear
          virtual={false}
          options={INCIDENT_STATUS_OPTIONS}
          value={statusFilter}
          onChange={(value?: IncidentStatus) => {
            setStatusFilter(value);
            setPage(0);
          }}
        />
        <Button onClick={() => setReloadKey((k) => k + 1)} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить инциденты"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={() => setReloadKey((k) => k + 1)}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<IncidentView>
          rowKey="id"
          columns={columns}
          dataSource={pageData?.content ?? []}
          loading={loading}
          scroll={{ x: 1100 }}
          pagination={{
            current: page + 1,
            pageSize: size,
            total: pageData?.totalElements ?? 0,
            pageSizeOptions: PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (total) => `Всего инцидентов: ${total}`,
            onChange: (page1, pageSize) => {
              setPage(page1 - 1);
              setSize(pageSize);
            },
          }}
          locale={{ emptyText: <Empty description="Инцидентов нет" /> }}
        />
      )}

      {modalOpen && (
        <IncidentCreateModal
          fixedStoreId={storeId}
          onClose={() => setModalOpen(false)}
          onCreated={() => {
            // Тост с номером авто-наряда — в модале; здесь закрытие + refetch вкладки.
            setModalOpen(false);
            setReloadKey((k) => k + 1);
          }}
        />
      )}
    </Flex>
  );
}

export function StoreWorkOrdersPage() {
  const { user } = useAuth();
  // Обязательный фильтр «наряды моего магазина»: фронт ставит сам (механика W4-2).
  const storeId = user?.storeId;

  const [params, setParams] = useSearchParams();
  // URL — единственный источник состояния экрана: изменение параметров = новый запрос.
  const { tab, list: viewState } = useMemo(() => parseListViewState(params), [params]);

  const [pageData, setPageData] = useState<PageEnvelope<WorkOrderView> | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);

  // Смена вкладки = перезапрос данных вкладки инцидентов: её панель AntD Tabs
  // держит смонтированной всегда, и без сигнала список стагнировал бы до
  // «Обновить»/#83 (наблюдение live-прогона W5-4). Списку нарядов сигнал не нужен —
  // его эффект и так перезапускается сменой tab в зависимостях. Первичный монтаж
  // сигнала не даёт.
  const [incidentsReloadSignal, setIncidentsReloadSignal] = useState(0);
  const prevTabRef = useRef(tab);
  useEffect(() => {
    if (prevTabRef.current !== tab) {
      prevTabRef.current = tab;
      setIncidentsReloadSignal((k) => k + 1);
    }
  }, [tab]);

  // Справочник оборудования для колонки «Оборудование» (id → имя) — один запрос.
  const [equipmentById, setEquipmentById] = useState<Map<string, EquipmentView>>(new Map());

  useEffect(() => {
    let cancelled = false;
    void listEquipment()
      .then((equipmentPage) => {
        if (cancelled) {
          return;
        }
        setEquipmentById(new Map(equipmentPage.content.map((e) => [e.id, e])));
      })
      .catch((error) => {
        if (!cancelled) {
          showProblem(error);
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  // Загрузка списка: состояние берётся из URL, поэтому эффект зависит только от
  // разобранного состояния, ключа повтора после ошибки, вкладки и id магазина.
  useEffect(() => {
    if (!storeId || tab !== 'orders') {
      // За RouteGuard профиля не бывает; страховка: без storeId запрос вернул бы
      // чужой скоуп, поэтому молча не грузим. Вкладка «Инциденты» (W5-4) списка не грузит.
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setLoadFailed(false);
    const { filters, page, size } = viewState;
    const request: WorkOrderListParams = {
      storeId,
      status: filters.status,
      overdueOnly: filters.overdueOnly || undefined,
      page,
      size,
    };
    listWorkOrders(request)
      .then((data) => {
        if (!cancelled) {
          setPageData(data);
        }
      })
      .catch((error) => {
        if (cancelled) {
          return;
        }
        setLoadFailed(true);
        showProblem(error);
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [viewState, reloadKey, storeId, tab]);

  // #83: возврат на вкладку → обновление списка (наряды сдвигаются исполнителями мимо
  // этого экрана). Троттлинг 5с, чтобы серия событий focus не сыпала запросами.
  const lastFocusReloadRef = useRef(0);
  useEffect(() => {
    const onVisibility = () => {
      if (document.visibilityState !== 'visible') {
        return;
      }
      const now = Date.now();
      if (now - lastFocusReloadRef.current < 5000) {
        return;
      }
      lastFocusReloadRef.current = now;
      setReloadKey((k) => k + 1);
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => document.removeEventListener('visibilitychange', onVisibility);
  }, []);

  const setTab = (next: StoreTab) => setParams(serializeStoreState(next, viewState));
  const applyListState = (next: ListViewState) => setParams(serializeStoreState(tab, next));

  /** Любое изменение фильтра сбрасывает на первую страницу (классика серверной пагинации). */
  const setFilters = (patch: Partial<StoreOrderFilters>) =>
    applyListState({ filters: { ...viewState.filters, ...patch }, page: 0, size: viewState.size });

  // Колонки зависят от справочника оборудования (id → имя) — useMemo.
  const columns = useMemo<ColumnsType<WorkOrderView>>(
    () => [
      {
        title: 'Номер',
        dataIndex: 'number',
        key: 'number',
        width: 150,
        render: (number: string, order) => <Link to={`/work-orders/${order.id}`}>{number}</Link>,
      },
      {
        title: 'Статус',
        dataIndex: 'status',
        key: 'status',
        width: 220,
        render: (status: WorkOrderStatus) => (
          <Space size={6} wrap={false}>
            <StatusBadge status={status} />
            {status === 'SUBMITTED' && <Tag color="gold">Ждёт приёмки</Tag>}
          </Space>
        ),
      },
      {
        title: 'Приоритет',
        dataIndex: 'priority',
        key: 'priority',
        width: 120,
        render: (priority) => <PriorityTag priority={priority} />,
      },
      {
        title: 'Оборудование',
        dataIndex: 'equipmentId',
        key: 'equipment',
        width: 220,
        ellipsis: true,
        render: (_, order) => {
          const equipment = order.equipmentId ? equipmentById.get(order.equipmentId) : undefined;
          return equipment ? `${equipment.name} (${equipment.code})` : (order.equipmentId ?? '—');
        },
      },
      {
        title: 'Плановое окно',
        key: 'plannedWindow',
        width: 230,
        render: (_, order) => {
          const window = [order.plannedWindowFrom, order.plannedWindowTo]
            .filter((iso): iso is string => Boolean(iso))
            .map((iso) => formatDateTime(iso));
          return window.length > 0 ? window.join(' – ') : '—';
        },
      },
      {
        title: 'Срок решения',
        dataIndex: 'resolutionDeadline',
        key: 'resolutionDeadline',
        width: 220,
        render: (_, order) => (
          <Space size={4}>
            <span>{formatDateTime(order.resolutionDeadline)}</span>
            <SlaBreachedMark order={order} />
          </Space>
        ),
      },
    ],
    [equipmentById],
  );

  return (
    <Flex vertical gap={16}>
      <Typography.Title level={4} style={{ margin: 0 }}>
        Мой магазин
      </Typography.Title>

      <Tabs
        activeKey={tab}
        onChange={(key) => setTab(key === 'incidents' ? 'incidents' : 'orders')}
        items={[
          {
            key: 'orders',
            label: 'Наряды',
            children: (
              <Flex vertical gap={12}>
                <Flex gap={12} wrap="wrap" align="center">
                  {/* virtual={false}: реальные опции получают role=option (механика W4-2) —
                      доступность и DOM-верификация не ломаются виртуальным a11y-дублем. */}
                  <Select<WorkOrderStatus>
                    style={{ width: 180 }}
                    placeholder="Статус"
                    allowClear
                    virtual={false}
                    options={STATUS_OPTIONS}
                    value={viewState.filters.status}
                    onChange={(value?: WorkOrderStatus) => setFilters({ status: value })}
                  />
                  <Space size={8}>
                    <Switch
                      aria-label="Только просроченные"
                      checked={viewState.filters.overdueOnly === true}
                      onChange={(checked) => setFilters({ overdueOnly: checked })}
                    />
                    <Typography.Text>Только просроченные</Typography.Text>
                  </Space>
                  <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
                  <Button onClick={() => setReloadKey((k) => k + 1)} disabled={loading}>
                    Обновить
                  </Button>
                </Flex>

                {loadFailed ? (
                  <Result
                    status="error"
                    title="Не удалось загрузить наряды"
                    subTitle="Попробуйте повторить запрос."
                    extra={
                      <Button type="primary" onClick={() => setReloadKey((k) => k + 1)}>
                        Повторить
                      </Button>
                    }
                  />
                ) : (
                  <Table<WorkOrderView>
                    rowKey="id"
                    columns={columns}
                    dataSource={pageData?.content ?? []}
                    loading={loading}
                    scroll={{ x: 1000 }}
                    pagination={{
                      current: viewState.page + 1,
                      pageSize: viewState.size,
                      total: pageData?.totalElements ?? 0,
                      pageSizeOptions: PAGE_SIZE_OPTIONS,
                      showSizeChanger: true,
                      showTotal: (total) => `Всего нарядов: ${total}`,
                      onChange: (page1, pageSize) =>
                        applyListState({
                          filters: viewState.filters,
                          page: page1 - 1,
                          size: pageSize,
                        }),
                    }}
                    locale={{ emptyText: <Empty description="Нарядов нет" /> }}
                  />
                )}
              </Flex>
            ),
          },
          {
            key: 'incidents',
            label: 'Инциденты',
            children: storeId ? (
              <StoreIncidentsTab storeId={storeId} reloadSignal={incidentsReloadSignal} />
            ) : (
              <Empty description="Магазин не определён" />
            ),
          },
        ]}
      />
    </Flex>
  );
}

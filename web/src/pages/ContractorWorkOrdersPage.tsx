// Экран кабинета подрядчика /contractor «Подрядчик» (issue #223, итерация W6):
// вкладка «Наряды» — список нарядов СВОЕГО подрядчика — GET /api/work-orders с
// обязательным contractorId=user.contractorId (useAuth; фронт дублирует скоуп явно,
// как technicianId в W4-2 / storeId в W5-3: не полагаться на read-scope бэка —
// он и так форсится бэком, «contractor scope wins»). NEW/REOPENED подсвечены
// «Ждёт назначения» — actionable-статусы подрядчика (панель назначения — W6-4
// в карточке). Номер — ссылка в карточку /work-orders/:id (общий роут W2-3).
// В отличие от списков W4-2/W5-3 у подрядчика наряды с нескольких магазинов и
// несколько техников — колонки «Магазин» (storeName из агрегата списка) и
// «Техник» (technicianName) включены. Фильтры status/overdueOnly, серверная
// пагинация 20/50 и URL-sync (включая активную вкладку ?tab=) — механика W4-2:
// F5 (ре-логин по ADR-8) и возврат на вкладку возвращают состояние. «Обновить» +
// refetch-on-focus — механика #83 (троттлинг 5с). Имя оборудования в агрегате
// списка не отдаётся (только equipmentId) — из справочника (одна страница, W2-1).
// Вкладка «Акты» (W6-5, issue #225): список актов СВОЕГО подрядчика — GET /api/acts
// с обязательным contractorId=user.contractorId (скоуп форсится бэком); подтверждение
// сумм подрядчиком — ConfirmActModal для своих DRAFT-актов (решение владельца
// 2026-11-21 «оба»: подрядчик подтверждает свои + диспетчер из карточки). CONFIRMED
// необратим. reloadSignal — механика W5-4 (панели AntD остаются смонтированными).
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
import { listActs, listEquipment, listWorkOrders } from '../api';
import type {
  ActListParams,
  ActStatus,
  ActView,
  EquipmentView,
  PageEnvelope,
  WorkOrderListParams,
  WorkOrderStatus,
  WorkOrderView,
} from '../api';
import { useAuth } from '../app/authContext';
import { ConfirmActModal } from '../components/ConfirmActModal';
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

/** Вкладки кабинета (URL ?tab=): «Наряды» — W6-3, «Акты» — каркас до W6-5. */
type ContractorTab = 'orders' | 'acts';

/** Фильтры списка нарядов подрядчика (подмножество WorkOrderListParams без page/size). */
interface ContractorOrderFilters {
  status?: WorkOrderStatus;
  overdueOnly?: boolean;
}

/** Полное состояние вкладки «Наряды» из URL: фильтры + страница (0-based) + размер. */
interface ListViewState {
  filters: ContractorOrderFilters;
  page: number;
  size: number;
}

/** Разбор состояния из URL: enums валидируются по контрактным спискам, мусор
 *  в deep-link (неизвестный статус/вкладка, нечисловая страница) молча игнорируется. */
function parseListViewState(params: URLSearchParams): { tab: ContractorTab; list: ListViewState } {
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
    tab: tabRaw === 'acts' ? 'acts' : 'orders',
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
function serializeContractorState(tab: ContractorTab, list: ListViewState): URLSearchParams {
  const params = new URLSearchParams();
  if (tab !== 'orders') params.set('tab', tab);
  const { filters, page, size } = list;
  if (filters.status) params.set('status', filters.status);
  if (filters.overdueOnly) params.set('overdueOnly', 'true');
  if (page > 0) params.set('page', String(page));
  if (size !== DEFAULT_PAGE_SIZE) params.set('size', String(size));
  return params;
}

/** Статусы/теги актов в списке (openapi ActView.status; подписи как в карточке W2-3). */
const ACT_STATUS_TAGS: Record<ActStatus, { label: string; color: string }> = {
  DRAFT: { label: 'Черновик', color: 'default' },
  CONFIRMED: { label: 'Подтверждён', color: 'green' },
  CANCELLED: { label: 'Отменён', color: 'red' },
};

const ACT_STATUS_OPTIONS = (Object.keys(ACT_STATUS_TAGS) as ActStatus[]).map((value) => ({
  value,
  label: ACT_STATUS_TAGS[value].label,
}));

/** Вкладка «Акты» (W6-5): список актов подрядчика + подтверждение сумм (ConfirmActModal
 *  для своих DRAFT-актов; решение владельца 2026-11-21 — подрядчик подтверждает свои).
 *  reloadSignal — счётчик смены вкладки в родителе: панель AntD остаётся смонтированной,
 *  при возврате данные перезапрашиваются (механика W5-4). */
function ContractorActsTab({ contractorId, reloadSignal }: { contractorId: string; reloadSignal: number }) {
  const [pageData, setPageData] = useState<PageEnvelope<ActView> | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const [statusFilter, setStatusFilter] = useState<ActStatus | undefined>(undefined);
  const [page, setPage] = useState(0);
  const [size, setSize] = useState(DEFAULT_PAGE_SIZE);
  const [confirmingAct, setConfirmingAct] = useState<ActView | null>(null);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setLoadFailed(false);
    const request: ActListParams = { contractorId, status: statusFilter, page, size };
    listActs(request)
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
  }, [contractorId, statusFilter, page, size, reloadKey, reloadSignal]);

  const columns = useMemo<ColumnsType<ActView>>(
    () => [
      {
        title: 'Номер',
        dataIndex: 'number',
        key: 'number',
        width: 170,
        render: (number: string, act) => <Link to={`/work-orders/${act.workOrderId}`}>{number}</Link>,
      },
      {
        title: 'Дата',
        dataIndex: 'createdAt',
        key: 'createdAt',
        width: 180,
        render: (iso: string) => formatDateTime(iso),
      },
      {
        title: 'Сумма',
        dataIndex: 'amount',
        key: 'amount',
        width: 160,
        render: (amount: number, act) => `${amount.toLocaleString('ru-RU')} ${act.currency}`,
      },
      {
        title: 'Статус',
        dataIndex: 'status',
        key: 'status',
        width: 140,
        render: (status: ActStatus) => (
          <Tag color={ACT_STATUS_TAGS[status]?.color ?? 'default'}>{ACT_STATUS_TAGS[status]?.label ?? status}</Tag>
        ),
      },
      {
        title: 'Подтверждён',
        dataIndex: 'confirmedAt',
        key: 'confirmedAt',
        width: 180,
        render: (iso?: string | null) => (iso ? formatDateTime(iso) : '—'),
      },
      {
        title: 'Наряд',
        dataIndex: 'workOrderId',
        key: 'workOrderId',
        width: 120,
        render: (workOrderId: string) => <Link to={`/work-orders/${workOrderId}`}>Открыть</Link>,
      },
      {
        title: 'Действие',
        key: 'action',
        width: 160,
        render: (_, act) =>
          act.status === 'DRAFT' ? (
            <Button type="primary" size="small" onClick={() => setConfirmingAct(act)}>
              Подтвердить акт
            </Button>
          ) : null,
      },
    ],
    [],
  );

  return (
    <Flex vertical gap={12}>
      <Flex gap={12} wrap="wrap" align="center">
        <Select<ActStatus>
          style={{ width: 180 }}
          placeholder="Статус акта"
          allowClear
          virtual={false}
          options={ACT_STATUS_OPTIONS}
          value={statusFilter}
          onChange={(value?: ActStatus) => {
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
          title="Не удалось загрузить акты"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={() => setReloadKey((k) => k + 1)}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<ActView>
          rowKey="id"
          columns={columns}
          dataSource={pageData?.content ?? []}
          loading={loading}
          scroll={{ x: 900 }}
          pagination={{
            current: page + 1,
            pageSize: size,
            total: pageData?.totalElements ?? 0,
            pageSizeOptions: PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (total) => `Всего актов: ${total}`,
            onChange: (page1, pageSize) => {
              setPage(page1 - 1);
              setSize(pageSize);
            },
          }}
          locale={{ emptyText: <Empty description="Актов нет (акт создаётся при приёмке наряда директором)" /> }}
        />
      )}

      {confirmingAct && (
        <ConfirmActModal
          act={confirmingAct}
          onClose={() => setConfirmingAct(null)}
          onDone={() => {
            setConfirmingAct(null);
            setReloadKey((k) => k + 1);
          }}
        />
      )}
    </Flex>
  );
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

export function ContractorWorkOrdersPage() {
  const { user } = useAuth();
  // Обязательный фильтр «наряды моего подрядчика»: фронт ставит сам (механика W4-2).
  const contractorId = user?.contractorId;

  const [params, setParams] = useSearchParams();
  // URL — единственный источник состояния экрана: изменение параметров = новый запрос.
  const { tab, list: viewState } = useMemo(() => parseListViewState(params), [params]);

  const [pageData, setPageData] = useState<PageEnvelope<WorkOrderView> | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);

  // Смена вкладки = перезапрос данных вкладки актов: её панель AntD Tabs держит
  // смонтированной всегда — без сигнала список стагнировал бы до «Обновить»/#83
  // (наблюдение live-прогона W5-4). Списку нарядов сигнал не нужен — его эффект
  // и так перезапускается сменой tab в зависимостях. Первичный монтаж сигнала не даёт.
  const [actsReloadSignal, setActsReloadSignal] = useState(0);
  const prevTabRef = useRef(tab);
  useEffect(() => {
    if (prevTabRef.current !== tab) {
      prevTabRef.current = tab;
      setActsReloadSignal((k) => k + 1);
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
  // разобранного состояния, ключа повтора после ошибки, вкладки и id подрядчика.
  useEffect(() => {
    if (!contractorId || tab !== 'orders') {
      // За RouteGuard профиля не бывает; страховка: без contractorId запрос вернул бы
      // чужой скоуп, поэтому молча не грузим. Вкладка «Акты» (W6-5) список не грузит.
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setLoadFailed(false);
    const { filters, page, size } = viewState;
    const request: WorkOrderListParams = {
      contractorId,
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
  }, [viewState, reloadKey, contractorId, tab]);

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

  const setTab = (next: ContractorTab) => setParams(serializeContractorState(next, viewState));
  const applyListState = (next: ListViewState) => setParams(serializeContractorState(tab, next));

  /** Любое изменение фильтра сбрасывает на первую страницу (классика серверной пагинации). */
  const setFilters = (patch: Partial<ContractorOrderFilters>) =>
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
        width: 240,
        render: (status: WorkOrderStatus) => (
          <Space size={6} wrap={false}>
            <StatusBadge status={status} />
            {(status === 'NEW' || status === 'REOPENED') && <Tag color="gold">Ждёт назначения</Tag>}
          </Space>
        ),
      },
      {
        title: 'Приоритет',
        dataIndex: 'priority',
        key: 'priority',
        width: 110,
        render: (priority) => <PriorityTag priority={priority} />,
      },
      {
        title: 'Магазин',
        dataIndex: 'storeName',
        key: 'storeName',
        width: 200,
        ellipsis: true,
        render: (_, order) => order.storeName ?? order.storeId,
      },
      {
        title: 'Оборудование',
        dataIndex: 'equipmentId',
        key: 'equipment',
        width: 200,
        ellipsis: true,
        render: (_, order) => {
          const equipment = order.equipmentId ? equipmentById.get(order.equipmentId) : undefined;
          return equipment ? `${equipment.name} (${equipment.code})` : (order.equipmentId ?? '—');
        },
      },
      {
        title: 'Техник',
        dataIndex: 'technicianName',
        key: 'technicianName',
        width: 180,
        ellipsis: true,
        render: (_, order) => order.technicianName ?? '—',
      },
      {
        title: 'Плановое окно',
        key: 'plannedWindow',
        width: 210,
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
        width: 210,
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
        Подрядчик
      </Typography.Title>

      <Tabs
        activeKey={tab}
        onChange={(key) => setTab(key === 'acts' ? 'acts' : 'orders')}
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
                    scroll={{ x: 1200 }}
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
            // W6-5 (issue #225): список актов подрядчика + подтверждение сумм.
            key: 'acts',
            label: 'Акты',
            children: contractorId ? (
              <ContractorActsTab contractorId={contractorId} reloadSignal={actsReloadSignal} />
            ) : (
              <Empty description="Подрядчик не определён" />
            ),
          },
        ]}
      />
    </Flex>
  );
}

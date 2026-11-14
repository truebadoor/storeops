// Экран «Список нарядов» диспетчерской (issue W2-2): AntD Table на серверных данных,
// фильтры контракта GET /api/work-orders (селекты по справочникам W2-1), серверная
// пагинация 20/50 и URL-sync фильтров/страницы через useSearchParams — deep-link и
// F5 (ре-логин по ADR-8) возвращают список в то же состояние. Сортировка колонок не
// включается: sort в контракте не экспонирован, бэк отдаёт жёсткий createdAt DESC
// (решение плана W2). Ссылка на карточку в колонке «Номер» появится в W2-3.
import {
  Badge,
  Button,
  Empty,
  Flex,
  Input,
  Result,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
  Typography,
} from 'antd';
import type { BadgeProps } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import dayjs from 'dayjs';
import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  listContractors,
  listNetworks,
  listStores,
  listWorkOrders,
} from '../api';
import type {
  ContractorView,
  NetworkView,
  PageEnvelope,
  Priority,
  StoreView,
  WorkOrderListParams,
  WorkOrderOrigin,
  WorkOrderStatus,
  WorkOrderView,
} from '../api';
import { showProblem } from '../components';

const DATE_TIME_FORMAT = 'DD.MM.YYYY HH:mm';
const DEFAULT_PAGE_SIZE = 20;
const PAGE_SIZE_OPTIONS = [20, 50];
/** Верхний предел size из URL: deep-link с мусором не уходит гигантской страницей на бэк. */
const MAX_PAGE_SIZE = 100;

interface StatusBadgeConfig {
  label: string;
  /** Семантический статус AntD (пульс processing, success, error…). */
  status?: NonNullable<BadgeProps['status']>;
  /** Цвет из палитры AntD — если семантического статуса нет. */
  color?: BadgeProps['color'];
}

const STATUS_BADGES: Record<WorkOrderStatus, StatusBadgeConfig> = {
  NEW: { label: 'Новый', status: 'processing' },
  ASSIGNED: { label: 'Назначен', color: 'cyan' },
  ACKNOWLEDGED: { label: 'Подтверждён', color: 'geekblue' },
  EN_ROUTE: { label: 'В пути', color: 'blue' },
  IN_PROGRESS: { label: 'В работе', status: 'processing' },
  SUBMITTED: { label: 'На приёмке', color: 'purple' },
  ACCEPTED: { label: 'Принят', color: 'lime' },
  CLOSED: { label: 'Закрыт', status: 'success' },
  REOPENED: { label: 'Переоткрыт', status: 'error' },
  CANCELLED: { label: 'Отменён', status: 'default' },
};

const PRIORITY_TAGS: Record<Priority, { label: string; color: string }> = {
  LOW: { label: 'Низкий', color: 'default' },
  MEDIUM: { label: 'Средний', color: 'blue' },
  HIGH: { label: 'Высокий', color: 'orange' },
  CRITICAL: { label: 'Критический', color: 'red' },
};

const ORIGIN_TAGS: Record<WorkOrderOrigin, { label: string; color: string }> = {
  INCIDENT: { label: 'Инцидент', color: 'volcano' },
  PM: { label: 'ППР', color: 'geekblue' },
};

// Списки для валидации URL и опций селектов — порядок = конвейер.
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
const ORIGIN_VALUES = ['INCIDENT', 'PM'] as const satisfies readonly WorkOrderOrigin[];
const PRIORITY_VALUES = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'] as const satisfies readonly Priority[];

const STATUS_OPTIONS = STATUS_VALUES.map((value) => ({ value, label: STATUS_BADGES[value].label }));
const ORIGIN_OPTIONS = ORIGIN_VALUES.map((value) => ({ value, label: ORIGIN_TAGS[value].label }));
const PRIORITY_OPTIONS = PRIORITY_VALUES.map((value) => ({ value, label: PRIORITY_TAGS[value].label }));

/** Фильтры списка, живущие в URL (подмножество WorkOrderListParams без page/size). */
interface WorkOrderFilters {
  status?: WorkOrderStatus;
  origin?: WorkOrderOrigin;
  priority?: Priority;
  networkId?: string;
  storeId?: string;
  contractorId?: string;
  overdueOnly?: boolean;
  q?: string;
}

/** Полное состояние экрана из URL: фильтры + страница (0-based, как в API) + размер. */
interface ListViewState {
  filters: WorkOrderFilters;
  page: number;
  size: number;
}

/** Разбор состояния из URL: enums валидируются по контрактным спискам, мусор
 *  в deep-link (неизвестный статус, нечисловая страница) молча игнорируется. */
function parseListViewState(params: URLSearchParams): ListViewState {
  const oneOf = <T extends string>(key: string, allowed: readonly T[]): T | undefined => {
    const raw = params.get(key);
    return raw !== null && (allowed as readonly string[]).includes(raw) ? (raw as T) : undefined;
  };
  const intIn = (key: string, fallback: number, min: number, max: number): number => {
    const raw = params.get(key);
    if (raw === null || !/^\d+$/.test(raw)) {
      return fallback;
    }
    const value = Number(raw);
    return value >= min && value <= max ? value : fallback;
  };
  return {
    filters: {
      status: oneOf('status', STATUS_VALUES),
      origin: oneOf('origin', ORIGIN_VALUES),
      priority: oneOf('priority', PRIORITY_VALUES),
      networkId: params.get('networkId') ?? undefined,
      storeId: params.get('storeId') ?? undefined,
      contractorId: params.get('contractorId') ?? undefined,
      overdueOnly: params.get('overdueOnly') === 'true',
      q: params.get('q')?.trim() || undefined,
    },
    page: intIn('page', 0, 0, Number.MAX_SAFE_INTEGER),
    size: intIn('size', DEFAULT_PAGE_SIZE, 1, MAX_PAGE_SIZE),
  };
}

/** Обратная сборка URL: дефолты (page 0, size 20) и пустые фильтры не пишутся. */
function serializeListViewState(state: ListViewState): URLSearchParams {
  const params = new URLSearchParams();
  const { filters, page, size } = state;
  if (filters.status) params.set('status', filters.status);
  if (filters.origin) params.set('origin', filters.origin);
  if (filters.priority) params.set('priority', filters.priority);
  if (filters.networkId) params.set('networkId', filters.networkId);
  if (filters.storeId) params.set('storeId', filters.storeId);
  if (filters.contractorId) params.set('contractorId', filters.contractorId);
  if (filters.overdueOnly) params.set('overdueOnly', 'true');
  if (filters.q) params.set('q', filters.q);
  if (page > 0) params.set('page', String(page));
  if (size !== DEFAULT_PAGE_SIZE) params.set('size', String(size));
  return params;
}

function formatDateTime(iso: string | null | undefined): string {
  return iso ? dayjs(iso).format(DATE_TIME_FORMAT) : '—';
}

/** Красная метка SLA в колонке «Срок решения» — при нарушении любого из трёх таймеров
 *  (issue W2-2); в подсказке — какие именно (reactionBreached/arrivalBreached/resolutionBreached). */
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

/** Бейдж статуса: семантические статусы AntD для ключевых состояний, цветные — для остальных. */
function StatusBadge({ status }: { status: WorkOrderStatus }) {
  const config = STATUS_BADGES[status];
  return config.status ? (
    <Badge status={config.status} text={config.label} />
  ) : (
    <Badge color={config.color} text={config.label} />
  );
}

// Колонки статичны — вне компонента (пересоздание на каждый рендер не нужно).
const columns: ColumnsType<WorkOrderView> = [
  { title: 'Номер', dataIndex: 'number', key: 'number', width: 150 },
  { title: 'Название', dataIndex: 'title', key: 'title', ellipsis: true },
  {
    title: 'Происхождение',
    dataIndex: 'origin',
    key: 'origin',
    width: 125,
    render: (origin: WorkOrderOrigin) => <Tag color={ORIGIN_TAGS[origin].color}>{ORIGIN_TAGS[origin].label}</Tag>,
  },
  {
    title: 'Приоритет',
    dataIndex: 'priority',
    key: 'priority',
    width: 125,
    render: (priority: Priority) => <Tag color={PRIORITY_TAGS[priority].color}>{PRIORITY_TAGS[priority].label}</Tag>,
  },
  {
    title: 'Статус',
    dataIndex: 'status',
    key: 'status',
    width: 150,
    render: (status: WorkOrderStatus) => <StatusBadge status={status} />,
  },
  {
    title: 'Магазин',
    dataIndex: 'storeName',
    key: 'storeName',
    width: 200,
    ellipsis: true,
    render: (storeName?: string) => storeName ?? '—',
  },
  {
    title: 'Подрядчик / техник',
    key: 'executors',
    width: 200,
    render: (_, order) => (
      <Space direction="vertical" size={0}>
        <Typography.Text ellipsis>{order.contractorName ?? '—'}</Typography.Text>
        <Typography.Text type="secondary" ellipsis>
          {order.technicianName ?? '—'}
        </Typography.Text>
      </Space>
    ),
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
  {
    title: 'Создан',
    dataIndex: 'createdAt',
    key: 'createdAt',
    width: 160,
    render: (createdAt: string) => formatDateTime(createdAt),
  },
];

export function WorkOrdersPage() {
  const [params, setParams] = useSearchParams();
  // URL — единственный источник состояния экрана: изменение параметров = новый запрос.
  const viewState = useMemo(() => parseListViewState(params), [params]);

  const [pageData, setPageData] = useState<PageEnvelope<WorkOrderView> | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);

  // Справочники для селектов — одна страница на весь пилот (решение W2-1), грузятся один раз.
  const [networks, setNetworks] = useState<NetworkView[]>([]);
  const [stores, setStores] = useState<StoreView[]>([]);
  const [contractors, setContractors] = useState<ContractorView[]>([]);

  useEffect(() => {
    let cancelled = false;
    void Promise.all([listNetworks(), listStores(), listContractors()])
      .then(([networksPage, storesPage, contractorsPage]) => {
        if (cancelled) {
          return;
        }
        setNetworks(networksPage.content.filter((n) => n.status === 'ACTIVE'));
        setStores(storesPage.content.filter((s) => s.status === 'ACTIVE'));
        setContractors(contractorsPage.content.filter((c) => c.status === 'ACTIVE'));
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
  // разобранного состояния и ключа повтора после ошибки.
  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setLoadFailed(false);
    const { filters, page, size } = viewState;
    const request: WorkOrderListParams = {
      status: filters.status,
      origin: filters.origin,
      networkId: filters.networkId,
      storeId: filters.storeId,
      contractorId: filters.contractorId,
      priority: filters.priority,
      q: filters.q,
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
  }, [viewState, reloadKey]);

  const applyState = (next: ListViewState) => setParams(serializeListViewState(next));

  /** Любое изменение фильтра сбрасывает на первую страницу (классика серверной пагинации). */
  const setFilters = (patch: Partial<WorkOrderFilters>) =>
    applyState({ filters: { ...viewState.filters, ...patch }, page: 0, size: viewState.size });

  // Черновик поисковой строки: в URL попадает по Enter/кнопке поиска (onSearch), чтобы
  // не гонять запрос на каждое нажатие; внешние изменения URL (deep-link, сброс) синсятся.
  const [qDraft, setQDraft] = useState(viewState.filters.q ?? '');
  useEffect(() => {
    setQDraft(viewState.filters.q ?? '');
  }, [viewState.filters.q]);

  const networkOptions = useMemo(() => networks.map((n) => ({ value: n.id, label: n.name })), [networks]);
  const storeOptions = useMemo(() => stores.map((s) => ({ value: s.id, label: s.name })), [stores]);
  const contractorOptions = useMemo(
    () => contractors.map((c) => ({ value: c.id, label: c.name })),
    [contractors],
  );

  return (
    <Flex vertical gap={16}>
      <Typography.Title level={4} style={{ margin: 0 }}>
        Наряды
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        {/* virtual={false}: объёмы справочников пилота малы, виртуализация не нужна;
            в виртуальном режиме реальные опции не получают role=option (их несёт
            скрытый a11y-дубль), что ломает доступность и тесты/DOM-верификацию. */}
        <Select<WorkOrderStatus>
          style={{ width: 160 }}
          placeholder="Статус"
          allowClear
          virtual={false}
          options={STATUS_OPTIONS}
          value={viewState.filters.status}
          onChange={(value?: WorkOrderStatus) => setFilters({ status: value })}
        />
        <Select<WorkOrderOrigin>
          style={{ width: 140 }}
          placeholder="Происхождение"
          allowClear
          virtual={false}
          options={ORIGIN_OPTIONS}
          value={viewState.filters.origin}
          onChange={(value?: WorkOrderOrigin) => setFilters({ origin: value })}
        />
        <Select<Priority>
          style={{ width: 140 }}
          placeholder="Приоритет"
          allowClear
          virtual={false}
          options={PRIORITY_OPTIONS}
          value={viewState.filters.priority}
          onChange={(value?: Priority) => setFilters({ priority: value })}
        />
        <Select<string>
          style={{ width: 200 }}
          placeholder="Сеть"
          allowClear
          virtual={false}
          options={networkOptions}
          value={viewState.filters.networkId}
          onChange={(value?: string) => setFilters({ networkId: value ?? undefined })}
        />
        <Select<string>
          style={{ width: 220 }}
          placeholder="Магазин"
          allowClear
          virtual={false}
          options={storeOptions}
          value={viewState.filters.storeId}
          onChange={(value?: string) => setFilters({ storeId: value ?? undefined })}
        />
        <Select<string>
          style={{ width: 200 }}
          placeholder="Подрядчик"
          allowClear
          virtual={false}
          options={contractorOptions}
          value={viewState.filters.contractorId}
          onChange={(value?: string) => setFilters({ contractorId: value ?? undefined })}
        />
        <Input.Search
          style={{ width: 260 }}
          placeholder="Номер или название"
          allowClear
          value={qDraft}
          onChange={(e) => setQDraft(e.target.value)}
          onSearch={(value) => setFilters({ q: value.trim() || undefined })}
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
          scroll={{ x: 1320 }}
          pagination={{
            current: viewState.page + 1,
            pageSize: viewState.size,
            total: pageData?.totalElements ?? 0,
            pageSizeOptions: PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (total) => `Всего нарядов: ${total}`,
            onChange: (page1, pageSize) =>
              applyState({ filters: viewState.filters, page: page1 - 1, size: pageSize }),
          }}
          locale={{ emptyText: <Empty description="Наряды не найдены" /> }}
        />
      )}
    </Flex>
  );
}

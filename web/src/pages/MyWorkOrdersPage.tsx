// Экран «Мои наряды» кабинета техника /technician (issue #169, итерация W4): список
// только СВОИХ нарядов — GET /api/work-orders с обязательным technicianId=user.id
// (useAuth): applyReadScope бэка скоупит подрядчик-пользователя только по
// contractorId, без technicianId техник увидел бы наряды всего подрядчика — фронт
// дублировать скоуп не должен, но этот фильтр обязан ставить сам. Работает в
// подвалах/холодных цехах — mobile-friendly: минимум колонок, scroll.x, крупные
// контролы фильтров. Номер — ссылка в карточку /work-orders/:id (общий роут W2-3).
// Фильтры status/overdueOnly, серверная пагинация 20/50 и URL-sync через
// useSearchParams — F5 (ре-логин по ADR-8) и возврат на вкладку возвращают
// состояние. «Обновить» + refetch-on-focus — механика #83 (троттлинг 5с).
// Имя оборудования в агрегате списка не отдаётся (только equipmentId) — берётся
// из справочника (одна страница на весь пилот, решение W2-1).
import {
  Button,
  Empty,
  Flex,
  Result,
  Select,
  Space,
  Switch,
  Table,
  Tag,
  Tooltip,
  Typography,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useSearchParams } from 'react-router';
import { listEquipment, listWorkOrders } from '../api';
import type {
  EquipmentView,
  PageEnvelope,
  WorkOrderListParams,
  WorkOrderStatus,
  WorkOrderView,
} from '../api';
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

/** Фильтры списка техника (подмножество WorkOrderListParams без page/size):
 *  остальное (сеть/магазин/подрядчик/поиск) технику не заявлено — issue #169. */
interface MyOrderFilters {
  status?: WorkOrderStatus;
  overdueOnly?: boolean;
}

/** Полное состояние экрана из URL: фильтры + страница (0-based, как в API) + размер. */
interface ListViewState {
  filters: MyOrderFilters;
  page: number;
  size: number;
}

/** Разбор состояния из URL: enums валидируются по контрактным спискам, мусор
 *  в deep-link (неизвестный статус, нечисловая страница) молча игнорируется. */
function parseListViewState(params: URLSearchParams): ListViewState {
  const intIn = (key: string, fallback: number, min: number, max: number): number => {
    const raw = params.get(key);
    if (raw === null || !/^\d+$/.test(raw)) {
      return fallback;
    }
    const value = Number(raw);
    return value >= min && value <= max ? value : fallback;
  };
  const statusRaw = params.get('status');
  return {
    filters: {
      status:
        statusRaw !== null && (STATUS_VALUES as readonly string[]).includes(statusRaw)
          ? (statusRaw as WorkOrderStatus)
          : undefined,
      overdueOnly: params.get('overdueOnly') === 'true',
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

export function MyWorkOrdersPage() {
  const { user } = useAuth();
  // Обязательный фильтр «мои наряды»: без него бэк отдаёт весь подрядчик-скоуп.
  const technicianId = user?.id;

  const [params, setParams] = useSearchParams();
  // URL — единственный источник состояния экрана: изменение параметров = новый запрос.
  const viewState = useMemo(() => parseListViewState(params), [params]);

  const [pageData, setPageData] = useState<PageEnvelope<WorkOrderView> | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);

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
  // разобранного состояния, ключа повтора после ошибки и id техника.
  useEffect(() => {
    if (!technicianId) {
      // За RouteGuard профиля не бывает; страховка: запрос без technicianId вернул бы
      // наряды всего подрядчика, поэтому молча не грузим.
      setLoading(false);
      return;
    }
    let cancelled = false;
    setLoading(true);
    setLoadFailed(false);
    const { filters, page, size } = viewState;
    const request: WorkOrderListParams = {
      technicianId,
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
  }, [viewState, reloadKey, technicianId]);

  // #83: возврат на вкладку → обновление списка (наряды назначаются/меняются мимо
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

  const applyState = (next: ListViewState) => setParams(serializeListViewState(next));

  /** Любое изменение фильтра сбрасывает на первую страницу (классика серверной пагинации). */
  const setFilters = (patch: Partial<MyOrderFilters>) =>
    applyState({ filters: { ...viewState.filters, ...patch }, page: 0, size: viewState.size });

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
        width: 140,
        render: (status: WorkOrderStatus) => <StatusBadge status={status} />,
      },
      {
        title: 'Приоритет',
        dataIndex: 'priority',
        key: 'priority',
        width: 120,
        render: (priority) => <PriorityTag priority={priority} />,
      },
      {
        title: 'Магазин',
        dataIndex: 'storeName',
        key: 'storeName',
        width: 180,
        ellipsis: true,
        render: (storeName?: string) => storeName ?? '—',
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
        Мои наряды
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        {/* virtual={false}: объём списка статусов мал, виртуализация не нужна;
            в виртуальном режиме реальные опции не получают role=option (их несёт
            скрытый a11y-дубль), что ломает доступность и тесты/DOM-верификацию. */}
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
              applyState({ filters: viewState.filters, page: page1 - 1, size: pageSize }),
          }}
          locale={{ emptyText: <Empty description="Нет назначенных нарядов" /> }}
        />
      )}
    </Flex>
  );
}

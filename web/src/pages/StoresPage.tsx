// Страница «Магазины» диспетчерской (issue W3-4): AntD Table на серверных данных
// GET /api/stores. Независимые фильтры networkId/zoneId/status/q (серверный поиск по
// code/name/address), серверная пагинация 20/50 и URL-sync через useSearchParams —
// deep-link и F5 (ре-логин по ADR-8) возвращают список в то же состояние. Создание/
// редактирование — Modal+Form, архивация — Popconfirm с предупреждением о каскаде на
// оборудование. Скоуп NETWORK_MANAGER: /api/stores бэком не скоупится (в отличие от
// /api/networks, #86), поэтому сеть форсируется на фронте (networkId = своя сеть), а
// пересечение скоупа и фильтра (чужой networkId в URL) даёт честный пустой список, а
// не подмену (прецедент #80). Кнопки записи не гейтятся по ролям: право записи решает
// бэк (прецедент W2 §7), 403 → тост problem+json. Сортировка колонок не включается:
// sort в контракте не экспонирован (решение W3).
import {
  Button,
  Empty,
  Flex,
  Input,
  message,
  Popconfirm,
  Result,
  Select,
  Space,
  Table,
  Typography,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  archiveStore,
  DIRECTORY_PAGE_SIZE,
  listNetworks,
  listServiceZonesPage,
  listStoresPage,
  type DirectoryStatus,
  type NetworkView,
  type ServiceZoneView,
  type StoreListParams,
  type StoreView,
} from '../api';
import { DirectoryStatusTag, showProblem } from '../components';
import { useAuth } from '../app/authContext';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { StoreFormModal } from './StoreFormModal';

const STATUS_VALUES = ['ACTIVE', 'ARCHIVED'] as const satisfies readonly DirectoryStatus[];
const STATUS_OPTIONS = STATUS_VALUES.map((value) => ({
  value,
  label: value === 'ACTIVE' ? 'Активна' : 'Архив',
}));

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Фильтры списка, живущие в URL (подмножество StoreListParams без page/size). */
interface StoreFilters {
  networkId?: string;
  zoneId?: string;
  status?: DirectoryStatus;
  q?: string;
}

/** Разбор фильтров из URL: мусор (не-UUID, неизвестный статус, пустой q) игнорируется. */
function parseFilters(params: URLSearchParams): StoreFilters {
  const rawStatus = params.get('status');
  const networkId = params.get('networkId');
  const zoneId = params.get('zoneId');
  return {
    networkId: networkId && UUID_RE.test(networkId) ? networkId : undefined,
    zoneId: zoneId && UUID_RE.test(zoneId) ? zoneId : undefined,
    status: STATUS_VALUES.find((value) => value === rawStatus),
    q: params.get('q')?.trim() || undefined,
  };
}

function serializeFilters(filters: StoreFilters): Record<string, string | undefined> {
  return {
    networkId: filters.networkId,
    zoneId: filters.zoneId,
    status: filters.status,
    q: filters.q,
  };
}

export function StoresPage() {
  const { user } = useAuth();
  // Скоуп сети: claim network_id в профиле (сегодня — NETWORK_MANAGER). У прочих
  // ролей networkId пуст → сети не форсируются.
  const scopeNetworkId = user?.networkId ?? undefined;

  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const filters = useMemo(() => parseFilters(params), [params]);

  // Скоуп ∩ фильтр: своя сеть всегда квотируется; чужой networkId в URL → пустой
  // список (не подмена данными своей сети).
  const scopedOut =
    scopeNetworkId !== undefined &&
    filters.networkId !== undefined &&
    filters.networkId !== scopeNetworkId;
  const effectiveNetworkId = scopeNetworkId ?? filters.networkId;

  const query = useMemo<StoreListParams>(
    () => ({
      networkId: effectiveNetworkId,
      zoneId: filters.zoneId,
      status: filters.status,
      q: filters.q,
      page: paging.page,
      size: paging.size,
    }),
    [effectiveNetworkId, filters, paging],
  );
  const { data, loading, loadFailed, reload } = usePagedList(listStoresPage, query);

  // Справочники для селектов и колонок «сеть»/«зона» (id → имя).
  const [networks, setNetworks] = useState<NetworkView[]>([]);
  const [zones, setZones] = useState<ServiceZoneView[]>([]);
  useEffect(() => {
    let cancelled = false;
    Promise.all([
      listNetworks(),
      listServiceZonesPage({ page: 0, size: DIRECTORY_PAGE_SIZE }),
    ])
      .then(([networksPage, zonesPage]) => {
        if (!cancelled) {
          setNetworks(networksPage.content);
          setZones(zonesPage.content);
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          showProblem(error);
        }
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const networkNames = useMemo(
    () => new Map(networks.map((network) => [network.id, network.name])),
    [networks],
  );
  const zoneNames = useMemo(() => new Map(zones.map((zone) => [zone.id, zone.name])), [zones]);

  // 'new' — создание, запись — редактирование; модал рендерится только при выборе.
  const [formTarget, setFormTarget] = useState<StoreView | 'new' | null>(null);

  // Черновик поиска: в URL попадает по Enter/кнопке поиска, внешние изменения синсятся.
  const [qDraft, setQDraft] = useState(filters.q ?? '');
  useEffect(() => {
    setQDraft(filters.q ?? '');
  }, [filters.q]);

  const applyFilters = (patch: Partial<StoreFilters>) => {
    const next = { ...filters, ...patch };
    setParams(buildListQuery(serializeFilters(next), { page: 0, size: paging.size }));
  };

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery(serializeFilters(filters), { page, size }));
  };

  const onArchive = (store: StoreView) => {
    void archiveStore(store.id)
      .then(() => {
        message.success(`Магазин «${store.name}» архивирован`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const networkOptions = networks.map((network) => ({ value: network.id, label: network.name }));
  const zoneOptions = zones.map((zone) => ({ value: zone.id, label: zone.name }));

  const columns: ColumnsType<StoreView> = [
    { title: 'Код', dataIndex: 'code', key: 'code', width: 140 },
    { title: 'Название', dataIndex: 'name', key: 'name', ellipsis: true },
    {
      title: 'Сеть',
      key: 'network',
      width: 160,
      render: (_, store) => networkNames.get(store.networkId) ?? store.networkId,
    },
    {
      title: 'Зона',
      key: 'zone',
      width: 130,
      render: (_, store) =>
        store.serviceZoneId ? (zoneNames.get(store.serviceZoneId) ?? store.serviceZoneId) : '—',
    },
    {
      title: 'Адрес',
      dataIndex: 'address',
      key: 'address',
      ellipsis: true,
      render: (address?: string | null) => address || '—',
    },
    {
      title: 'Статус',
      dataIndex: 'status',
      key: 'status',
      width: 120,
      render: (status: DirectoryStatus) => <DirectoryStatusTag status={status} />,
    },
    {
      title: 'Действия',
      key: 'actions',
      width: 210,
      render: (_, store) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => setFormTarget(store)}>
            Изменить
          </Button>
          <Popconfirm
            title={`Архивировать магазин «${store.name}»`}
            description="Активное оборудование магазина будет заархивировано каскадно. Действие необратимо."
            okText="Архивировать"
            cancelText="Отмена"
            okButtonProps={{ danger: true }}
            onConfirm={() => onArchive(store)}
          >
            <Button
              type="link"
              size="small"
              danger
              aria-label={`Архивировать магазин ${store.code}`}
            >
              Архивировать
            </Button>
          </Popconfirm>
        </Space>
      ),
    },
  ];

  const rows = scopedOut ? [] : (data?.content ?? []);
  const total = scopedOut ? 0 : (data?.totalElements ?? 0);

  return (
    <Flex vertical gap={16}>
      <Typography.Title level={4} style={{ margin: 0 }}>
        Магазины
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Магазин
        </Button>
        {/* virtual={false}: объёмы справочников малы, реальные опции получают role=option. */}
        <Select<string>
          style={{ width: 200 }}
          placeholder="Сеть"
          allowClear={scopeNetworkId === undefined}
          virtual={false}
          options={networkOptions}
          value={scopeNetworkId ?? filters.networkId}
          onChange={(value?: string) => applyFilters({ networkId: value })}
        />
        <Select<string>
          style={{ width: 180 }}
          placeholder="Зона"
          allowClear
          virtual={false}
          options={zoneOptions}
          value={filters.zoneId}
          onChange={(value?: string) => applyFilters({ zoneId: value })}
        />
        <Select<DirectoryStatus>
          style={{ width: 160 }}
          placeholder="Статус"
          allowClear
          virtual={false}
          options={STATUS_OPTIONS}
          value={filters.status}
          onChange={(value?: DirectoryStatus) => applyFilters({ status: value })}
        />
        <Input.Search
          style={{ width: 260 }}
          placeholder="Код, название или адрес"
          allowClear
          value={qDraft}
          onChange={(event) => setQDraft(event.target.value)}
          onSearch={(value) => applyFilters({ q: value.trim() || undefined })}
        />
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить магазины"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<StoreView>
          rowKey="id"
          columns={columns}
          dataSource={rows}
          loading={loading}
          scroll={{ x: 1100 }}
          pagination={{
            current: paging.page + 1,
            pageSize: paging.size,
            total,
            pageSizeOptions: LIST_PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (count) => `Всего магазинов: ${count}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Магазины не найдены" /> }}
        />
      )}

      {formTarget && (
        <StoreFormModal
          store={formTarget === 'new' ? null : formTarget}
          networks={networks}
          zones={zones}
          lockedNetworkId={scopeNetworkId}
          onClose={() => setFormTarget(null)}
          onSaved={() => {
            setFormTarget(null);
            reload();
          }}
        />
      )}
    </Flex>
  );
}

// Страница «Оборудование» диспетчерской (issue W3-5): AntD Table на серверных данных
// GET /api/equipment. Фильтры storeId/status/q (серверный поиск по code/name/serial/qr),
// серверная пагинация 20/50 и URL-sync через useSearchParams. Создание/редактирование —
// Modal+Form (сеть магазина — из справочника; kind-enum; даты DatePicker). Архивация —
// Popconfirm: архив оборудования НЕ каскадит на датчики (проверено в core:
// EquipmentService.archive архивирует только оборудование) — предупреждение говорит это
// явно. Сортировка колонок не включается (sort в контракте не экспонирован).
import { Button, Empty, Flex, Input, message, Popconfirm, Result, Select, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  archiveEquipment,
  listEquipmentPage,
  listStores,
  type EquipmentKind,
  type EquipmentStatus,
  type EquipmentView,
  type StoreView,
} from '../api';
import {
  EQUIPMENT_STATUS_OPTIONS,
  EquipmentKindTag,
  EquipmentStatusTag,
  formatDate,
  isWarrantyExpired,
  showProblem,
} from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { EquipmentFormModal } from './EquipmentFormModal';

const STATUS_VALUES = ['ACTIVE', 'UNDER_REPAIR', 'DECOMMISSIONED', 'ARCHIVED'] as const satisfies readonly EquipmentStatus[];
const STATUS_OPTIONS = STATUS_VALUES.map((value) => ({
  value,
  label: EQUIPMENT_STATUS_OPTIONS.find((option) => option.value === value)?.label ?? value,
}));

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Фильтры списка, живущие в URL (подмножество EquipmentListParams без page/size). */
interface EquipmentFilters {
  storeId?: string;
  status?: EquipmentStatus;
  q?: string;
}

/** Разбор фильтров из URL: мусор (не-UUID storeId, неизвестный статус, пустой q) игнорируется. */
function parseFilters(params: URLSearchParams): EquipmentFilters {
  const rawStatus = params.get('status');
  const storeId = params.get('storeId');
  return {
    storeId: storeId && UUID_RE.test(storeId) ? storeId : undefined,
    status: STATUS_VALUES.find((value) => value === rawStatus),
    q: params.get('q')?.trim() || undefined,
  };
}

function serializeFilters(filters: EquipmentFilters): Record<string, string | undefined> {
  return { storeId: filters.storeId, status: filters.status, q: filters.q };
}

export function EquipmentPage() {
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const filters = useMemo(() => parseFilters(params), [params]);

  const query = useMemo(
    () => ({
      storeId: filters.storeId,
      status: filters.status,
      q: filters.q,
      page: paging.page,
      size: paging.size,
    }),
    [filters, paging],
  );
  const { data, loading, loadFailed, reload } = usePagedList(listEquipmentPage, query);

  // Справочник магазинов для селекта и колонки «Магазин» (id → имя).
  const [stores, setStores] = useState<StoreView[]>([]);
  useEffect(() => {
    let cancelled = false;
    listStores()
      .then((page) => {
        if (!cancelled) {
          setStores(page.content);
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
  const storeNames = useMemo(() => new Map(stores.map((store) => [store.id, store.name])), [stores]);

  const [formTarget, setFormTarget] = useState<EquipmentView | 'new' | null>(null);

  const [qDraft, setQDraft] = useState(filters.q ?? '');
  useEffect(() => {
    setQDraft(filters.q ?? '');
  }, [filters.q]);

  const applyFilters = (patch: Partial<EquipmentFilters>) => {
    const next = { ...filters, ...patch };
    setParams(buildListQuery(serializeFilters(next), { page: 0, size: paging.size }));
  };

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery(serializeFilters(filters), { page, size }));
  };

  const onArchive = (equipment: EquipmentView) => {
    void archiveEquipment(equipment.id)
      .then(() => {
        message.success(`Оборудование «${equipment.name}» архивировано`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const storeOptions = stores.map((store) => ({ value: store.id, label: store.name }));

  const columns: ColumnsType<EquipmentView> = [
    { title: 'Код', dataIndex: 'code', key: 'code', width: 170 },
    { title: 'Название', dataIndex: 'name', key: 'name', ellipsis: true },
    {
      title: 'Тип',
      dataIndex: 'kind',
      key: 'kind',
      width: 170,
      render: (kind: EquipmentKind) => <EquipmentKindTag kind={kind} />,
    },
    {
      title: 'Магазин',
      key: 'store',
      width: 180,
      ellipsis: true,
      render: (_, item) => storeNames.get(item.storeId) ?? item.storeId,
    },
    {
      title: 'Серийный №',
      dataIndex: 'serialNumber',
      key: 'serialNumber',
      width: 180,
      ellipsis: true,
      render: (serial?: string | null) => serial || '—',
    },
    {
      title: 'Гарантия до',
      dataIndex: 'warrantyUntil',
      key: 'warrantyUntil',
      width: 200,
      render: (value?: string | null) =>
        value ? (
          <Space size={4}>
            <span>{formatDate(value)}</span>
            {isWarrantyExpired(value) && <Tag color="red">Гарантия истекла</Tag>}
          </Space>
        ) : (
          '—'
        ),
    },
    {
      title: 'Статус',
      dataIndex: 'status',
      key: 'status',
      width: 170,
      render: (status: EquipmentStatus) => <EquipmentStatusTag status={status} />,
    },
    {
      title: 'Действия',
      key: 'actions',
      width: 210,
      render: (_, item) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => setFormTarget(item)}>
            Изменить
          </Button>
          <Popconfirm
            title={`Архивировать оборудование «${item.name}»`}
            description="Датчики оборудования не архивируются каскадно и останутся в справочнике. Действие необратимо."
            okText="Архивировать"
            cancelText="Отмена"
            okButtonProps={{ danger: true }}
            onConfirm={() => onArchive(item)}
          >
            <Button
              type="link"
              size="small"
              danger
              aria-label={`Архивировать оборудование ${item.code}`}
            >
              Архивировать
            </Button>
          </Popconfirm>
        </Space>
      ),
    },
  ];

  return (
    <Flex vertical gap={16}>
      <Typography.Title level={4} style={{ margin: 0 }}>
        Оборудование
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Оборудование
        </Button>
        {/* virtual={false}: объёмы справочников малы, реальные опции получают role=option. */}
        <Select<string>
          style={{ width: 220 }}
          placeholder="Магазин"
          allowClear
          virtual={false}
          options={storeOptions}
          value={filters.storeId}
          onChange={(value?: string) => applyFilters({ storeId: value })}
        />
        <Select<EquipmentStatus>
          style={{ width: 200 }}
          placeholder="Статус"
          allowClear
          virtual={false}
          options={STATUS_OPTIONS}
          value={filters.status}
          onChange={(value?: EquipmentStatus) => applyFilters({ status: value })}
        />
        <Input.Search
          style={{ width: 280 }}
          placeholder="Код, название, серийник или QR"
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
          title="Не удалось загрузить оборудование"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<EquipmentView>
          rowKey="id"
          columns={columns}
          dataSource={data?.content ?? []}
          loading={loading}
          scroll={{ x: 1200 }}
          pagination={{
            current: paging.page + 1,
            pageSize: paging.size,
            total: data?.totalElements ?? 0,
            pageSizeOptions: LIST_PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (total) => `Всего единиц оборудования: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Оборудование не найдено" /> }}
        />
      )}

      {formTarget && (
        <EquipmentFormModal
          equipment={formTarget === 'new' ? null : formTarget}
          stores={stores}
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

// Страница «Датчики» диспетчерской (issue W3-5): AntD Table на серверных данных
// GET /api/sensors. Фильтры storeId/equipmentId (каскад магазин → оборудование),
// серверная пагинация 20/50 и URL-sync через useSearchParams. Создание/редактирование —
// Modal+Form (каскад магазин → оборудование, kind свободной строкой, пороги с проверкой
// min < max). Архивация — Popconfirm (эндпоинт из W3-1, идемпотентна). Сортировка
// колонок не включается (sort в контракте не экспонирован).
import { Button, Empty, Flex, message, Popconfirm, Result, Select, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  archiveSensor,
  listEquipmentPage,
  listSensorsPage,
  listStores,
  DIRECTORY_PAGE_SIZE,
  type DirectoryStatus,
  type SensorView,
  type StoreView,
} from '../api';
import { DirectoryStatusTag, showProblem } from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { SensorFormModal } from './SensorFormModal';

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

/** Фильтры списка, живущие в URL (подмножество SensorListParams без page/size). */
interface SensorFilters {
  storeId?: string;
  equipmentId?: string;
}

/** Разбор фильтров из URL: мусор (не-UUID) игнорируется. */
function parseFilters(params: URLSearchParams): SensorFilters {
  const storeId = params.get('storeId');
  const equipmentId = params.get('equipmentId');
  return {
    storeId: storeId && UUID_RE.test(storeId) ? storeId : undefined,
    equipmentId: equipmentId && UUID_RE.test(equipmentId) ? equipmentId : undefined,
  };
}

function serializeFilters(filters: SensorFilters): Record<string, string | undefined> {
  return { storeId: filters.storeId, equipmentId: filters.equipmentId };
}

/** Пороги датчика: «min … max unit» (частичные границы — как есть). */
function formatThresholds(sensor: SensorView): string {
  const bounds: string[] = [];
  if (sensor.minValue != null) {
    bounds.push(String(sensor.minValue));
  }
  if (sensor.maxValue != null) {
    bounds.push(String(sensor.maxValue));
  }
  const range = bounds.length > 0 ? bounds.join(' … ') : '—';
  return sensor.unit ? `${range} ${sensor.unit}` : range;
}

export function SensorsPage() {
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const filters = useMemo(() => parseFilters(params), [params]);

  const query = useMemo(
    () => ({
      storeId: filters.storeId,
      equipmentId: filters.equipmentId,
      page: paging.page,
      size: paging.size,
    }),
    [filters, paging],
  );
  const { data, loading, loadFailed, reload } = usePagedList(listSensorsPage, query);

  // Справочники магазинов и оборудования для селектов и колонок (id → имя/код).
  const [stores, setStores] = useState<StoreView[]>([]);
  const [equipment, setEquipment] = useState<Array<{ id: string; storeId: string; code: string; name: string }>>([]);
  useEffect(() => {
    let cancelled = false;
    Promise.all([listStores(), listEquipmentPage({ page: 0, size: DIRECTORY_PAGE_SIZE })])
      .then(([storesPage, equipmentPage]) => {
        if (!cancelled) {
          setStores(storesPage.content);
          setEquipment(
            equipmentPage.content.map((item) => ({
              id: item.id,
              storeId: item.storeId,
              code: item.code,
              name: item.name,
            })),
          );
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

  const equipmentCodes = useMemo(
    () => new Map(equipment.map((item) => [item.id, item.code])),
    [equipment],
  );
  // Каскад фильтра: оборудование выбранного магазина (без магазина — всё оборудование).
  const equipmentOptions = useMemo(
    () =>
      equipment
        .filter((item) => !filters.storeId || item.storeId === filters.storeId)
        .map((item) => ({ value: item.id, label: `${item.name} (${item.code})` })),
    [equipment, filters.storeId],
  );

  const [formTarget, setFormTarget] = useState<SensorView | 'new' | null>(null);

  const applyFilters = (patch: Partial<SensorFilters>) => {
    const next = { ...filters, ...patch };
    setParams(buildListQuery(serializeFilters(next), { page: 0, size: paging.size }));
  };

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery(serializeFilters(filters), { page, size }));
  };

  const onArchive = (sensor: SensorView) => {
    void archiveSensor(sensor.id)
      .then(() => {
        message.success(`Датчик «${sensor.code}» архивирован`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const storeOptions = stores.map((store) => ({ value: store.id, label: store.name }));

  const columns: ColumnsType<SensorView> = [
    { title: 'Код', dataIndex: 'code', key: 'code', width: 200 },
    { title: 'Тип', dataIndex: 'kind', key: 'kind', width: 150 },
    {
      title: 'Единица',
      dataIndex: 'unit',
      key: 'unit',
      width: 100,
      render: (unit?: string | null) => unit || '—',
    },
    {
      title: 'Пороги',
      key: 'thresholds',
      width: 200,
      render: (_, sensor) => formatThresholds(sensor),
    },
    {
      title: 'Оборудование',
      key: 'equipment',
      width: 220,
      ellipsis: true,
      render: (_, sensor) => equipmentCodes.get(sensor.equipmentId) ?? sensor.equipmentId,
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
      render: (_, sensor) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => setFormTarget(sensor)}>
            Изменить
          </Button>
          <Popconfirm
            title={`Архивировать датчик «${sensor.code}»`}
            description="Действие необратимо."
            okText="Архивировать"
            cancelText="Отмена"
            okButtonProps={{ danger: true }}
            onConfirm={() => onArchive(sensor)}
          >
            <Button
              type="link"
              size="small"
              danger
              aria-label={`Архивировать датчик ${sensor.code}`}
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
        Датчики
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Датчик
        </Button>
        {/* virtual={false}: объёмы справочников малы, реальные опции получают role=option. */}
        <Select<string>
          style={{ width: 220 }}
          placeholder="Магазин"
          allowClear
          virtual={false}
          options={storeOptions}
          value={filters.storeId}
          onChange={(value?: string) => applyFilters({ storeId: value, equipmentId: undefined })}
        />
        <Select<string>
          style={{ width: 260 }}
          placeholder="Оборудование"
          allowClear
          virtual={false}
          options={equipmentOptions}
          value={filters.equipmentId}
          onChange={(value?: string) => applyFilters({ equipmentId: value })}
        />
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить датчики"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<SensorView>
          rowKey="id"
          columns={columns}
          dataSource={data?.content ?? []}
          loading={loading}
          scroll={{ x: 1100 }}
          pagination={{
            current: paging.page + 1,
            pageSize: paging.size,
            total: data?.totalElements ?? 0,
            pageSizeOptions: LIST_PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (total) => `Всего датчиков: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Датчики не найдены" /> }}
        />
      )}

      {formTarget && (
        <SensorFormModal
          sensor={formTarget === 'new' ? null : formTarget}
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

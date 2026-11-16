// Страница «Зоны обслуживания» диспетчерской (issue W3-3): AntD Table на серверных
// данных GET /api/service-zones, фильтр статуса, серверная пагинация 20/50 и
// URL-sync через useSearchParams. Создание/редактирование — Modal+Form (name +
// description), архивация — Popconfirm; ARCHIVED-строки видны с тегом. Поиск q не
// показывается: контракт /api/service-zones параметра q не имеет (в отличие от
// сетей), а фильтровать текущую страницу клиентом при серверной пагинации нельзя.
// Ролевой UI-гейтинг кнопок не делается: право записи решает бэк (прецедент W2 §7).
import {
  Button,
  Empty,
  Flex,
  message,
  Popconfirm,
  Result,
  Select,
  Space,
  Table,
  Typography,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  archiveServiceZone,
  listServiceZonesPage,
  type DirectoryStatus,
  type ServiceZoneListParams,
  type ServiceZoneView,
} from '../api';
import { DirectoryStatusTag, showProblem } from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { ServiceZoneFormModal } from './ServiceZoneFormModal';

const STATUS_VALUES = ['ACTIVE', 'ARCHIVED'] as const satisfies readonly DirectoryStatus[];
const STATUS_OPTIONS = STATUS_VALUES.map((value) => ({
  value,
  label: value === 'ACTIVE' ? 'Активна' : 'Архив',
}));

/** Разбор фильтра статуса из URL: неизвестное значение игнорируется. */
function parseStatus(params: URLSearchParams): DirectoryStatus | undefined {
  const raw = params.get('status');
  return STATUS_VALUES.find((value) => value === raw);
}

export function ServiceZonesPage() {
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const status = useMemo(() => parseStatus(params), [params]);
  const query = useMemo<ServiceZoneListParams>(
    () => ({ status, page: paging.page, size: paging.size }),
    [status, paging],
  );
  const { data, loading, loadFailed, reload } = usePagedList(listServiceZonesPage, query);

  // 'new' — создание, запись — редактирование; модал рендерится только при выборе.
  const [formTarget, setFormTarget] = useState<ServiceZoneView | 'new' | null>(null);

  /** Любое изменение фильтра сбрасывает на первую страницу (серверная пагинация). */
  const applyStatus = (next: DirectoryStatus | undefined) => {
    const filters = next ? { status: next } : {};
    setParams(buildListQuery(filters, { page: 0, size: paging.size }));
  };

  const applyPaging = (page: number, size: number) => {
    const filters = status ? { status } : {};
    setParams(buildListQuery(filters, { page, size }));
  };

  const onArchive = (zone: ServiceZoneView) => {
    void archiveServiceZone(zone.id)
      .then(() => {
        message.success(`Зона «${zone.name}» архивирована`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const columns: ColumnsType<ServiceZoneView> = [
    { title: 'Название', dataIndex: 'name', key: 'name', width: 220 },
    { title: 'Описание', dataIndex: 'description', key: 'description', ellipsis: true },
    {
      title: 'Статус',
      dataIndex: 'status',
      key: 'status',
      width: 120,
      render: (zoneStatus: DirectoryStatus) => <DirectoryStatusTag status={zoneStatus} />,
    },
    {
      title: 'Действия',
      key: 'actions',
      width: 210,
      render: (_, zone) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => setFormTarget(zone)}>
            Изменить
          </Button>
          <Popconfirm
            title={`Архивировать зону «${zone.name}»`}
            description="Действие необратимо."
            okText="Архивировать"
            cancelText="Отмена"
            okButtonProps={{ danger: true }}
            onConfirm={() => onArchive(zone)}
          >
            <Button type="link" size="small" danger aria-label={`Архивировать зону ${zone.name}`}>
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
        Зоны обслуживания
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Зона
        </Button>
        {/* virtual={false}: объёмы справочников малы, реальные опции получают role=option. */}
        <Select<DirectoryStatus>
          style={{ width: 160 }}
          placeholder="Статус"
          allowClear
          virtual={false}
          options={STATUS_OPTIONS}
          value={status}
          onChange={(value?: DirectoryStatus) => applyStatus(value)}
        />
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить зоны обслуживания"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<ServiceZoneView>
          rowKey="id"
          columns={columns}
          dataSource={data?.content ?? []}
          loading={loading}
          scroll={{ x: 900 }}
          pagination={{
            current: paging.page + 1,
            pageSize: paging.size,
            total: data?.totalElements ?? 0,
            pageSizeOptions: LIST_PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (total) => `Всего зон: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Зоны обслуживания не найдены" /> }}
        />
      )}

      {formTarget && (
        <ServiceZoneFormModal
          zone={formTarget === 'new' ? null : formTarget}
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

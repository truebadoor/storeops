// Страница «Сети» диспетчерской (issue W3-3): AntD Table на серверных данных
// GET /api/networks, фильтры status + q (серверный поиск по code/name), серверная
// пагинация 20/50 и URL-sync через useSearchParams — deep-link и F5 (ре-логин по
// ADR-8) возвращают список в то же состояние. Создание/редактирование — Modal+Form,
// архивация — Popconfirm; ARCHIVED-строки видны с тегом. Кнопки записи не гейтятся
// по ролям: право записи решает бэк (прецедент W2 §7), 403 → тост problem+json.
// Сортировка колонок не включается: sort в контракте не экспонирован (решение W3).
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
  archiveNetwork,
  listNetworksPage,
  type DirectoryStatus,
  type NetworkListParams,
  type NetworkView,
} from '../api';
import { DirectoryStatusTag, formatDateTime, showProblem } from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { NetworkFormModal } from './NetworkFormModal';

const STATUS_VALUES = ['ACTIVE', 'ARCHIVED'] as const satisfies readonly DirectoryStatus[];
const STATUS_OPTIONS = STATUS_VALUES.map((value) => ({
  value,
  label: value === 'ACTIVE' ? 'Активна' : 'Архив',
}));

/** Фильтры списка, живущие в URL (подмножество NetworkListParams без page/size). */
interface NetworkFilters {
  status?: DirectoryStatus;
  q?: string;
}

/** Разбор фильтров из URL: неизвестный статус и пустой q игнорируются. */
function parseFilters(params: URLSearchParams): NetworkFilters {
  const rawStatus = params.get('status');
  return {
    status: STATUS_VALUES.find((value) => value === rawStatus),
    q: params.get('q')?.trim() || undefined,
  };
}

function serializeFilters(filters: NetworkFilters): Record<string, string | undefined> {
  return { status: filters.status, q: filters.q };
}

export function NetworksPage() {
  const [params, setParams] = useSearchParams();
  // URL — единственный источник состояния: page/size и фильтры мемоизированы, чтобы
  // запрос уходил один раз на изменение location (а не на каждый рендер).
  const paging = useMemo(() => parseListPaging(params), [params]);
  const filters = useMemo(() => parseFilters(params), [params]);
  const query = useMemo<NetworkListParams>(
    () => ({ status: filters.status, q: filters.q, page: paging.page, size: paging.size }),
    [filters, paging],
  );
  const { data, loading, loadFailed, reload } = usePagedList(listNetworksPage, query);

  // 'new' — создание, запись — редактирование; модал рендерится только при выборе.
  const [formTarget, setFormTarget] = useState<NetworkView | 'new' | null>(null);

  // Черновик поиска: в URL попадает по Enter/кнопке поиска, внешние изменения синсятся.
  const [qDraft, setQDraft] = useState(filters.q ?? '');
  useEffect(() => {
    setQDraft(filters.q ?? '');
  }, [filters.q]);

  /** Любое изменение фильтра сбрасывает на первую страницу (серверная пагинация). */
  const applyFilters = (patch: Partial<NetworkFilters>) => {
    const next = { ...filters, ...patch };
    setParams(buildListQuery(serializeFilters(next), { page: 0, size: paging.size }));
  };

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery(serializeFilters(filters), { page, size }));
  };

  const onArchive = (network: NetworkView) => {
    void archiveNetwork(network.id)
      .then(() => {
        message.success(`Сеть «${network.name}» архивирована`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const columns: ColumnsType<NetworkView> = [
    { title: 'Код', dataIndex: 'code', key: 'code', width: 160 },
    { title: 'Название', dataIndex: 'name', key: 'name', ellipsis: true },
    {
      title: 'Статус',
      dataIndex: 'status',
      key: 'status',
      width: 120,
      render: (status: DirectoryStatus) => <DirectoryStatusTag status={status} />,
    },
    {
      title: 'Создан',
      dataIndex: 'createdAt',
      key: 'createdAt',
      width: 170,
      render: (createdAt: string) => formatDateTime(createdAt),
    },
    {
      title: 'Действия',
      key: 'actions',
      width: 210,
      render: (_, network) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => setFormTarget(network)}>
            Изменить
          </Button>
          <Popconfirm
            title={`Архивировать сеть «${network.name}»`}
            description="Действие необратимо."
            okText="Архивировать"
            cancelText="Отмена"
            okButtonProps={{ danger: true }}
            onConfirm={() => onArchive(network)}
          >
            <Button
              type="link"
              size="small"
              danger
              aria-label={`Архивировать сеть ${network.code}`}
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
        Сети
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Сеть
        </Button>
        {/* virtual={false}: объёмы справочников малы, реальные опции получают role=option. */}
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
          placeholder="Код или название"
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
          title="Не удалось загрузить сети"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<NetworkView>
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
            showTotal: (total) => `Всего сетей: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Сети не найдены" /> }}
        />
      )}

      {formTarget && (
        <NetworkFormModal
          network={formTarget === 'new' ? null : formTarget}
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

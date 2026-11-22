// Страница «Журнал аудита» кабинета /admin (issue W8-3): read-only AntD Table на
// серверных данных GET /api/audit (ADMIN/DISPATCHER/OPERATIONS_HEAD; кабинет в UI —
// только ADMIN), пагинация 20/50 и URL-sync на каркасе directoryList. Фильтры:
// entityType/action — Select по известным значениям (бэк сравнивает точно; новые
// типы событий страницу не ломают — таблица рендерит значение как есть), период
// from/to — RangePicker с showTime (dayjs → ISO). Записи пишет AuditWriter по всем
// outbox-событиям + логинам (план W8 §3); никаких мутаций.
import { Button, DatePicker, Empty, Flex, Result, Select, Table, Tooltip, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import dayjs, { type Dayjs } from 'dayjs';
import { useMemo } from 'react';
import { useSearchParams } from 'react-router';
import { listAuditEntries, type AuditEntryView } from '../api';
import { formatDateTime } from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';

/** Известные агрегаты/действия на момент W8 (план W8 §3) — только фильтры. */
const ENTITY_TYPES = ['auth', 'user', 'work_order', 'incident', 'act', 'pm_plan'] as const;
const ACTIONS = [
  'wo.created',
  'wo.assigned',
  'wo.reassigned',
  'wo.acknowledged',
  'wo.en_route',
  'wo.checkin',
  'wo.submitted',
  'wo.accepted',
  'wo.rejected',
  'wo.closed',
  'wo.cancelled',
  'wo.sla_breached',
  'wo.sla_escalated',
  'act.created',
  'act.confirmed',
  'incident.created',
  'pm.generated',
  'user.created',
  'user.updated',
  'login_success',
  'login_failure',
] as const;

const ENTITY_TYPE_OPTIONS = ENTITY_TYPES.map((value) => ({ value, label: value }));
const ACTION_OPTIONS = ACTIONS.map((value) => ({ value, label: value }));

/** payload (свободный объект) → компактный JSON или «—». */
function payloadText(entry: AuditEntryView): string {
  return entry.payload ? JSON.stringify(entry.payload) : '—';
}

export function AuditPage() {
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const entityTypeFilter = params.get('entityType') ?? undefined;
  const actionFilter = params.get('action') ?? undefined;
  const fromFilter = params.get('from') ?? undefined;
  const toFilter = params.get('to') ?? undefined;
  const query = useMemo(
    () => ({
      entityType: entityTypeFilter,
      action: actionFilter,
      from: fromFilter,
      to: toFilter,
      page: paging.page,
      size: paging.size,
    }),
    [entityTypeFilter, actionFilter, fromFilter, toFilter, paging],
  );
  const { data, loading, loadFailed, reload } = usePagedList(listAuditEntries, query);

  const range = useMemo<[Dayjs | null, Dayjs | null] | null>(() => {
    if (!fromFilter && !toFilter) {
      return null;
    }
    return [fromFilter ? dayjs(fromFilter) : null, toFilter ? dayjs(toFilter) : null];
  }, [fromFilter, toFilter]);

  const applyFilters = (filters: {
    entityType?: string;
    action?: string;
    from?: string;
    to?: string;
  }) => {
    setParams(
      buildListQuery(
        { entityType: filters.entityType, action: filters.action, from: filters.from, to: filters.to },
        { page: 0, size: paging.size },
      ),
    );
  };

  const columns: ColumnsType<AuditEntryView> = [
    {
      title: 'Время',
      dataIndex: 'occurredAt',
      key: 'occurredAt',
      width: 170,
      render: (occurredAt: string) => formatDateTime(occurredAt),
    },
    {
      title: 'Актор',
      dataIndex: 'actorUsername',
      key: 'actorUsername',
      width: 140,
      ellipsis: true,
      render: (actorUsername?: string | null) => actorUsername ?? '—',
    },
    { title: 'Действие', dataIndex: 'action', key: 'action', width: 160 },
    { title: 'Сущность', dataIndex: 'entityType', key: 'entityType', width: 120 },
    {
      title: 'ID сущности',
      dataIndex: 'entityId',
      key: 'entityId',
      width: 110,
      render: (entityId: AuditEntryView['entityId']) =>
        entityId ? (
          <Tooltip title={entityId}>
            <span>{entityId.slice(0, 8)}</span>
          </Tooltip>
        ) : (
          '—'
        ),
    },
    {
      title: 'Payload',
      dataIndex: 'payload',
      key: 'payload',
      ellipsis: { showTitle: false },
      render: (_payload: AuditEntryView['payload'], entry: AuditEntryView) => (
        <Tooltip title={payloadText(entry)} placement="topLeft">
          <span>{payloadText(entry)}</span>
        </Tooltip>
      ),
    },
  ];

  return (
    <Flex vertical gap={16}>
      <Typography.Title level={4} style={{ margin: 0 }}>
        Журнал аудита
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Select
          placeholder="Тип сущности"
          style={{ width: 180 }}
          options={ENTITY_TYPE_OPTIONS}
          value={entityTypeFilter}
          onChange={(value) => applyFilters({ entityType: value, action: actionFilter, from: fromFilter, to: toFilter })}
          allowClear
          virtual={false}
        />
        <Select
          placeholder="Действие"
          style={{ width: 200 }}
          options={ACTION_OPTIONS}
          value={actionFilter}
          onChange={(value) => applyFilters({ entityType: entityTypeFilter, action: value, from: fromFilter, to: toFilter })}
          allowClear
          showSearch
          optionFilterProp="label"
          virtual={false}
        />
        <DatePicker.RangePicker
          showTime
          placeholder={['С', 'По']}
          value={range}
          onChange={(dates) =>
            applyFilters({
              entityType: entityTypeFilter,
              action: actionFilter,
              from: dates?.[0]?.toISOString(),
              to: dates?.[1]?.toISOString(),
            })
          }
        />
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить журнал аудита"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<AuditEntryView>
          rowKey="id"
          columns={columns}
          dataSource={data?.content ?? []}
          loading={loading}
          scroll={{ x: 1000 }}
          pagination={{
            current: paging.page + 1,
            pageSize: paging.size,
            total: data?.totalElements ?? 0,
            pageSizeOptions: LIST_PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (total) => `Всего записей: ${total}`,
            onChange: (page, size) =>
              setParams(
                buildListQuery(
                  { entityType: entityTypeFilter, action: actionFilter, from: fromFilter, to: toFilter },
                  { page: page - 1, size },
                ),
              ),
          }}
          locale={{ emptyText: <Empty description="Записи не найдены" /> }}
        />
      )}
    </Flex>
  );
}

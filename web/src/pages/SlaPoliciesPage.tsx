// Страница «SLA-политики» диспетчерской (issue W3-7): AntD Table на серверных данных
// GET /api/sla-policies (код/название/приоритет/три порога в чч:мм/рабочие часы/статус),
// серверная пагинация 20/50 и URL-sync. Создание/редактирование — Modal+Form (пороги
// InputNumber ≥1, priority-селект, workingHours — JSON-объект). Архивация — Popconfirm;
// 409 при активных ППР-планах → тост problem+json (инстанция — бэк). Сортировка колонок
// не включается (sort в контракте не экспонирован).
import { Button, Empty, Flex, message, Popconfirm, Result, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  archiveSlaPolicy,
  listSlaPoliciesPage,
  type DirectoryStatus,
  type Priority,
  type SlaPolicyView,
} from '../api';
import { DirectoryStatusTag, PriorityTag, showProblem } from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { SlaPolicyFormModal } from './SlaPolicyFormModal';

/** Минуты → чч:мм (например, 90 → 01:30, 1440 → 24:00). */
function formatMinutes(minutes: number): string {
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  return `${String(hours).padStart(2, '0')}:${String(rest).padStart(2, '0')}`;
}

/** workingHours (свободный объект) → компактный JSON или «—». */
function formatWorkingHours(value?: Record<string, unknown> | null): string {
  return value ? JSON.stringify(value) : '—';
}

export function SlaPoliciesPage() {
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const query = useMemo(() => ({ page: paging.page, size: paging.size }), [paging]);
  const { data, loading, loadFailed, reload } = usePagedList(listSlaPoliciesPage, query);

  const [formTarget, setFormTarget] = useState<SlaPolicyView | 'new' | null>(null);

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery({}, { page, size }));
  };

  const onArchive = (policy: SlaPolicyView) => {
    void archiveSlaPolicy(policy.id)
      .then(() => {
        message.success(`SLA-политика «${policy.name}» архивирована`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const columns: ColumnsType<SlaPolicyView> = [
    { title: 'Код', dataIndex: 'code', key: 'code', width: 160 },
    { title: 'Название', dataIndex: 'name', key: 'name', ellipsis: true },
    {
      title: 'Приоритет',
      dataIndex: 'priority',
      key: 'priority',
      width: 120,
      render: (priority: Priority) => <PriorityTag priority={priority} />,
    },
    {
      title: 'Реакция',
      dataIndex: 'reactionMinutes',
      key: 'reactionMinutes',
      width: 100,
      render: (minutes: number) => formatMinutes(minutes),
    },
    {
      title: 'Прибытие',
      dataIndex: 'arrivalMinutes',
      key: 'arrivalMinutes',
      width: 100,
      render: (minutes: number) => formatMinutes(minutes),
    },
    {
      title: 'Устранение',
      dataIndex: 'resolutionMinutes',
      key: 'resolutionMinutes',
      width: 110,
      render: (minutes: number) => formatMinutes(minutes),
    },
    {
      title: 'Рабочие часы',
      dataIndex: 'workingHours',
      key: 'workingHours',
      width: 220,
      ellipsis: true,
      render: (value?: Record<string, unknown> | null) => formatWorkingHours(value),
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
      render: (_, policy) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => setFormTarget(policy)}>
            Изменить
          </Button>
          <Popconfirm
            title={`Архивировать SLA-политику «${policy.name}»`}
            description="Действие необратимо."
            okText="Архивировать"
            cancelText="Отмена"
            okButtonProps={{ danger: true }}
            onConfirm={() => onArchive(policy)}
          >
            <Button
              type="link"
              size="small"
              danger
              aria-label={`Архивировать SLA-политику ${policy.code}`}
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
        SLA-политики
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Политика
        </Button>
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить SLA-политики"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<SlaPolicyView>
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
            showTotal: (total) => `Всего SLA-политик: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="SLA-политики не найдены" /> }}
        />
      )}

      {formTarget && (
        <SlaPolicyFormModal
          policy={formTarget === 'new' ? null : formTarget}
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

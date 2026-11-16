// Страница «Подрядчики» диспетчерской (issue W3-6): AntD Table на серверных данных
// GET /api/contractors, серверная пагинация 20/50 и URL-sync (deep-link/F5). Создание/
// редактирование — Modal+Form (name*, inn* по паттерну ^[0-9]{10,12}$, phone/email/
// contactPerson). Архивация — Popconfirm; 409 при активных договорах → тост problem+json
// (решение W3 §7: кнопки не гейтить, финальная инстанция — бэк). Сортировка колонок не
// включается (sort в контракте не экспонирован).
import { Button, Empty, Flex, message, Popconfirm, Result, Space, Table, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  archiveContractor,
  listContractorsPage,
  type ContractorView,
  type DirectoryStatus,
} from '../api';
import { DirectoryStatusTag, showProblem } from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { ContractorFormModal } from './ContractorFormModal';

export function ContractorsPage() {
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const query = useMemo(() => ({ page: paging.page, size: paging.size }), [paging]);
  const { data, loading, loadFailed, reload } = usePagedList(listContractorsPage, query);

  const [formTarget, setFormTarget] = useState<ContractorView | 'new' | null>(null);

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery({}, { page, size }));
  };

  const onArchive = (contractor: ContractorView) => {
    void archiveContractor(contractor.id)
      .then(() => {
        message.success(`Подрядчик «${contractor.name}» архивирован`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const columns: ColumnsType<ContractorView> = [
    { title: 'Название', dataIndex: 'name', key: 'name', ellipsis: true },
    {
      title: 'ИНН',
      dataIndex: 'inn',
      key: 'inn',
      width: 150,
      render: (inn?: string | null) => inn || '—',
    },
    {
      title: 'Телефон',
      dataIndex: 'phone',
      key: 'phone',
      width: 180,
      render: (phone?: string | null) => phone || '—',
    },
    {
      title: 'Email',
      dataIndex: 'email',
      key: 'email',
      width: 220,
      ellipsis: true,
      render: (email?: string | null) => email || '—',
    },
    {
      title: 'Контактное лицо',
      dataIndex: 'contactPerson',
      key: 'contactPerson',
      width: 220,
      ellipsis: true,
      render: (person?: string | null) => person || '—',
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
      render: (_, contractor) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => setFormTarget(contractor)}>
            Изменить
          </Button>
          <Popconfirm
            title={`Архивировать подрядчика «${contractor.name}»`}
            description="Действие необратимо."
            okText="Архивировать"
            cancelText="Отмена"
            okButtonProps={{ danger: true }}
            onConfirm={() => onArchive(contractor)}
          >
            <Button
              type="link"
              size="small"
              danger
              aria-label={`Архивировать подрядчика ${contractor.name}`}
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
        Подрядчики
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Подрядчик
        </Button>
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить подрядчиков"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<ContractorView>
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
            showTotal: (total) => `Всего подрядчиков: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Подрядчики не найдены" /> }}
        />
      )}

      {formTarget && (
        <ContractorFormModal
          contractor={formTarget === 'new' ? null : formTarget}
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

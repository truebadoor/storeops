// Страница «ППР-планы» диспетчерской (issue W3-8): AntD Table на серверных данных
// GET /api/pm-plans (название/периодичность/equipmentKind/сеть/длительность/nextDueAt/
// isActive), серверная пагинация 20/50 и URL-sync. Создание/редактирование — Modal+Form
// (сеть/название/периодичность/тип оборудования/длительность/SLA/чек-лист Form.List/
// nextDueAt). «Сгенерировать наряды» — Popconfirm → POST generate (наряды origin=PM) →
// тост с количеством → переход к списку нарядов с фильтром origin=PM. Архивация плана.
// Сортировка колонок не включается (sort в контракте не экспонирован).
import { Button, Empty, Flex, message, Popconfirm, Result, Space, Table, Tag, Typography } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useState } from 'react';
import { useNavigate, useSearchParams } from 'react-router';
import {
  archivePmPlan,
  generatePmPlanWorkOrders,
  listNetworks,
  listPmPlansPage,
  listSlaPoliciesPage,
  DIRECTORY_PAGE_SIZE,
  type EquipmentKind,
  type NetworkView,
  type PmPlanView,
  type SlaPolicyView,
} from '../api';
import {
  formatDateTime,
  PmPlanKindTag,
  showProblem,
  EQUIPMENT_KIND_OPTIONS,
} from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { PmPlanFormModal } from './PmPlanFormModal';

const EQUIPMENT_KIND_LABELS = new Map(EQUIPMENT_KIND_OPTIONS.map((option) => [option.value, option.label]));

export function PmPlansPage() {
  const navigate = useNavigate();
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const query = useMemo(() => ({ page: paging.page, size: paging.size }), [paging]);
  const { data, loading, loadFailed, reload } = usePagedList(listPmPlansPage, query);

  // Справочники для колонки «сеть» и формы (сети/SLA-политики).
  const [networks, setNetworks] = useState<NetworkView[]>([]);
  const [slaPolicies, setSlaPolicies] = useState<SlaPolicyView[]>([]);
  useEffect(() => {
    let cancelled = false;
    Promise.all([listNetworks(), listSlaPoliciesPage({ page: 0, size: DIRECTORY_PAGE_SIZE })])
      .then(([networksPage, slaPage]) => {
        if (!cancelled) {
          setNetworks(networksPage.content);
          setSlaPolicies(slaPage.content);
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

  const networkNames = useMemo(() => new Map(networks.map((n) => [n.id, n.name])), [networks]);

  const [formTarget, setFormTarget] = useState<PmPlanView | 'new' | null>(null);

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery({}, { page, size }));
  };

  // Генерация: POST generate → тост с количеством → список нарядов с origin=PM.
  const onGenerate = (plan: PmPlanView) => {
    void generatePmPlanWorkOrders(plan.id)
      .then((orders) => {
        message.success(`Сгенерировано нарядов: ${orders.length}`);
        navigate('/dispatcher?origin=PM');
      })
      .catch((error: unknown) => showProblem(error));
  };

  const onArchive = (plan: PmPlanView) => {
    void archivePmPlan(plan.id)
      .then(() => {
        message.success(`План «${plan.name}» архивирован`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const columns: ColumnsType<PmPlanView> = [
    { title: 'Название', dataIndex: 'name', key: 'name', ellipsis: true },
    {
      title: 'Периодичность',
      dataIndex: 'kind',
      key: 'kind',
      width: 150,
      render: (kind: PmPlanView['kind']) => <PmPlanKindTag kind={kind} />,
    },
    {
      title: 'Тип оборудования',
      dataIndex: 'equipmentKind',
      key: 'equipmentKind',
      width: 170,
      render: (kind?: EquipmentKind | null) => (kind ? EQUIPMENT_KIND_LABELS.get(kind) ?? kind : '—'),
    },
    {
      title: 'Сеть',
      key: 'network',
      width: 160,
      ellipsis: true,
      render: (_, plan) => networkNames.get(plan.networkId) ?? plan.networkId,
    },
    {
      title: 'Длительность',
      dataIndex: 'durationHours',
      key: 'durationHours',
      width: 120,
      render: (hours: number) => `${hours} ч`,
    },
    {
      title: 'Следующая дата',
      dataIndex: 'nextDueAt',
      key: 'nextDueAt',
      width: 170,
      render: (value?: string | null) => (value ? formatDateTime(value) : '—'),
    },
    {
      title: 'Статус',
      dataIndex: 'isActive',
      key: 'isActive',
      width: 110,
      render: (isActive: boolean) => (
        <Tag color={isActive ? 'green' : 'default'}>{isActive ? 'Активен' : 'Архив'}</Tag>
      ),
    },
    {
      title: 'Действия',
      key: 'actions',
      width: 340,
      render: (_, plan) => (
        <Space size={4} wrap>
          <Button type="link" size="small" onClick={() => setFormTarget(plan)}>
            Изменить
          </Button>
          {plan.isActive && (
            <>
              <Popconfirm
                title={`Сгенерировать наряды по плану «${plan.name}»`}
                description="Будут созданы наряды origin=PM по активным магазинам сети. Действие идемпотентно."
                okText="Сгенерировать"
                cancelText="Отмена"
                onConfirm={() => onGenerate(plan)}
              >
                <Button
                  type="link"
                  size="small"
                  aria-label={`Сгенерировать наряды ${plan.name}`}
                >
                  Сгенерировать наряды
                </Button>
              </Popconfirm>
              <Popconfirm
                title={`Архивировать план «${plan.name}»`}
                description="Действие необратимо."
                okText="Архивировать"
                cancelText="Отмена"
                okButtonProps={{ danger: true }}
                onConfirm={() => onArchive(plan)}
              >
                <Button
                  type="link"
                  size="small"
                  danger
                  aria-label={`Архивировать план ${plan.name}`}
                >
                  Архивировать
                </Button>
              </Popconfirm>
            </>
          )}
        </Space>
      ),
    },
  ];

  return (
    <Flex vertical gap={16}>
      <Typography.Title level={4} style={{ margin: 0 }}>
        Планы ППР
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + План
        </Button>
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить планы ППР"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<PmPlanView>
          rowKey="id"
          columns={columns}
          dataSource={data?.content ?? []}
          loading={loading}
          scroll={{ x: 1300 }}
          pagination={{
            current: paging.page + 1,
            pageSize: paging.size,
            total: data?.totalElements ?? 0,
            pageSizeOptions: LIST_PAGE_SIZE_OPTIONS,
            showSizeChanger: true,
            showTotal: (total) => `Всего планов ППР: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Планы ППР не найдены" /> }}
        />
      )}

      {formTarget && (
        <PmPlanFormModal
          plan={formTarget === 'new' ? null : formTarget}
          networks={networks}
          slaPolicies={slaPolicies}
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

// Страница «Договоры» диспетчерской (issue W3-6): AntD Table на серверных данных
// GET /api/contracts (номер/подрядчик/сеть/срок/status-тег), серверная пагинация 20/50
// и URL-sync. Создание/редактирование — Modal+Form (подрядчик*, сеть*, номер*, срок
// с проверкой until > from, зоны multi-select). ЖЦ: «Активировать» — только из DRAFT
// (без зон — предупреждение до отправки; 409 → тост), «Расторгнуть» — из DRAFT/ACTIVE
// через Popconfirm. Ролевой UI-гейтинг кнопок не делается: право записи решает бэк
// (прецедент W2 §7), 403 → тост problem+json. Сортировка колонок не включается.
import {
  Button,
  Empty,
  Flex,
  message,
  Modal,
  Popconfirm,
  Result,
  Space,
  Table,
  Typography,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  activateContract,
  listContractors,
  listContractsPage,
  listNetworks,
  listServiceZonesPage,
  terminateContract,
  DIRECTORY_PAGE_SIZE,
  type ContractorView,
  type ContractView,
  type NetworkView,
  type ServiceZoneView,
} from '../api';
import { ContractStatusTag, formatDate, showProblem } from '../components';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { ContractFormModal } from './ContractFormModal';

export function ContractsPage() {
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const query = useMemo(() => ({ page: paging.page, size: paging.size }), [paging]);
  const { data, loading, loadFailed, reload } = usePagedList(listContractsPage, query);

  // Справочники для колонок «подрядчик»/«сеть» и формы (подрядчики/сети/зоны).
  const [contractors, setContractors] = useState<ContractorView[]>([]);
  const [networks, setNetworks] = useState<NetworkView[]>([]);
  const [zones, setZones] = useState<ServiceZoneView[]>([]);
  useEffect(() => {
    let cancelled = false;
    Promise.all([
      listContractors(),
      listNetworks(),
      listServiceZonesPage({ page: 0, size: DIRECTORY_PAGE_SIZE }),
    ])
      .then(([contractorsPage, networksPage, zonesPage]) => {
        if (!cancelled) {
          setContractors(contractorsPage.content);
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

  const contractorNames = useMemo(
    () => new Map(contractors.map((c) => [c.id, c.name])),
    [contractors],
  );
  const networkNames = useMemo(() => new Map(networks.map((n) => [n.id, n.name])), [networks]);

  const [formTarget, setFormTarget] = useState<ContractView | 'new' | null>(null);

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery({}, { page, size }));
  };

  // Активация — только из DRAFT; без зон предупреждаем до отправки (бэк всё равно 409).
  const onActivate = (contract: ContractView) => {
    if ((contract.zoneIds ?? []).length === 0) {
      Modal.confirm({
        title: 'Активация невозможна',
        content:
          'У договора не назначены зоны обслуживания. Сначала назначьте хотя бы одну зону.',
        okText: 'Понятно',
        cancelText: 'Отмена',
      });
      return;
    }
    void activateContract(contract.id)
      .then(() => {
        message.success(`Договор «${contract.number}» активирован`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const onTerminate = (contract: ContractView) => {
    void terminateContract(contract.id)
      .then(() => {
        message.success(`Договор «${contract.number}» расторгнут`);
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const columns: ColumnsType<ContractView> = [
    { title: 'Номер', dataIndex: 'number', key: 'number', width: 180 },
    {
      title: 'Подрядчик',
      key: 'contractor',
      width: 240,
      ellipsis: true,
      render: (_, contract) => contractorNames.get(contract.contractorId) ?? contract.contractorId,
    },
    {
      title: 'Сеть',
      key: 'network',
      width: 180,
      ellipsis: true,
      render: (_, contract) => networkNames.get(contract.networkId) ?? contract.networkId,
    },
    {
      title: 'Срок',
      key: 'term',
      width: 220,
      render: (_, contract) => `${formatDate(contract.validFrom)} — ${formatDate(contract.validUntil)}`,
    },
    {
      title: 'Статус',
      dataIndex: 'status',
      key: 'status',
      width: 130,
      render: (_, contract) => <ContractStatusTag status={contract.status} />,
    },
    {
      title: 'Действия',
      key: 'actions',
      width: 320,
      render: (_, contract) => (
        <Space size={4} wrap>
          <Button type="link" size="small" onClick={() => setFormTarget(contract)}>
            Изменить
          </Button>
          {contract.status === 'DRAFT' && (
            <Button type="link" size="small" onClick={() => onActivate(contract)}>
              Активировать
            </Button>
          )}
          {(contract.status === 'DRAFT' || contract.status === 'ACTIVE') && (
            <Popconfirm
              title={`Расторгнуть договор «${contract.number}»`}
              description="Действие необратимо."
              okText="Расторгнуть"
              cancelText="Отмена"
              okButtonProps={{ danger: true }}
              onConfirm={() => onTerminate(contract)}
            >
              <Button
                type="link"
                size="small"
                danger
                aria-label={`Расторгнуть договор ${contract.number}`}
              >
                Расторгнуть
              </Button>
            </Popconfirm>
          )}
        </Space>
      ),
    },
  ];

  return (
    <Flex vertical gap={16}>
      <Typography.Title level={4} style={{ margin: 0 }}>
        Договоры
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Договор
        </Button>
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить договоры"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<ContractView>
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
            showTotal: (total) => `Всего договоров: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Договоры не найдены" /> }}
        />
      )}

      {formTarget && (
        <ContractFormModal
          contract={formTarget === 'new' ? null : formTarget}
          contractors={contractors}
          networks={networks}
          zones={zones}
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

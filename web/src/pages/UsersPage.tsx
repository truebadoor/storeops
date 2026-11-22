// Страница «Пользователи» кабинета /admin (issue W8-2): AntD Table на серверных
// данных GET /api/users (правило бэка: ADMIN/DISPATCHER, CONTRACTOR_MANAGER — свои;
// кабинет в UI — только ADMIN, конфиг W1-4), фильтры role/isActive, пагинация 20/50
// и URL-sync на каркасе directoryList. Скоуп в колонке — названия по словарям
// сетей/магазинов/подрядчиков (size=100, пилотный масштаб; тихий фейл → короткий id).
// Создание/правка — UserFormModal (W8-2); блокировка/разблокировка — PATCH isActive
// (Popconfirm только на опасное «Заблокировать»; своей строке кнопка не показывается).
import { Button, Empty, Flex, Popconfirm, Result, Select, Space, Table, Tag, Typography, message } from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useState } from 'react';
import { useSearchParams } from 'react-router';
import {
  listContractorsPage,
  listNetworksPage,
  listStoresPage,
  listUsersPage,
  updateUser,
  type RoleName,
  type UserView,
} from '../api';
import { showProblem } from '../components';
import { useAuth } from '../app/authContext';
import {
  buildListQuery,
  LIST_PAGE_SIZE_OPTIONS,
  parseListPaging,
  usePagedList,
} from './directoryList';
import { ROLE_LABELS, type ScopeDictionaries } from './userUi';
import { UserFormModal } from './UserFormModal';

const EMPTY_DICTS: ScopeDictionaries = { networks: [], stores: [], contractors: [] };

const ROLE_OPTIONS = (Object.keys(ROLE_LABELS) as RoleName[]).map((role) => ({
  value: role,
  label: ROLE_LABELS[role],
}));
const ACTIVE_OPTIONS = [
  { value: 'true', label: 'Активен' },
  { value: 'false', label: 'Заблокирован' },
];

function scopePart(
  id: string | null | undefined,
  prefix: string,
  items: { id: string; name: string }[],
): string | null {
  if (!id) {
    return null;
  }
  return `${prefix}: ${items.find((item) => item.id === id)?.name ?? id.slice(0, 8)}`;
}

export function UsersPage() {
  const { user: currentUser } = useAuth();
  const [params, setParams] = useSearchParams();
  const paging = useMemo(() => parseListPaging(params), [params]);
  const roleFilter = params.get('role') ?? undefined;
  const isActiveFilter = params.get('isActive') ?? undefined; // 'true' | 'false'
  const query = useMemo(
    () => ({
      role: (roleFilter as RoleName) || undefined,
      isActive: isActiveFilter === 'true' ? true : isActiveFilter === 'false' ? false : undefined,
      page: paging.page,
      size: paging.size,
    }),
    [roleFilter, isActiveFilter, paging],
  );
  const { data, loading, loadFailed, reload } = usePagedList(listUsersPage, query);

  // Словари скоупов — один раз при монтировании; тихий фейл (в колонке короткий id)
  const [dicts, setDicts] = useState<ScopeDictionaries>(EMPTY_DICTS);
  useEffect(() => {
    let cancelled = false;
    void Promise.all([
      listNetworksPage({ size: 100 }),
      listStoresPage({ size: 100 }),
      listContractorsPage({ size: 100 }),
    ])
      .then(([networks, stores, contractors]) => {
        if (!cancelled) {
          setDicts({
            networks: networks.content,
            stores: stores.content,
            contractors: contractors.content,
          });
        }
      })
      .catch(() => undefined);
    return () => {
      cancelled = true;
    };
  }, []);

  const [formTarget, setFormTarget] = useState<UserView | 'new' | null>(null);

  const applyPaging = (page: number, size: number) => {
    setParams(buildListQuery({ role: roleFilter, isActive: isActiveFilter }, { page, size }));
  };

  const applyFilters = (role: string | undefined, isActive: string | undefined) => {
    setParams(buildListQuery({ role, isActive }, { page: 0, size: paging.size }));
  };

  const onToggleActive = (user: UserView, isActive: boolean) => {
    void updateUser(user.id, { isActive })
      .then((saved) => {
        message.success(
          isActive
            ? `Пользователь «${saved.username}» разблокирован`
            : `Пользователь «${saved.username}» заблокирован`,
        );
        reload();
      })
      .catch((error: unknown) => showProblem(error));
  };

  const columns: ColumnsType<UserView> = [
    { title: 'Логин', dataIndex: 'username', key: 'username', width: 160 },
    { title: 'ФИО', dataIndex: 'fullName', key: 'fullName', ellipsis: true },
    {
      title: 'Роли',
      dataIndex: 'roles',
      key: 'roles',
      width: 260,
      render: (roles: RoleName[]) => (
        <Space size={4} wrap>
          {roles.map((role) => (
            <Tag key={role}>{ROLE_LABELS[role] ?? role}</Tag>
          ))}
        </Space>
      ),
    },
    {
      title: 'Email',
      dataIndex: 'email',
      key: 'email',
      width: 200,
      ellipsis: true,
      render: (email?: string | null) => email ?? '—',
    },
    {
      title: 'Телефон',
      dataIndex: 'phone',
      key: 'phone',
      width: 160,
      ellipsis: true,
      render: (phone?: string | null) => phone ?? '—',
    },
    {
      title: 'Скоуп',
      key: 'scope',
      ellipsis: true,
      render: (_, user) => {
        const parts = [
          scopePart(user.networkId, 'Сеть', dicts.networks),
          scopePart(user.storeId, 'Магазин', dicts.stores),
          scopePart(user.contractorId, 'Подрядчик', dicts.contractors),
        ].filter((part): part is string => part !== null);
        return parts.length > 0 ? parts.join(' · ') : '—';
      },
    },
    {
      title: 'Активность',
      dataIndex: 'isActive',
      key: 'isActive',
      width: 120,
      render: (isActive: boolean) =>
        isActive ? <Tag color="green">Активен</Tag> : <Tag color="red">Заблокирован</Tag>,
    },
    {
      title: 'Действия',
      key: 'actions',
      width: 240,
      render: (_, user) => (
        <Space size={4}>
          <Button type="link" size="small" onClick={() => setFormTarget(user)}>
            Изменить
          </Button>
          {user.id !== currentUser?.id &&
            (user.isActive ? (
              <Popconfirm
                title={`Заблокировать пользователя «${user.username}»?`}
                description="Вход с этой учётной записью будет отклонён (уже выданный токен действует до истечения)."
                okText="Заблокировать"
                cancelText="Отмена"
                okButtonProps={{ danger: true }}
                onConfirm={() => onToggleActive(user, false)}
              >
                <Button type="link" size="small" danger aria-label={`Заблокировать ${user.username}`}>
                  Заблокировать
                </Button>
              </Popconfirm>
            ) : (
              <Button
                type="link"
                size="small"
                aria-label={`Разблокировать ${user.username}`}
                onClick={() => onToggleActive(user, true)}
              >
                Разблокировать
              </Button>
            ))}
        </Space>
      ),
    },
  ];

  return (
    <Flex vertical gap={16}>
      <Typography.Title level={4} style={{ margin: 0 }}>
        Пользователи
      </Typography.Title>

      <Flex gap={12} wrap="wrap" align="center">
        <Button type="primary" onClick={() => setFormTarget('new')}>
          + Пользователь
        </Button>
        <Select<RoleName>
          placeholder="Роль"
          style={{ width: 200 }}
          options={ROLE_OPTIONS}
          value={roleFilter as RoleName | undefined}
          onChange={(value) => applyFilters(value, isActiveFilter)}
          allowClear
          virtual={false}
        />
        <Select
          placeholder="Активность"
          style={{ width: 160 }}
          options={ACTIVE_OPTIONS}
          value={isActiveFilter}
          onChange={(value) => applyFilters(roleFilter, value)}
          allowClear
          virtual={false}
        />
        <Button onClick={() => setParams(new URLSearchParams())}>Сбросить</Button>
        <Button onClick={reload} disabled={loading}>
          Обновить
        </Button>
      </Flex>

      {loadFailed ? (
        <Result
          status="error"
          title="Не удалось загрузить пользователей"
          subTitle="Попробуйте повторить запрос."
          extra={
            <Button type="primary" onClick={reload}>
              Повторить
            </Button>
          }
        />
      ) : (
        <Table<UserView>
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
            showTotal: (total) => `Всего пользователей: ${total}`,
            onChange: (page, size) => applyPaging(page - 1, size),
          }}
          locale={{ emptyText: <Empty description="Пользователи не найдены" /> }}
        />
      )}

      {formTarget && (
        <UserFormModal
          user={formTarget === 'new' ? null : formTarget}
          dictionaries={dicts}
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

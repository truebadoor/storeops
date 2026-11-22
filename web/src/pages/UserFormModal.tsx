// Модал создания/редактирования пользователя кабинета /admin (issue W8-2):
// POST /api/users (ADMIN) или PATCH /api/users/{id}. Роли — Select multiple (≥1);
// инварианты скоупа повторяют валидацию агрегата (план W8 §3): CONTRACTOR_MANAGER/
// TECHNICIAN → contractorId, STORE_DIRECTOR → storeId, NETWORK_MANAGER → networkId
// (нарушение на бэке — 409, здесь — клиентская валидация). Пароль в правке пустой =
// «не менять» (сброс — явным вводом); PATCH аддитивный: отсутствующее поле бэк
// оставляет как есть, поэтому пустые email/phone/скоуп не отправляются.
import { Form, Input, Modal, Select, message } from 'antd';
import { useState } from 'react';
import {
  createUser,
  updateUser,
  type RoleName,
  type UserPatch,
  type UserUpsert,
  type UserView,
} from '../api';
import { applyProblemErrors } from '../components';
import { ROLE_LABELS, type ScopeDictionaries } from './userUi';

const ROLE_VALUES = Object.keys(ROLE_LABELS) as RoleName[];
const ROLE_OPTIONS = ROLE_VALUES.map((role) => ({ value: role, label: ROLE_LABELS[role] }));

interface UserFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  user: UserView | null;
  dictionaries: ScopeDictionaries;
  onClose: () => void;
  onSaved: (user: UserView) => void;
}

/** Значения формы; скоупы — id из словарей. */
interface UserFormValues {
  username?: string;
  password?: string;
  fullName?: string;
  email?: string;
  phone?: string;
  roles?: RoleName[];
  networkId?: string;
  storeId?: string;
  contractorId?: string;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = [
  'username',
  'password',
  'fullName',
  'email',
  'phone',
  'roles',
  'networkId',
  'storeId',
  'contractorId',
] as const;

/** Опции скоупа из словаря (value=id, label=название; поиск по названию). */
function scopeOptions(items: { id: string; name: string }[]): { value: string; label: string }[] {
  return items.map((item) => ({ value: item.id, label: item.name }));
}

export function UserFormModal({ user, dictionaries, onClose, onSaved }: UserFormModalProps) {
  const [form] = Form.useForm<UserFormValues>();
  const [submitting, setSubmitting] = useState(false);
  const editing = user !== null;

  const initialValues: UserFormValues = {
    username: user?.username ?? '',
    fullName: user?.fullName ?? '',
    email: user?.email ?? '',
    phone: user?.phone ?? '',
    roles: user?.roles ?? [],
    networkId: user?.networkId ?? undefined,
    storeId: user?.storeId ?? undefined,
    contractorId: user?.contractorId ?? undefined,
  };

  /** Инвариант агрегата: перечисленные роли требуют соответствующий скоуп (409 бэка — страховка). */
  const requireScope = (roles: RoleName[], messageText: string) => {
    return async (_: unknown, value: string | undefined): Promise<void> => {
      const selected: RoleName[] = form.getFieldValue('roles') ?? [];
      if (selected.some((role) => roles.includes(role)) && !value) {
        throw new Error(messageText);
      }
    };
  };

  const onFinish = (values: UserFormValues) => {
    const password = values.password?.trim();
    if (editing) {
      // PATCH аддитивный: пустое = не менять; пароль уходит только явным вводом.
      const request: UserPatch = {
        fullName: (values.fullName ?? '').trim(),
        email: values.email?.trim() || undefined,
        phone: values.phone?.trim() || undefined,
        roles: values.roles!,
        networkId: values.networkId || undefined,
        storeId: values.storeId || undefined,
        contractorId: values.contractorId || undefined,
        ...(password ? { password } : {}),
      };
      setSubmitting(true);
      updateUser(user!.id, request)
        .then((saved) => {
          message.success('Пользователь изменён');
          onSaved(saved);
        })
        .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
        .finally(() => setSubmitting(false));
      return;
    }
    const request: UserUpsert = {
      username: (values.username ?? '').trim(),
      password: password!,
      fullName: (values.fullName ?? '').trim(),
      email: values.email?.trim() || undefined,
      phone: values.phone?.trim() || undefined,
      roles: values.roles!,
      networkId: values.networkId || undefined,
      storeId: values.storeId || undefined,
      contractorId: values.contractorId || undefined,
    };
    setSubmitting(true);
    createUser(request)
      .then((saved) => {
        message.success('Пользователь создан');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? `Изменить пользователя: ${user!.username}` : 'Новый пользователь'}
      okText={editing ? 'Сохранить' : 'Создать'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" initialValues={initialValues} onFinish={onFinish}>
        <Form.Item
          name="username"
          label="Логин"
          rules={[
            { required: true, message: 'Логин обязателен' },
            { max: 64, message: 'Логин — не больше 64 символов' },
          ]}
        >
          <Input placeholder="Логин" autoComplete="off" disabled={editing} />
        </Form.Item>
        <Form.Item
          name="password"
          label={editing ? 'Новый пароль' : 'Пароль'}
          rules={[
            ...(editing ? [] : [{ required: true, message: 'Пароль обязателен' }]),
            // min 8 проверяется только для непустого значения — в правке пусто = «не менять»
            { min: 8, message: 'Пароль — минимум 8 символов' },
          ]}
        >
          <Input.Password
            placeholder={editing ? 'Оставить без изменений' : 'Пароль (минимум 8 символов)'}
            autoComplete="new-password"
          />
        </Form.Item>
        <Form.Item name="fullName" label="ФИО" rules={[{ required: true, message: 'ФИО обязательно' }]}>
          <Input placeholder="Фамилия Имя" />
        </Form.Item>
        <Form.Item name="email" label="Email" rules={[{ type: 'email', message: 'Некорректный email' }]}>
          <Input placeholder="user@storeops.ru" autoComplete="off" />
        </Form.Item>
        <Form.Item name="phone" label="Телефон">
          <Input placeholder="+7 (___) ___-__-__" autoComplete="off" />
        </Form.Item>
        <Form.Item
          name="roles"
          label="Роли"
          rules={[
            {
              validator: async (_, value: RoleName[] | undefined) => {
                if (!value || value.length === 0) {
                  throw new Error('Минимум одна роль');
                }
              },
            },
          ]}
        >
          <Select
            mode="multiple"
            placeholder="Роли"
            options={ROLE_OPTIONS}
            virtual={false}
            optionFilterProp="label"
          />
        </Form.Item>
        <Form.Item
          name="networkId"
          label="Сеть (скоуп NETWORK_MANAGER)"
          rules={[{ validator: requireScope(['NETWORK_MANAGER'], 'Роль «Менеджер сети» требует привязки к сети') }]}
        >
          <Select
            placeholder="Сеть"
            options={scopeOptions(dictionaries.networks)}
            virtual={false}
            showSearch
            optionFilterProp="label"
            allowClear
          />
        </Form.Item>
        <Form.Item
          name="storeId"
          label="Магазин (скоуп STORE_DIRECTOR)"
          rules={[{ validator: requireScope(['STORE_DIRECTOR'], 'Роль «Директор магазина» требует привязки к магазину') }]}
        >
          <Select
            placeholder="Магазин"
            options={scopeOptions(dictionaries.stores)}
            virtual={false}
            showSearch
            optionFilterProp="label"
            allowClear
          />
        </Form.Item>
        <Form.Item
          name="contractorId"
          label="Подрядчик (скоуп CONTRACTOR_MANAGER/TECHNICIAN)"
          rules={[
            { validator: requireScope(['CONTRACTOR_MANAGER', 'TECHNICIAN'], 'Роль «Менеджер подрядчика»/«Техник» требует привязки к подрядчику') },
          ]}
        >
          <Select
            placeholder="Подрядчик"
            options={scopeOptions(dictionaries.contractors)}
            virtual={false}
            showSearch
            optionFilterProp="label"
            allowClear
          />
        </Form.Item>
      </Form>
    </Modal>
  );
}

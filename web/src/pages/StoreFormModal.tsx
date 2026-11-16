// Модал создания/редактирования магазина (issue W3-4): POST /api/stores (ADMIN,
// NETWORK_MANAGER своей сети) или PATCH /api/stores/{id}. Обязательные поля
// контракта — networkId, code (≤32) и name; serviceZoneId/address/координаты —
// опциональны, timezone по умолчанию Europe/Moscow. Скоуп NETWORK_MANAGER: сеть
// предвыбрана и заблокирована (в справочнике сетей у него одна сеть).
// 400 → инлайн-ошибки полей (errors[] «поле: сообщение»), 403/409 → тост
// problem+json; форма не очищается. Успех → тост и onSaved (страница перечитывает
// список с сервера, а не правит его локально).
import { Form, Input, InputNumber, Modal, Select, message } from 'antd';
import { useState } from 'react';
import {
  createStore,
  updateStore,
  type NetworkView,
  type ServiceZoneView,
  type StoreUpsert,
  type StoreView,
} from '../api';
import { applyProblemErrors } from '../components';

interface StoreFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  store: StoreView | null;
  /** Справочники для селектов (сеть обязательна, зона опциональна). */
  networks: NetworkView[];
  zones: ServiceZoneView[];
  /** Скоуп сети NETWORK_MANAGER: сеть предвыбрана и заблокирована. */
  lockedNetworkId?: string;
  onClose: () => void;
  onSaved: (store: StoreView) => void;
}

/** Значения формы: опциональные поля могут отсутствовать. */
interface StoreFormValues {
  networkId: string;
  code: string;
  name: string;
  serviceZoneId?: string;
  address?: string;
  latitude?: number | null;
  longitude?: number | null;
  timezone?: string;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = [
  'networkId',
  'code',
  'name',
  'serviceZoneId',
  'address',
  'latitude',
  'longitude',
  'timezone',
] as const;

export function StoreFormModal({
  store,
  networks,
  zones,
  lockedNetworkId,
  onClose,
  onSaved,
}: StoreFormModalProps) {
  const [form] = Form.useForm<StoreFormValues>();
  const [submitting, setSubmitting] = useState(false);
  const editing = store !== null;

  const networkOptions = networks.map((network) => ({ value: network.id, label: network.name }));
  const zoneOptions = zones.map((zone) => ({ value: zone.id, label: zone.name }));

  const initialValues: StoreFormValues = {
    networkId: store?.networkId ?? lockedNetworkId ?? '',
    serviceZoneId: store?.serviceZoneId ?? undefined,
    code: store?.code ?? '',
    name: store?.name ?? '',
    address: store?.address ?? '',
    latitude: store?.latitude ?? undefined,
    longitude: store?.longitude ?? undefined,
    timezone: store?.timezone ?? 'Europe/Moscow',
  };

  const onFinish = (values: StoreFormValues) => {
    // Пустые опциональные поля не отправляются (undefined отбрасывается JSON-сериализацией);
    // бэк по умолчанию подставит Europe/Moscow, если timezone не задан.
    const request: StoreUpsert = {
      networkId: values.networkId,
      serviceZoneId: values.serviceZoneId ?? undefined,
      code: values.code.trim(),
      name: values.name.trim(),
      address: values.address?.trim() || undefined,
      latitude: values.latitude ?? undefined,
      longitude: values.longitude ?? undefined,
      timezone: values.timezone?.trim() || undefined,
    };
    setSubmitting(true);
    const result = store ? updateStore(store.id, request) : createStore(request);
    result
      .then((saved) => {
        message.success(editing ? 'Магазин изменён' : 'Магазин создан');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить магазин' : 'Новый магазин'}
      okText={editing ? 'Сохранить' : 'Создать'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form
        form={form}
        layout="vertical"
        initialValues={initialValues}
        onFinish={onFinish}
      >
        <Form.Item
          name="networkId"
          label="Сеть"
          rules={[{ required: true, message: 'Сеть обязательна' }]}
        >
          <Select
            placeholder="Выберите сеть"
            options={networkOptions}
            disabled={lockedNetworkId !== undefined}
            virtual={false}
          />
        </Form.Item>
        <Form.Item
          name="code"
          label="Код"
          rules={[
            { required: true, message: 'Код обязателен' },
            { max: 32, message: 'Код — не больше 32 символов' },
          ]}
        >
          <Input placeholder="Например: ALFA-005" />
        </Form.Item>
        <Form.Item
          name="name"
          label="Название"
          rules={[{ required: true, message: 'Название обязательно' }]}
        >
          <Input placeholder="Например: Альфа Ритейл — Пушкино" />
        </Form.Item>
        <Form.Item name="serviceZoneId" label="Зона обслуживания">
          <Select
            placeholder="Без зоны"
            options={zoneOptions}
            allowClear
            virtual={false}
          />
        </Form.Item>
        <Form.Item name="address" label="Адрес">
          <Input placeholder="г. Москва, ул. Тверская, 25" />
        </Form.Item>
        <Form.Item name="latitude" label="Широта">
          <InputNumber style={{ width: '100%' }} placeholder="55.751" />
        </Form.Item>
        <Form.Item name="longitude" label="Долгота">
          <InputNumber style={{ width: '100%' }} placeholder="37.618" />
        </Form.Item>
        <Form.Item name="timezone" label="Часовой пояс">
          <Input placeholder="Europe/Moscow" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

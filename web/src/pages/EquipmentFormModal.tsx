// Модал создания/редактирования оборудования (issue W3-5): POST /api/equipment
// (ADMIN, NETWORK_MANAGER) или PATCH /api/equipment/{id}. Обязательные поля
// контракта — storeId, code (≤64), name, kind (enum); model/serialNumber/qrCode —
// опциональны, installedAt/warrantyUntil — даты (DatePicker, формат ГГГГ-ММ-ДД).
// 400 → инлайн-ошибки полей, 403/409 → тост problem+json; форма не очищается.
import { DatePicker, Form, Input, Modal, Select, message } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useState } from 'react';
import {
  createEquipment,
  updateEquipment,
  type EquipmentKind,
  type EquipmentUpsert,
  type EquipmentView,
  type StoreView,
} from '../api';
import { applyProblemErrors, EQUIPMENT_KIND_OPTIONS } from '../components';

interface EquipmentFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  equipment: EquipmentView | null;
  /** Справочник магазинов для селекта (активные — создать можно только в активном). */
  stores: StoreView[];
  onClose: () => void;
  onSaved: (equipment: EquipmentView) => void;
}

/** Значения формы: даты — dayjs, опциональные поля могут отсутствовать. */
interface EquipmentFormValues {
  storeId?: string;
  code?: string;
  name?: string;
  kind?: EquipmentKind;
  model?: string;
  serialNumber?: string;
  qrCode?: string;
  installedAt?: Dayjs | null;
  warrantyUntil?: Dayjs | null;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = [
  'storeId',
  'code',
  'name',
  'kind',
  'model',
  'serialNumber',
  'qrCode',
  'installedAt',
  'warrantyUntil',
] as const;

const datePickerProps = { format: 'YYYY-MM-DD', style: { width: '100%' } } as const;

export function EquipmentFormModal({ equipment, stores, onClose, onSaved }: EquipmentFormModalProps) {
  const [form] = Form.useForm<EquipmentFormValues>();
  const [submitting, setSubmitting] = useState(false);
  const editing = equipment !== null;

  const storeOptions = stores.map((store) => ({ value: store.id, label: store.name }));

  const initialValues: EquipmentFormValues = {
    storeId: equipment?.storeId ?? '',
    code: equipment?.code ?? '',
    name: equipment?.name ?? '',
    kind: equipment?.kind,
    model: equipment?.model ?? '',
    serialNumber: equipment?.serialNumber ?? '',
    qrCode: equipment?.qrCode ?? '',
    installedAt: equipment?.installedAt ? dayjs(equipment.installedAt) : undefined,
    warrantyUntil: equipment?.warrantyUntil ? dayjs(equipment.warrantyUntil) : undefined,
  };

  const onFinish = (values: EquipmentFormValues) => {
    // Валидация гарантирует обязательные поля; пустые опциональные не отправляются.
    const request: EquipmentUpsert = {
      storeId: values.storeId!,
      code: (values.code ?? '').trim(),
      name: (values.name ?? '').trim(),
      kind: values.kind!,
      model: values.model?.trim() || undefined,
      serialNumber: values.serialNumber?.trim() || undefined,
      qrCode: values.qrCode?.trim() || undefined,
      installedAt: values.installedAt ? values.installedAt.format('YYYY-MM-DD') : undefined,
      warrantyUntil: values.warrantyUntil ? values.warrantyUntil.format('YYYY-MM-DD') : undefined,
    };
    setSubmitting(true);
    const result = equipment ? updateEquipment(equipment.id, request) : createEquipment(request);
    result
      .then((saved) => {
        message.success(editing ? 'Оборудование изменено' : 'Оборудование создано');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить оборудование' : 'Новое оборудование'}
      okText={editing ? 'Сохранить' : 'Создать'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" initialValues={initialValues} onFinish={onFinish}>
        <Form.Item
          name="storeId"
          label="Магазин"
          rules={[{ required: true, message: 'Магазин обязателен' }]}
        >
          <Select
            placeholder="Выберите магазин"
            options={storeOptions}
            virtual={false}
            showSearch
            optionFilterProp="label"
          />
        </Form.Item>
        <Form.Item
          name="code"
          label="Код"
          rules={[
            { required: true, message: 'Код обязателен' },
            { max: 64, message: 'Код — не больше 64 символов' },
          ]}
        >
          <Input placeholder="Например: ALFA-001-RF-01" />
        </Form.Item>
        <Form.Item
          name="name"
          label="Название"
          rules={[{ required: true, message: 'Название обязательно' }]}
        >
          <Input placeholder="Например: Морозильный ларь" />
        </Form.Item>
        <Form.Item
          name="kind"
          label="Тип"
          rules={[{ required: true, message: 'Тип обязателен' }]}
        >
          <Select placeholder="Выберите тип" options={EQUIPMENT_KIND_OPTIONS} virtual={false} />
        </Form.Item>
        <Form.Item name="model" label="Модель">
          <Input placeholder="Например: Polair МШ-150" />
        </Form.Item>
        <Form.Item name="serialNumber" label="Серийный номер">
          <Input placeholder="Например: SN-ALFA001-RF01" />
        </Form.Item>
        <Form.Item name="qrCode" label="QR-код">
          <Input placeholder="Например: QR-ALFA-001-RF-01" />
        </Form.Item>
        <Form.Item name="installedAt" label="Дата установки">
          <DatePicker {...datePickerProps} placeholder="дд.мм.гггг" />
        </Form.Item>
        <Form.Item name="warrantyUntil" label="Гарантия до">
          <DatePicker {...datePickerProps} placeholder="дд.мм.гггг" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

// Модал создания/редактирования датчика (issue W3-5): POST /api/sensors
// (ADMIN, NETWORK_MANAGER) или PATCH /api/sensors/{id}. Каскад магазин → оборудование
// (образец W2-5): смена магазина чистит выбор оборудования. kind — свободная строка
// (не enum). Пороги minValue/maxValue — InputNumber с валидацией min < max.
// 400 → инлайн-ошибки полей, 403/409 → тост problem+json; форма не очищается.
import { Form, Input, InputNumber, Modal, Select, message } from 'antd';
import { useEffect, useRef, useState } from 'react';
import {
  createSensor,
  listEquipment,
  updateSensor,
  type EquipmentView,
  type SensorUpsert,
  type SensorView,
  type StoreView,
} from '../api';
import { applyProblemErrors, showProblem } from '../components';

interface SensorFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  sensor: SensorView | null;
  /** Справочник магазинов для селекта. */
  stores: StoreView[];
  onClose: () => void;
  onSaved: (sensor: SensorView) => void;
}

/** Значения формы: пороги — number|null, опциональные поля могут отсутствовать. */
interface SensorFormValues {
  storeId?: string;
  equipmentId?: string;
  code?: string;
  kind?: string;
  unit?: string;
  minValue?: number | null;
  maxValue?: number | null;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = [
  'storeId',
  'equipmentId',
  'code',
  'kind',
  'unit',
  'minValue',
  'maxValue',
] as const;

export function SensorFormModal({ sensor, stores, onClose, onSaved }: SensorFormModalProps) {
  const [form] = Form.useForm<SensorFormValues>();
  const [equipment, setEquipment] = useState<EquipmentView[]>([]);
  const [equipmentLoading, setEquipmentLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const editing = sensor !== null;
  const storeId = Form.useWatch('storeId', form);
  // Чтобы при первичном рендере (редактирование) не чистить equipmentId, а чистить
  // только при реальной смене магазина пользователем. Стартуем с магазина записи:
  // useWatch на первом рендере возвращает undefined, и без этого правка «сбросила» бы
  // equipmentId при первой же загрузке оборудования.
  const prevStoreIdRef = useRef<string | undefined>(sensor?.storeId);

  const storeOptions = stores.map((store) => ({ value: store.id, label: store.name }));

  // Каскад: оборудование выбранного магазина; смена магазина чистит выбор.
  useEffect(() => {
    if (!storeId) {
      setEquipment([]);
      return;
    }
    let cancelled = false;
    setEquipmentLoading(true);
    listEquipment(storeId)
      .then((page) => {
        if (!cancelled) {
          setEquipment(page.content);
        }
      })
      .catch((error: unknown) => {
        if (!cancelled) {
          showProblem(error);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setEquipmentLoading(false);
        }
      });
    if (prevStoreIdRef.current !== storeId) {
      form.setFieldValue('equipmentId', undefined);
    }
    prevStoreIdRef.current = storeId;
    return () => {
      cancelled = true;
    };
  }, [storeId, form]);

  const initialValues: SensorFormValues = {
    storeId: sensor?.storeId ?? '',
    equipmentId: sensor?.equipmentId,
    code: sensor?.code ?? '',
    kind: sensor?.kind ?? '',
    unit: sensor?.unit ?? '',
    minValue: sensor?.minValue ?? undefined,
    maxValue: sensor?.maxValue ?? undefined,
  };

  const onFinish = (values: SensorFormValues) => {
    // Валидация гарантирует обязательные поля; пустые опциональные не отправляются.
    const request: SensorUpsert = {
      equipmentId: values.equipmentId!,
      storeId: values.storeId!,
      code: (values.code ?? '').trim(),
      kind: (values.kind ?? '').trim(),
      unit: values.unit?.trim() || undefined,
      minValue: values.minValue ?? undefined,
      maxValue: values.maxValue ?? undefined,
    };
    setSubmitting(true);
    const result = sensor ? updateSensor(sensor.id, request) : createSensor(request);
    result
      .then((saved) => {
        message.success(editing ? 'Датчик изменён' : 'Датчик создан');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить датчик' : 'Новый датчик'}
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
          name="equipmentId"
          label="Оборудование"
          extra="Каскад по выбранному магазину."
          rules={[{ required: true, message: 'Оборудование обязательно' }]}
        >
          <Select
            placeholder={storeId ? 'Выберите оборудование' : 'Сначала выберите магазин'}
            virtual={false}
            loading={equipmentLoading}
            showSearch
            optionFilterProp="label"
            options={equipment.map((item) => ({ value: item.id, label: `${item.name} (${item.code})` }))}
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
          <Input placeholder="Например: ALFA-001-RF-01-T1" />
        </Form.Item>
        <Form.Item
          name="kind"
          label="Тип"
          extra="Свободная строка (например: TEMPERATURE)."
          rules={[{ required: true, message: 'Тип обязателен' }]}
        >
          <Input placeholder="Например: TEMPERATURE" />
        </Form.Item>
        <Form.Item name="unit" label="Единица измерения">
          <Input placeholder="Например: °C" />
        </Form.Item>
        <Form.Item name="minValue" label="Минимум">
          <InputNumber style={{ width: '100%' }} placeholder="Например: -20" />
        </Form.Item>
        <Form.Item
          name="maxValue"
          label="Максимум"
          dependencies={['minValue']}
          rules={[
            {
              validator: async (_, value: number | null | undefined) => {
                const min = form.getFieldValue('minValue') as number | null | undefined;
                if (value != null && min != null && value <= min) {
                  throw new Error('Максимум должен быть больше минимума');
                }
              },
            },
          ]}
        >
          <InputNumber style={{ width: '100%' }} placeholder="Например: -16" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

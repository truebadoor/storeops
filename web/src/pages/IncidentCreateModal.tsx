// Модал регистрации инцидента с авто-нарядом (issue W2-5): POST /api/incidents —
// бэк создаёт наряд (origin=INCIDENT, NEW) и возвращает workOrderId. Форма:
// магазин (обязателен) → оборудование каскадом по магазину (опционально), категория
// ≤64 (обязательна), приоритет (обязателен), описание (обязательна). 201 → тост с
// номером авто-наряда → переход на его карточку (onCreated). 400 → инлайн-ошибки
// полей из problem+json (механизм W1-2: errors — массив «поле: сообщение»; ApiError
// уже распарсен в problem.ts), форма не очищается.
import { Form, Input, Modal, Select, message } from 'antd';
import { useEffect, useState } from 'react';
import {
  createIncident,
  getWorkOrder,
  isApiError,
  listEquipment,
  listStores,
  type EquipmentView,
  type IncidentCreate,
  type Priority,
  type StoreView,
} from '../api';
import { showProblem } from '../components';

const PRIORITY_OPTIONS: Array<{ value: Priority; label: string }> = [
  { value: 'LOW', label: 'Низкий' },
  { value: 'MEDIUM', label: 'Средний' },
  { value: 'HIGH', label: 'Высокий' },
  { value: 'CRITICAL', label: 'Критический' },
];

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = ['storeId', 'equipmentId', 'category', 'priority', 'description'];

/** Инлайн-ошибки полей из ApiError.errors (W1-2); поля не из формы → общий тост. */
function applyProblemErrors(
  form: ReturnType<typeof Form.useForm>[0],
  error: unknown,
): void {
  if (!isApiError(error) || error.errors.length === 0) {
    showProblem(error);
    return;
  }
  const mapped = error.errors
    .map((line) => {
      const sep = line.indexOf(':');
      const name = sep > 0 ? line.slice(0, sep).trim() : '';
      return { name, errors: [sep > 0 ? line.slice(sep + 1).trim() : line] };
    })
    .filter((item) => FORM_FIELDS.includes(item.name));
  if (mapped.length === 0) {
    showProblem(error);
    return;
  }
  form.setFields(mapped);
}

interface IncidentCreateModalProps {
  onClose: () => void;
  /** id авто-наряда из ответа 201 — страница делает переход на карточку. */
  onCreated: (workOrderId: string) => void;
}

export function IncidentCreateModal({ onClose, onCreated }: IncidentCreateModalProps) {
  const [form] = Form.useForm();
  const [stores, setStores] = useState<StoreView[]>([]);
  const [equipment, setEquipment] = useState<EquipmentView[]>([]);
  const [equipmentLoading, setEquipmentLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const storeId = Form.useWatch('storeId', form);

  useEffect(() => {
    let cancelled = false;
    listStores()
      .then((page) => {
        if (!cancelled) {
          setStores(page.content.filter((s) => s.status === 'ACTIVE'));
        }
      })
      .catch((error) => showProblem(error));
    return () => {
      cancelled = true;
    };
  }, []);

  // Каскад: оборудование магазина; смена магазина чистит выбор.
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
          setEquipment(page.content.filter((e) => e.status === 'ACTIVE'));
        }
      })
      .catch((error) => {
        if (!cancelled) {
          showProblem(error);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setEquipmentLoading(false);
        }
      });
    form.setFieldValue('equipmentId', undefined);
    return () => {
      cancelled = true;
    };
  }, [storeId, form]);

  const onFinish = (values: IncidentCreate) => {
    setSubmitting(true);
    createIncident({
      storeId: values.storeId,
      equipmentId: values.equipmentId || undefined,
      category: (values.category ?? '').trim(),
      priority: values.priority,
      description: (values.description ?? '').trim(),
    })
      .then(async (incident) => {
        // Номер авто-наряда для тоста — дозапрос карточки; сбой некритичен (переход всё равно идёт).
        let toastText = 'Инцидент создан, наряд создан автоматически';
        try {
          const order = await getWorkOrder(incident.workOrderId ?? '');
          toastText = `Инцидент создан, наряд ${order.number}`;
        } catch {
          /* номер не получили — общий текст */
        }
        message.success(toastText);
        form.resetFields();
        onCreated(incident.workOrderId ?? '');
      })
      .catch((error) => applyProblemErrors(form, error))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title="Регистрация инцидента"
      okText="Создать инцидент"
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={onFinish}>
        <Form.Item
          name="storeId"
          label="Магазин"
          rules={[{ required: true, message: 'Магазин обязателен' }]}
        >
          <Select
            placeholder="Выберите магазин"
            virtual={false}
            showSearch
            optionFilterProp="label"
            options={stores.map((s) => ({ value: s.id, label: s.name }))}
          />
        </Form.Item>
        <Form.Item
          name="equipmentId"
          label="Оборудование (опционально)"
          extra="Каскад по выбранному магазину."
        >
          <Select
            placeholder={storeId ? 'Выберите оборудование' : 'Сначала выберите магазин'}
            virtual={false}
            loading={equipmentLoading}
            allowClear
            showSearch
            optionFilterProp="label"
            options={equipment.map((e) => ({ value: e.id, label: `${e.name} (${e.code})` }))}
          />
        </Form.Item>
        <Form.Item
          name="category"
          label="Категория"
          rules={[
            { required: true, message: 'Категория обязательна' },
            { max: 64, message: 'Категория — не больше 64 символов' },
          ]}
        >
          <Input placeholder="Например: Холодильное оборудование" />
        </Form.Item>
        <Form.Item
          name="priority"
          label="Приоритет"
          rules={[{ required: true, message: 'Приоритет обязателен' }]}
        >
          <Select placeholder="Выберите приоритет" virtual={false} options={PRIORITY_OPTIONS} />
        </Form.Item>
        <Form.Item
          name="description"
          label="Описание"
          rules={[{ required: true, message: 'Описание обязательно' }]}
        >
          <Input.TextArea rows={3} placeholder="Что произошло" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

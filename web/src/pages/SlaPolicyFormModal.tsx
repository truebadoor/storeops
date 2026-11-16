// Модал создания/редактирования SLA-политики (issue W3-7): POST /api/sla-policies
// (ADMIN) или PATCH /api/sla-policies/{id}. Обязательные поля — code (≤32), name,
// priority (LOW/MEDIUM/HIGH/CRITICAL), reactionMinutes/arrivalMinutes/resolutionMinutes
// (целые ≥1). workingHours — свободный объект (additionalProperties: true в openapi);
// редактор минимальный: JSON-объект в textarea (пусто → не отправляется).
// 400 → инлайн-ошибки полей, 403/409 → тост problem+json; форма не очищается.
import { Form, Input, InputNumber, Modal, Select, message } from 'antd';
import { useState } from 'react';
import {
  createSlaPolicy,
  updateSlaPolicy,
  type Priority,
  type SlaPolicyUpsert,
  type SlaPolicyView,
} from '../api';
import { applyProblemErrors, PRIORITY_TAGS } from '../components';

interface SlaPolicyFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  policy: SlaPolicyView | null;
  onClose: () => void;
  onSaved: (policy: SlaPolicyView) => void;
}

/** Значения формы: пороги — number|null, workingHours — текст JSON. */
interface SlaPolicyFormValues {
  code?: string;
  name?: string;
  priority?: Priority;
  reactionMinutes?: number | null;
  arrivalMinutes?: number | null;
  resolutionMinutes?: number | null;
  workingHours?: string;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = [
  'code',
  'name',
  'priority',
  'reactionMinutes',
  'arrivalMinutes',
  'resolutionMinutes',
  'workingHours',
] as const;

const PRIORITY_VALUES: Priority[] = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'];
const PRIORITY_OPTIONS = PRIORITY_VALUES.map((value) => ({ value, label: PRIORITY_TAGS[value].label }));

/** Пустой/некорректный JSON не должен уходить на бэк (валидируется правилом поля). */
function parseWorkingHours(text?: string): Record<string, unknown> | undefined {
  if (!text || !text.trim()) {
    return undefined;
  }
  return JSON.parse(text) as Record<string, unknown>;
}

export function SlaPolicyFormModal({ policy, onClose, onSaved }: SlaPolicyFormModalProps) {
  const [form] = Form.useForm<SlaPolicyFormValues>();
  const [submitting, setSubmitting] = useState(false);
  const editing = policy !== null;

  const initialValues: SlaPolicyFormValues = {
    code: policy?.code ?? '',
    name: policy?.name ?? '',
    priority: policy?.priority,
    reactionMinutes: policy?.reactionMinutes,
    arrivalMinutes: policy?.arrivalMinutes,
    resolutionMinutes: policy?.resolutionMinutes,
    workingHours: policy?.workingHours ? JSON.stringify(policy.workingHours, null, 2) : '',
  };

  const onFinish = (values: SlaPolicyFormValues) => {
    const request: SlaPolicyUpsert = {
      code: (values.code ?? '').trim(),
      name: (values.name ?? '').trim(),
      priority: values.priority!,
      reactionMinutes: values.reactionMinutes!,
      arrivalMinutes: values.arrivalMinutes!,
      resolutionMinutes: values.resolutionMinutes!,
      workingHours: parseWorkingHours(values.workingHours),
    };
    setSubmitting(true);
    const result = policy ? updateSlaPolicy(policy.id, request) : createSlaPolicy(request);
    result
      .then((saved) => {
        message.success(editing ? 'SLA-политика изменена' : 'SLA-политика создана');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить SLA-политику' : 'Новая SLA-политика'}
      okText={editing ? 'Сохранить' : 'Создать'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" initialValues={initialValues} onFinish={onFinish}>
        <Form.Item
          name="code"
          label="Код"
          rules={[
            { required: true, message: 'Код обязателен' },
            { max: 32, message: 'Код — не больше 32 символов' },
          ]}
        >
          <Input placeholder="Например: SLA-HIGH" />
        </Form.Item>
        <Form.Item
          name="name"
          label="Название"
          rules={[{ required: true, message: 'Название обязательно' }]}
        >
          <Input placeholder="Например: Высокий (реакция 30м / прибытие 2ч / устранение 8ч)" />
        </Form.Item>
        <Form.Item
          name="priority"
          label="Приоритет"
          rules={[{ required: true, message: 'Приоритет обязателен' }]}
        >
          <Select placeholder="Выберите приоритет" options={PRIORITY_OPTIONS} virtual={false} />
        </Form.Item>
        <Form.Item
          name="reactionMinutes"
          label="Реакция (мин)"
          rules={[
            { required: true, message: 'Время реакции обязательно' },
            { type: 'number', min: 1, message: 'Не меньше 1' },
          ]}
        >
          <InputNumber precision={0} style={{ width: '100%' }} placeholder="15" />
        </Form.Item>
        <Form.Item
          name="arrivalMinutes"
          label="Прибытие (мин)"
          rules={[
            { required: true, message: 'Время прибытия обязательно' },
            { type: 'number', min: 1, message: 'Не меньше 1' },
          ]}
        >
          <InputNumber precision={0} style={{ width: '100%' }} placeholder="60" />
        </Form.Item>
        <Form.Item
          name="resolutionMinutes"
          label="Устранение (мин)"
          rules={[
            { required: true, message: 'Время устранения обязательно' },
            { type: 'number', min: 1, message: 'Не меньше 1' },
          ]}
        >
          <InputNumber precision={0} style={{ width: '100%' }} placeholder="240" />
        </Form.Item>
        <Form.Item
          name="workingHours"
          label="Рабочие часы"
          extra="Необязательно. Свободный JSON-объект (например, расписание)."
          rules={[
            {
              validator: async (_, value: string | undefined) => {
                if (!value || !value.trim()) {
                  return;
                }
                let parsed: unknown;
                try {
                  parsed = JSON.parse(value);
                } catch {
                  throw new Error('Некорректный JSON');
                }
                if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
                  throw new Error('Ожидается JSON-объект');
                }
              },
            },
          ]}
        >
          <Input.TextArea rows={4} placeholder='{"days":["MO","TU","WE","TH","FR"],"from":"09:00","to":"18:00"}' />
        </Form.Item>
      </Form>
    </Modal>
  );
}

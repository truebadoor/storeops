// Модал создания/редактирования плана ППР (issue W3-8): POST /api/pm-plans
// (DISPATCHER/ADMIN/OPERATIONS_HEAD) или PATCH /api/pm-plans/{id}. Обязательные поля —
// networkId, name, kind (MONTHLY/QUARTERLY/SEMI_ANNUAL/ANNUAL/CUSTOM); остальные
// (equipmentKind, description, durationHours=2, slaPolicyId, checklistTemplate,
// nextDueAt) — опциональны. Чек-лист — Form.List [{id, label}]. nextDueAt — datetime
// (DatePicker showTime). 400 → инлайн-ошибки полей, 403/409 → тост problem+json.
import { Button, DatePicker, Form, Input, InputNumber, Modal, Select, message } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useState } from 'react';
import {
  createPmPlan,
  updatePmPlan,
  type EquipmentKind,
  type NetworkView,
  type PmPlanKind,
  type PmPlanUpsert,
  type PmPlanView,
  type SlaPolicyView,
} from '../api';
import { applyProblemErrors, EQUIPMENT_KIND_OPTIONS, PM_PLAN_KIND_OPTIONS } from '../components';

interface PmPlanFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  plan: PmPlanView | null;
  networks: NetworkView[];
  slaPolicies: SlaPolicyView[];
  onClose: () => void;
  onSaved: (plan: PmPlanView) => void;
}

/** Значения формы: дата — dayjs, чек-лист — массив пунктов. */
interface PmPlanFormValues {
  networkId?: string;
  name?: string;
  kind?: PmPlanKind;
  equipmentKind?: EquipmentKind;
  description?: string;
  durationHours?: number;
  slaPolicyId?: string;
  checklistTemplate?: Array<{ id?: string; label?: string }>;
  nextDueAt?: Dayjs;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = [
  'networkId',
  'name',
  'kind',
  'equipmentKind',
  'description',
  'durationHours',
  'slaPolicyId',
  'checklistTemplate',
  'nextDueAt',
] as const;

const datePickerProps = { showTime: true, format: 'YYYY-MM-DD HH:mm', style: { width: '100%' } } as const;

export function PmPlanFormModal({ plan, networks, slaPolicies, onClose, onSaved }: PmPlanFormModalProps) {
  const [form] = Form.useForm<PmPlanFormValues>();
  const [submitting, setSubmitting] = useState(false);
  const editing = plan !== null;

  const networkOptions = networks.map((n) => ({ value: n.id, label: n.name }));
  const slaOptions = slaPolicies.map((p) => ({ value: p.id, label: `${p.code} — ${p.name}` }));

  const initialValues: PmPlanFormValues = {
    networkId: plan?.networkId ?? '',
    name: plan?.name ?? '',
    kind: plan?.kind,
    equipmentKind: plan?.equipmentKind ?? undefined,
    description: plan?.description ?? '',
    durationHours: plan?.durationHours ?? 2,
    slaPolicyId: plan?.slaPolicyId ?? undefined,
    checklistTemplate: plan?.checklistTemplate ?? [],
    nextDueAt: plan?.nextDueAt ? dayjs(plan.nextDueAt) : undefined,
  };

  const onFinish = (values: PmPlanFormValues) => {
    // Валидация гарантирует обязательные поля; id пункта, если пуст, достраиваем.
    const request: PmPlanUpsert = {
      networkId: values.networkId!,
      name: (values.name ?? '').trim(),
      kind: values.kind!,
      equipmentKind: values.equipmentKind ?? undefined,
      description: values.description?.trim() || undefined,
      durationHours: values.durationHours ?? 2,
      slaPolicyId: values.slaPolicyId ?? undefined,
      checklistTemplate: (values.checklistTemplate ?? []).map((item, index) => ({
        id: item.id?.trim() || `item-${index + 1}`,
        label: (item.label ?? '').trim(),
      })),
      nextDueAt: values.nextDueAt ? values.nextDueAt.toISOString() : undefined,
    };
    setSubmitting(true);
    const result = plan ? updatePmPlan(plan.id, request) : createPmPlan(request);
    result
      .then((saved) => {
        message.success(editing ? 'План ППР изменён' : 'План ППР создан');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить план ППР' : 'Новый план ППР'}
      okText={editing ? 'Сохранить' : 'Создать'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
      width={640}
    >
      <Form form={form} layout="vertical" initialValues={initialValues} onFinish={onFinish}>
        <Form.Item
          name="networkId"
          label="Сеть"
          rules={[{ required: true, message: 'Сеть обязательна' }]}
        >
          <Select
            placeholder="Выберите сеть"
            options={networkOptions}
            virtual={false}
            showSearch
            optionFilterProp="label"
          />
        </Form.Item>
        <Form.Item
          name="name"
          label="Название"
          rules={[{ required: true, message: 'Название обязательно' }]}
        >
          <Input placeholder="Например: Ежемесячное ППР холодильного оборудования" />
        </Form.Item>
        <Form.Item
          name="kind"
          label="Периодичность"
          rules={[{ required: true, message: 'Периодичность обязательна' }]}
        >
          <Select placeholder="Выберите периодичность" options={PM_PLAN_KIND_OPTIONS} virtual={false} />
        </Form.Item>
        <Form.Item name="equipmentKind" label="Тип оборудования">
          <Select placeholder="Любой тип" options={EQUIPMENT_KIND_OPTIONS} allowClear virtual={false} />
        </Form.Item>
        <Form.Item name="description" label="Описание">
          <Input.TextArea rows={2} placeholder="Описание работ" />
        </Form.Item>
        <Form.Item
          name="durationHours"
          label="Длительность (ч)"
          rules={[{ type: 'number', min: 1, message: 'Не меньше 1' }]}
        >
          <InputNumber min={1} precision={0} style={{ width: '100%' }} placeholder="2" />
        </Form.Item>
        <Form.Item name="slaPolicyId" label="SLA-политика">
          <Select placeholder="Без SLA-политики" options={slaOptions} allowClear virtual={false} />
        </Form.Item>
        <Form.Item label="Чек-лист">
          <Form.List name="checklistTemplate">
            {(fields, { add, remove }) => (
              <>
                {fields.map((field) => (
                  <div key={field.key} style={{ display: 'flex', gap: 8, marginBottom: 8 }}>
                    <Form.Item name={[field.name, 'id']} style={{ width: 180, marginBottom: 0 }}>
                      <Input placeholder="Идентификатор" />
                    </Form.Item>
                    <Form.Item
                      name={[field.name, 'label']}
                      style={{ flex: 1, marginBottom: 0 }}
                      rules={[{ required: true, message: 'Название пункта обязательно' }]}
                    >
                      <Input placeholder="Текст пункта чек-листа" />
                    </Form.Item>
                    <Form.Item style={{ marginBottom: 0 }}>
                      <Button type="text" danger size="small" onClick={() => remove(field.name)}>
                        Удалить
                      </Button>
                    </Form.Item>
                  </div>
                ))}
                <Button type="dashed" block onClick={() => add({ id: '', label: '' })}>
                  + Пункт
                </Button>
              </>
            )}
          </Form.List>
        </Form.Item>
        <Form.Item name="nextDueAt" label="Следующая дата">
          <DatePicker {...datePickerProps} placeholder="дд.мм.гггг чч:мм" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

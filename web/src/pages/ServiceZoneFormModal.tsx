// Модал создания/редактирования сервисной зоны (issue W3-3): POST /api/service-zones
// (ADMIN) или PATCH /api/service-zones/{id}. Обязательное поле — name; description
// опционально (бэк хранит до 500 символов, пустое значение → null).
// 400 → инлайн-ошибки полей, 403/409 → тост problem+json; форма не очищается.
import { Form, Input, Modal, message } from 'antd';
import { useState } from 'react';
import {
  createServiceZone,
  updateServiceZone,
  type ServiceZoneUpsert,
  type ServiceZoneView,
} from '../api';
import { applyProblemErrors } from '../components';

interface ServiceZoneFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  zone: ServiceZoneView | null;
  onClose: () => void;
  onSaved: (zone: ServiceZoneView) => void;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = ['name', 'description'] as const;

export function ServiceZoneFormModal({ zone, onClose, onSaved }: ServiceZoneFormModalProps) {
  const [form] = Form.useForm<ServiceZoneUpsert>();
  const [submitting, setSubmitting] = useState(false);
  const editing = zone !== null;

  const onFinish = (values: ServiceZoneUpsert) => {
    // description уходит строкой всегда: пустая = «убрать описание» (бэк нормализует в null).
    const request: ServiceZoneUpsert = {
      name: values.name.trim(),
      description: values.description?.trim() ?? '',
    };
    setSubmitting(true);
    const result = zone ? updateServiceZone(zone.id, request) : createServiceZone(request);
    result
      .then((saved) => {
        message.success(editing ? 'Зона изменена' : 'Зона создана');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить зону' : 'Новая зона'}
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
        initialValues={{ name: zone?.name ?? '', description: zone?.description ?? '' }}
        onFinish={onFinish}
      >
        <Form.Item
          name="name"
          label="Название"
          rules={[{ required: true, message: 'Название обязательно' }]}
        >
          <Input placeholder="Например: Север" />
        </Form.Item>
        <Form.Item
          name="description"
          label="Описание"
          rules={[{ max: 500, message: 'Описание — не больше 500 символов' }]}
        >
          <Input.TextArea rows={3} placeholder="Например: Химки, Мытищи, Зеленоград" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

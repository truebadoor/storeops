// Модал создания/редактирования подрядчика (issue W3-6): POST /api/contractors
// (ADMIN) или PATCH /api/contractors/{id}. Обязательные поля — name и inn (паттерн
// ^[0-9]{10,12}$ — только цифры, 10 или 12); phone/email/contactPerson — опциональны.
// 400 → инлайн-ошибки полей, 403/409 → тост problem+json; форма не очищается.
import { Form, Input, Modal, message } from 'antd';
import { useState } from 'react';
import {
  createContractor,
  updateContractor,
  type ContractorUpsert,
  type ContractorView,
} from '../api';
import { applyProblemErrors } from '../components';

interface ContractorFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  contractor: ContractorView | null;
  onClose: () => void;
  onSaved: (contractor: ContractorView) => void;
}

/** Значения формы: опциональные поля могут отсутствовать. */
interface ContractorFormValues {
  name?: string;
  inn?: string;
  phone?: string;
  email?: string;
  contactPerson?: string;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = ['name', 'inn', 'phone', 'email', 'contactPerson'] as const;

export function ContractorFormModal({ contractor, onClose, onSaved }: ContractorFormModalProps) {
  const [form] = Form.useForm<ContractorFormValues>();
  const [submitting, setSubmitting] = useState(false);
  const editing = contractor !== null;

  const initialValues: ContractorFormValues = {
    name: contractor?.name ?? '',
    inn: contractor?.inn ?? '',
    phone: contractor?.phone ?? '',
    email: contractor?.email ?? '',
    contactPerson: contractor?.contactPerson ?? '',
  };

  const onFinish = (values: ContractorFormValues) => {
    const request: ContractorUpsert = {
      name: (values.name ?? '').trim(),
      inn: values.inn?.trim() || undefined,
      phone: values.phone?.trim() || undefined,
      email: values.email?.trim() || undefined,
      contactPerson: values.contactPerson?.trim() || undefined,
    };
    setSubmitting(true);
    const result = contractor
      ? updateContractor(contractor.id, request)
      : createContractor(request);
    result
      .then((saved) => {
        message.success(editing ? 'Подрядчик изменён' : 'Подрядчик создан');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить подрядчика' : 'Новый подрядчик'}
      okText={editing ? 'Сохранить' : 'Создать'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" initialValues={initialValues} onFinish={onFinish}>
        <Form.Item
          name="name"
          label="Название"
          rules={[{ required: true, message: 'Название обязательно' }]}
        >
          <Input placeholder="Например: ООО «СервисПро»" />
        </Form.Item>
        <Form.Item
          name="inn"
          label="ИНН"
          rules={[
            { required: true, message: 'ИНН обязателен' },
            { pattern: /^[0-9]{10,12}$/, message: 'ИНН — 10 или 12 цифр' },
          ]}
        >
          <Input placeholder="Например: 7710123456" inputMode="numeric" />
        </Form.Item>
        <Form.Item name="phone" label="Телефон">
          <Input placeholder="+7 (495) 120-45-67" />
        </Form.Item>
        <Form.Item name="email" label="Email">
          <Input placeholder="info@servispro.ru" />
        </Form.Item>
        <Form.Item name="contactPerson" label="Контактное лицо">
          <Input placeholder="Фамилия Имя Отчество" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

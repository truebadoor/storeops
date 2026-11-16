// Модал создания/редактирования сети (issue W3-3): POST /api/networks (ADMIN) или
// PATCH /api/networks/{id}. Обязательные поля контракта — code (≤32) и name.
// 400 → инлайн-ошибки полей (errors[] «поле: сообщение»), 403/409 → тост
// problem+json; форма не очищается. Успех → тост и onSaved (страница перечитывает
// список с сервера, а не правит его локально).
import { Form, Input, Modal, message } from 'antd';
import { useState } from 'react';
import { createNetwork, updateNetwork, type NetworkUpsert, type NetworkView } from '../api';
import { applyProblemErrors } from '../components';

interface NetworkFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  network: NetworkView | null;
  onClose: () => void;
  onSaved: (network: NetworkView) => void;
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = ['code', 'name'] as const;

export function NetworkFormModal({ network, onClose, onSaved }: NetworkFormModalProps) {
  const [form] = Form.useForm<NetworkUpsert>();
  const [submitting, setSubmitting] = useState(false);
  const editing = network !== null;

  const onFinish = (values: NetworkUpsert) => {
    const request: NetworkUpsert = { code: values.code.trim(), name: values.name.trim() };
    setSubmitting(true);
    const result = network ? updateNetwork(network.id, request) : createNetwork(request);
    result
      .then((saved) => {
        message.success(editing ? 'Сеть изменена' : 'Сеть создана');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить сеть' : 'Новая сеть'}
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
        initialValues={{ code: network?.code ?? '', name: network?.name ?? '' }}
        onFinish={onFinish}
      >
        <Form.Item
          name="code"
          label="Код"
          rules={[
            { required: true, message: 'Код обязателен' },
            { max: 32, message: 'Код — не больше 32 символов' },
          ]}
        >
          <Input placeholder="Например: NET-ALPHA" />
        </Form.Item>
        <Form.Item
          name="name"
          label="Название"
          rules={[{ required: true, message: 'Название обязательно' }]}
        >
          <Input placeholder="Например: Альфа Ритейл" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

// Модал подтверждения акта (issue #225, шаг W6-5; решение владельца 2026-11-21 —
// «оба»: подрядчик подтверждает свои акты, диспетчер — из карточки наряда). Общий
// компонент: форма с финальной суммой (предзаполнение из акта, > 0; без суммы
// бэк оставляет сумму акта), confirmAct → DRAFT → CONFIRMED (irreversible —
// поэтому явное подтверждение). 409 (не DRAFT) / 404 (чужой) из UI недостижимы
// гейтами — showProblem как defense in depth, модал остаётся открытым. Успех →
// onDone с обновлённым ActView (родитель перечитывает данные).
import { Form, InputNumber, Modal, Typography, message } from 'antd';
import { useState } from 'react';
import { confirmAct, type ActView } from '../api';
import { showProblem } from './notifications';

interface ConfirmActModalProps {
  act: ActView;
  onClose: () => void;
  onDone: (act: ActView) => void;
}

/** Модал подтверждения: сумма опциональна (предзаполнена суммой акта; > 0 при вводе). */
export function ConfirmActModal({ act, onClose, onDone }: ConfirmActModalProps) {
  const [form] = Form.useForm();
  const [submitting, setSubmitting] = useState(false);
  const doConfirm = (values: { amount?: number | null }) => {
    setSubmitting(true);
    // null из пустого InputNumber → undefined: бэк оставляет сумму акта.
    const amount = typeof values.amount === 'number' && values.amount > 0 ? values.amount : undefined;
    confirmAct(act.id, amount === undefined ? {} : { amount })
      .then((confirmed) => {
        message.success(`Акт ${confirmed.number} подтверждён`);
        onDone(confirmed);
      })
      .catch((error) => showProblem(error))
      .finally(() => setSubmitting(false));
  };
  return (
    <Modal
      open
      title={`Подтвердить акт ${act.number}`}
      okText="Подтвердить"
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form
        form={form}
        layout="vertical"
        initialValues={{ amount: act.amount > 0 ? act.amount : undefined }}
        onFinish={doConfirm}
      >
        <Form.Item
          name="amount"
          label={`Финальная сумма (${act.currency}, опционально)`}
          extra="Пусто — останется сумма акта. Подтверждение необратимо (DRAFT → CONFIRMED)."
          rules={[{ type: 'number', min: 0.01, message: 'Сумма должна быть больше нуля' }]}
        >
          <InputNumber min={0.01} step={0.01} style={{ width: '100%' }} placeholder="Финальная сумма" />
        </Form.Item>
        <Typography.Text type="secondary" style={{ fontSize: 12 }}>
          Наряд: {act.workOrderId}
        </Typography.Text>
      </Form>
    </Modal>
  );
}

// Панель приёмки директора магазина в карточке наряда (issue #209, шаг W5-5): выбор
// панели по роли делает карточка (роль STORE_DIRECTOR — вместо панелей диспетчера W2-4
// и техника W4-3); свой гейт — панель видна только директору СВОЕГО магазина
// (order.storeId === user.storeId) и только в статусе SUBMITTED, иначе null
// (чужой магазин / другой статус — панели нет; 403/409 бэка из UI недостижимы).
// «Принять наряд» — комментарий опционален (≤1000, счётчик); «Отклонить наряд» —
// ПРИЧИНА ОБЯЗАТЕЛЬНА (контракт W5-1: непусто после trim — required+whitespace,
// кнопка disabled до валидности, сообщение «Укажите причину отклонения»); 400 от
// бэка → showProblem, модал остаётся открытым (defense in depth). Успех → onUpdated —
// карточка перечитывается GET'ом (урок W2-4): ACCEPTED → акт DRAFT в секции «Акт»,
// REJECTED → наряд REOPENED, причина видна в секции «Приёмки» (рендер W2-3).
import { Button, Card, Form, Input, Modal, Space, message } from 'antd';
import { useState } from 'react';
import { acceptWorkOrder, type AcceptanceRequest, type WorkOrderView } from '../api';
import { useAuth } from '../app/authContext';
import { showProblem } from './notifications';

const MAX_COMMENT = 1000;

interface AcceptModalProps {
  orderId: string;
  onClose: () => void;
  onDone: (view: WorkOrderView) => void;
}

/** Модал принятия: комментарий опционален. Ошибка — showProblem, модал открыт. */
function AcceptModal({ orderId, onClose, onDone }: AcceptModalProps) {
  const [form] = Form.useForm();
  const [submitting, setSubmitting] = useState(false);
  const doAccept = (values: { comment?: string }) => {
    setSubmitting(true);
    const body: AcceptanceRequest = {
      decision: 'ACCEPTED',
      comment: values.comment?.trim() || undefined,
    };
    acceptWorkOrder(orderId, body)
      .then((updated) => {
        message.success('Наряд принят, акт сформирован (черновик)');
        onDone(updated);
      })
      .catch((error) => showProblem(error))
      .finally(() => setSubmitting(false));
  };
  return (
    <Modal
      open
      title="Принять наряд"
      okText="Принять"
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={doAccept}>
        <Form.Item name="comment" label="Комментарий (опционально)">
          <Input.TextArea rows={3} maxLength={MAX_COMMENT} showCount placeholder="Замечания к работе" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

interface RejectModalProps {
  orderId: string;
  onClose: () => void;
  onDone: (view: WorkOrderView) => void;
}

/** Модал отклонения: причина обязательна (контракт W5-1). Кнопка disabled, пока
 *  причина пуста/из одних пробелов; ошибка бэка — showProblem, модал открыт. */
function RejectModal({ orderId, onClose, onDone }: RejectModalProps) {
  const [form] = Form.useForm();
  const [submitting, setSubmitting] = useState(false);
  const reason = Form.useWatch('reason', form);
  const reasonValid = Boolean(reason && reason.trim().length > 0);
  const doReject = (values: { reason: string }) => {
    setSubmitting(true);
    acceptWorkOrder(orderId, { decision: 'REJECTED', comment: values.reason.trim() })
      .then((updated) => {
        message.success('Наряд отклонён, возвращён в работу');
        onDone(updated);
      })
      .catch((error) => showProblem(error))
      .finally(() => setSubmitting(false));
  };
  return (
    <Modal
      open
      title="Отклонить наряд"
      okText="Отклонить"
      cancelText="Отмена"
      confirmLoading={submitting}
      okButtonProps={{ disabled: !reasonValid }}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={doReject}>
        <Form.Item
          name="reason"
          label="Причина отклонения"
          rules={[
            { required: true, whitespace: true, message: 'Укажите причину отклонения' },
          ]}
        >
          <Input.TextArea
            rows={3}
            maxLength={MAX_COMMENT}
            showCount
            placeholder="Что требуется исправить исполнителю"
          />
        </Form.Item>
      </Form>
    </Modal>
  );
}

/** Панель приёмки директора: две кнопки в статусе SUBMITTED; в остальных статусах
 *  и на чужом магазине панель скрыта (окончательная инстанция прав — бэк). */
export function DirectorAcceptancePanel({
  order,
  onUpdated,
}: {
  order: WorkOrderView;
  onUpdated: (result: WorkOrderView) => void;
}) {
  const { user } = useAuth();
  const [acceptOpen, setAcceptOpen] = useState(false);
  const [rejectOpen, setRejectOpen] = useState(false);

  if (
    !user ||
    !user.roles.includes('STORE_DIRECTOR') ||
    order.storeId !== user.storeId ||
    order.status !== 'SUBMITTED'
  ) {
    return null;
  }

  return (
    <Card size="small" title="Приёмка магазина" data-testid="director-acceptance">
      <Space wrap>
        <Button type="primary" onClick={() => setAcceptOpen(true)}>
          Принять наряд
        </Button>
        <Button danger onClick={() => setRejectOpen(true)}>
          Отклонить наряд
        </Button>
      </Space>
      {acceptOpen && (
        <AcceptModal
          orderId={order.id}
          onClose={() => setAcceptOpen(false)}
          onDone={onUpdated}
        />
      )}
      {rejectOpen && (
        <RejectModal
          orderId={order.id}
          onClose={() => setRejectOpen(false)}
          onDone={onUpdated}
        />
      )}
    </Card>
  );
}

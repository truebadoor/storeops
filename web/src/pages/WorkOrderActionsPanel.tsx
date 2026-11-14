// Панель действий диспетчера в карточке наряда (issue W2-4): гейтинг кнопок по
// статусу — таблица переходов контракта (assign — NEW|REOPENED, reassign —
// ASSIGNED..IN_PROGRESS, cancel — до IN_PROGRESS включительно, close — ACCEPTED);
// окончательная инстанция переходов и прав — бэк (409 → showProblem). assign/reassign —
// модал с каскадом подрядчик → техники (GET /api/users?role=TECHNICIAN&contractorId=),
// для assign — плановое окно; техник по контракту опционален, но при пустом значении —
// предупреждение «обязателен для исполнения». Успех: success-тост + обновлённый
// агрегат в карточку через onUpdated (список при возврате перечитывается маунтом).
import { Button, Card, DatePicker, Form, Input, Modal, Select, Space, message } from 'antd';
import { useEffect, useState } from 'react';
import {
  assignWorkOrder,
  cancelWorkOrder,
  closeWorkOrder,
  listContractors,
  listTechnicians,
  reassignWorkOrder,
  type ContractorView,
  type UserView,
  type WorkOrderView,
} from '../api';
import { showProblem } from '../components';
import { buildExecutorRequest, type AssignFormValues } from './assignRequest';

type ActionKind = 'assign' | 'reassign' | 'cancel' | 'close';

/** Статусы, из которых разрешён cancel («до IN_PROGRESS включительно»). */
const CANCELABLE_STATUSES: WorkOrderView['status'][] = [
  'NEW',
  'REOPENED',
  'ASSIGNED',
  'ACKNOWLEDGED',
  'EN_ROUTE',
  'IN_PROGRESS',
];

interface ExecutorModalProps {
  mode: 'assign' | 'reassign';
  orderId: string;
  onClose: () => void;
  onDone: (view: WorkOrderView) => void;
}

/** Модал назначения/переназначения: подрядчик (справочник), техник каскадом,
 *  плановое окно (assign), комментарий. */
function ExecutorModal({ mode, orderId, onClose, onDone }: ExecutorModalProps) {
  const [form] = Form.useForm();
  const [contractors, setContractors] = useState<ContractorView[]>([]);
  const [technicians, setTechnicians] = useState<UserView[]>([]);
  const [techniciansLoading, setTechniciansLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);
  const contractorId = Form.useWatch('contractorId', form);

  useEffect(() => {
    let cancelled = false;
    listContractors()
      .then((page) => {
        if (!cancelled) {
          setContractors(page.content.filter((c) => c.status === 'ACTIVE'));
        }
      })
      .catch((error) => showProblem(error));
    return () => {
      cancelled = true;
    };
  }, []);

  // Каскад: техники зависят от выбранного подрядчика (смена подрядчика чистит выбор).
  useEffect(() => {
    if (!contractorId) {
      setTechnicians([]);
      return;
    }
    let cancelled = false;
    setTechniciansLoading(true);
    listTechnicians(contractorId)
      .then((page) => {
        if (!cancelled) {
          setTechnicians(page.content.filter((u) => u.isActive));
        }
      })
      .catch((error) => {
        if (!cancelled) {
          showProblem(error);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setTechniciansLoading(false);
        }
      });
    form.setFieldValue('technicianId', undefined);
    return () => {
      cancelled = true;
    };
  }, [contractorId, form]);

  const doSubmit = (values: AssignFormValues) => {
    const isAssign = mode === 'assign';
    setSubmitting(true);
    const request = buildExecutorRequest(values, isAssign);
    const call = isAssign
      ? assignWorkOrder(orderId, request)
      : reassignWorkOrder(orderId, {
          contractorId: request.contractorId,
          technicianId: request.technicianId,
          comment: request.comment,
        });
    call
      .then((updated) => {
        message.success(isAssign ? 'Наряд назначен' : 'Исполнитель переназначен');
        onDone(updated);
      })
      .catch((error) => {
        // 400/403/409 — form остаётся открытой с введёнными значениями.
        showProblem(error);
      })
      .finally(() => {
        setSubmitting(false);
      });
  };

  const handleFinish = (values: AssignFormValues) => {
    if (!values.technicianId) {
      // По контракту техник опционален; по процессу — обязателен для исполнения.
      Modal.confirm({
        title: 'Техник не выбран',
        content: 'Техник обязателен для исполнения наряда. Назначить только подрядчика?',
        okText: 'Назначить без техника',
        cancelText: 'Вернуться к форме',
        onOk: () => doSubmit(values),
      });
      return;
    }
    doSubmit(values);
  };

  return (
    <Modal
      open
      title={mode === 'assign' ? 'Назначить исполнителя' : 'Переназначить исполнителя'}
      okText={mode === 'assign' ? 'Назначить' : 'Переназначить'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={handleFinish}>
        <Form.Item
          name="contractorId"
          label="Подрядчик"
          rules={[{ required: true, message: 'Подрядчик обязателен' }]}
        >
          <Select
            placeholder="Выберите подрядчика"
            virtual={false}
            showSearch
            optionFilterProp="label"
            options={contractors.map((c) => ({ value: c.id, label: c.name }))}
          />
        </Form.Item>
        <Form.Item
          name="technicianId"
          label="Техник"
          extra="Опционален по контракту; обязателен для исполнения — при пустом значении будет предупреждение."
        >
          <Select
            placeholder={contractorId ? 'Выберите техника' : 'Сначала выберите подрядчика'}
            virtual={false}
            loading={techniciansLoading}
            allowClear
            showSearch
            optionFilterProp="label"
            options={technicians.map((t) => ({ value: t.id, label: t.fullName }))}
          />
        </Form.Item>
        {mode === 'assign' && (
          <Form.Item name="plannedWindow" label="Плановое окно (опционально)">
            <DatePicker.RangePicker showTime format="DD.MM.YYYY HH:mm" style={{ width: '100%' }} />
          </Form.Item>
        )}
        <Form.Item name="comment" label="Комментарий (опционально)">
          <Input.TextArea rows={2} />
        </Form.Item>
      </Form>
    </Modal>
  );
}

interface CancelModalProps {
  orderId: string;
  onClose: () => void;
  onDone: (view: WorkOrderView) => void;
}

function CancelModal({ orderId, onClose, onDone }: CancelModalProps) {
  const [form] = Form.useForm();
  const [submitting, setSubmitting] = useState(false);
  const doSubmit = (values: { reason?: string }) => {
    setSubmitting(true);
    cancelWorkOrder(orderId, { reason: (values.reason ?? '').trim() })
      .then((updated) => {
        message.success('Наряд отменён');
        onDone(updated);
      })
      .catch((error) => showProblem(error))
      .finally(() => setSubmitting(false));
  };
  return (
    <Modal
      open
      title="Отменить наряд"
      okText="Отменить наряд"
      okButtonProps={{ danger: true }}
      cancelText="Закрыть"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={doSubmit}>
        <Form.Item
          name="reason"
          label="Причина отмены"
          rules={[{ required: true, message: 'Причина отмены обязательна' }]}
        >
          <Input.TextArea rows={3} placeholder="Почему наряд отменяется" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

interface CloseModalProps {
  orderId: string;
  onClose: () => void;
  onDone: (view: WorkOrderView) => void;
}

function CloseModal({ orderId, onClose, onDone }: CloseModalProps) {
  const [form] = Form.useForm();
  const [submitting, setSubmitting] = useState(false);
  const doSubmit = (values: { comment?: string }) => {
    setSubmitting(true);
    closeWorkOrder(orderId, { comment: values.comment?.trim() || undefined })
      .then((updated) => {
        message.success('Наряд закрыт');
        onDone(updated);
      })
      .catch((error) => showProblem(error))
      .finally(() => setSubmitting(false));
  };
  return (
    <Modal
      open
      title="Закрыть наряд"
      okText="Закрыть наряд"
      cancelText="Закрыть"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={doSubmit}>
        <Form.Item name="comment" label="Комментарий (опционально)">
          <Input.TextArea rows={2} />
        </Form.Item>
      </Form>
    </Modal>
  );
}

/** Панель действий: кнопки по статусу; в статусах без допустимых переходов панель скрыта. */
export function WorkOrderActionsPanel({ order, onUpdated }: { order: WorkOrderView; onUpdated: (view: WorkOrderView) => void }) {
  const [active, setActive] = useState<ActionKind | null>(null);
  const close = () => setActive(null);
  const done = (view: WorkOrderView) => {
    close();
    onUpdated(view);
  };

  const canAssign = order.status === 'NEW' || order.status === 'REOPENED';
  const canReassign = ['ASSIGNED', 'ACKNOWLEDGED', 'EN_ROUTE', 'IN_PROGRESS'].includes(order.status);
  const canCancel = CANCELABLE_STATUSES.includes(order.status);
  const canClose = order.status === 'ACCEPTED';

  if (!canAssign && !canReassign && !canCancel && !canClose) {
    return null;
  }

  return (
    <Card size="small" title="Действия диспетчера" data-testid="work-order-actions">
      <Space wrap>
        {canAssign && (
          <Button type="primary" onClick={() => setActive('assign')}>
            Назначить
          </Button>
        )}
        {canReassign && (
          <Button type="primary" onClick={() => setActive('reassign')}>
            Переназначить
          </Button>
        )}
        {canClose && (
          <Button type="primary" onClick={() => setActive('close')}>
            Закрыть
          </Button>
        )}
        {canCancel && (
          <Button danger onClick={() => setActive('cancel')}>
            Отменить
          </Button>
        )}
      </Space>
      {active && (active === 'assign' || active === 'reassign') && (
        <ExecutorModal mode={active} orderId={order.id} onClose={close} onDone={done} />
      )}
      {active === 'cancel' && <CancelModal orderId={order.id} onClose={close} onDone={done} />}
      {active === 'close' && <CloseModal orderId={order.id} onClose={close} onDone={done} />}
    </Card>
  );
}

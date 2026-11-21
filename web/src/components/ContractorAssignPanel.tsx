// Панель назначения/переназначения подрядчика в карточке наряда (issue #224, шаг W6-4):
// выбор панели по роли делает карточка (роль CONTRACTOR_MANAGER — вместо панелей
// диспетчера W2-4 / техника W4-3 / директора W5-5). Свой гейт: панель видна подрядчику
// только на нарядах СВОЕГО подрядчика (order.contractorId === user.contractorId — NEW
// без подрядчика подрядчику вообще не виден, W6-1: 404) и в actionable-статусах:
// NEW|REOPENED → «Назначить», ASSIGNED..IN_PROGRESS → «Переназначить» (таблица
// переходов контракта; прочие статусы — панели нет; 403/404/409 бэка из UI недостижимы).
// contractorId в теле ВСЕГДА user.contractorId (форс W6-1 — UI выбора подрядчика не даёт);
// техники — каскад listTechnicians(user.contractorId) (после W6-1 возвращаются только
// свои). Техник в панели подрядчика ОБЯЗАТЕЛЕН (назначение «только подрядчика» —
// диспетчерский сценарий W2-4). Успех → onUpdated — карточка перечитывается GET'ом
// (урок W2-4, ответ assign агрегатов не содержит); ошибка бэка → showProblem, модал
// остаётся открытым (defense in depth).
import { Button, Card, DatePicker, Form, Input, Modal, Select, Space, message } from 'antd';
import { useEffect, useState } from 'react';
import {
  assignWorkOrder,
  listTechnicians,
  reassignWorkOrder,
  type UserView,
  type WorkOrderView,
} from '../api';
import { useAuth } from '../app/authContext';
import { showProblem } from './notifications';
import { buildExecutorRequest, type AssignFormValues } from '../pages/assignRequest';

const MAX_COMMENT = 1000;

/** Статусы, из которых подрядчик переназначает (ASSIGNED..IN_PROGRESS). */
const REASSIGNABLE_STATUSES: WorkOrderView['status'][] = [
  'ASSIGNED',
  'ACKNOWLEDGED',
  'EN_ROUTE',
  'IN_PROGRESS',
];

interface AssignModalProps {
  mode: 'assign' | 'reassign';
  orderId: string;
  contractorId: string;
  onClose: () => void;
  onDone: (view: WorkOrderView) => void;
}

/** Модал назначения/переназначения: свои техники каскадом, плановое окно (assign),
 *  комментарий. contractorId в теле фиксирован — поле не рендерится. */
function AssignModal({ mode, orderId, contractorId, onClose, onDone }: AssignModalProps) {
  const [form] = Form.useForm();
  const [technicians, setTechnicians] = useState<UserView[]>([]);
  const [techniciansLoading, setTechniciansLoading] = useState(false);
  const [submitting, setSubmitting] = useState(false);

  // Каскад W6: подрядчику возвращаются только свои техники (форс бэка, W6-1).
  useEffect(() => {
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
    return () => {
      cancelled = true;
    };
  }, [contractorId]);

  const doSubmit = (values: AssignFormValues) => {
    setSubmitting(true);
    const isAssign = mode === 'assign';
    const request = buildExecutorRequest(
      { ...values, contractorId },
      isAssign,
    );
    const call = isAssign
      ? assignWorkOrder(orderId, request)
      : reassignWorkOrder(orderId, {
          contractorId: request.contractorId,
          technicianId: request.technicianId,
          comment: request.comment,
        });
    call
      .then((updated) => {
        message.success(isAssign ? 'Техник назначен' : 'Техник переназначен');
        onDone(updated);
      })
      .catch((error) => {
        // 400/403/409 — форма остаётся открытой с введёнными значениями.
        showProblem(error);
      })
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={mode === 'assign' ? 'Назначить техника' : 'Переназначить техника'}
      okText={mode === 'assign' ? 'Назначить' : 'Переназначить'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form
        form={form}
        layout="vertical"
        onFinish={(values: Omit<AssignFormValues, 'contractorId'>) =>
          doSubmit({ ...values, contractorId })
        }
      >
        <Form.Item
          name="technicianId"
          label="Техник"
          rules={[{ required: true, message: 'Выберите техника' }]}
        >
          <Select
            placeholder="Свои техники подрядчика"
            virtual={false}
            loading={techniciansLoading}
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
          <Input.TextArea rows={2} maxLength={MAX_COMMENT} showCount placeholder="Что передать технику" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

/** Панель подрядчика: «Назначить» (NEW|REOPENED) / «Переназначить» (ASSIGNED..IN_PROGRESS);
 *  чужой наряд (не должен быть виден вовсе) или другой статус — панель скрыта
 *  (окончательная инстанция прав — бэк). */
export function ContractorAssignPanel({
  order,
  onUpdated,
}: {
  order: WorkOrderView;
  onUpdated: (result: WorkOrderView) => void;
}) {
  const { user } = useAuth();
  const [assignOpen, setAssignOpen] = useState(false);
  const [reassignOpen, setReassignOpen] = useState(false);

  const isOwnOrder =
    Boolean(user?.roles.includes('CONTRACTOR_MANAGER')) &&
    user?.contractorId != null &&
    order.contractorId === user.contractorId;
  if (!isOwnOrder) {
    return null;
  }
  const assignable = order.status === 'NEW' || order.status === 'REOPENED';
  const reassignable = REASSIGNABLE_STATUSES.includes(order.status);
  if (!assignable && !reassignable) {
    return null;
  }
  const contractorId = user!.contractorId!;
  const mode = assignable ? 'assign' : 'reassign';

  return (
    <Card size="small" title="Назначение исполнителя" data-testid="contractor-assign">
      <Space wrap>
        {assignable && (
          <Button type="primary" onClick={() => setAssignOpen(true)}>
            Назначить техника
          </Button>
        )}
        {reassignable && (
          <Button onClick={() => setReassignOpen(true)}>Переназначить техника</Button>
        )}
      </Space>
      {(assignOpen || reassignOpen) && (
        <AssignModal
          mode={mode}
          orderId={order.id}
          contractorId={contractorId}
          onClose={() => {
            setAssignOpen(false);
            setReassignOpen(false);
          }}
          onDone={(view) => {
            setAssignOpen(false);
            setReassignOpen(false);
            onUpdated(view);
          }}
        />
      )}
    </Card>
  );
}

// Панель действий техника в карточке наряда (issue #170, шаг W4-3): выбор панели по
// роли делает карточка (роль TECHNICIAN — вместо «Действий диспетчера» W2-4); здесь
// свой гейт доступа — панель видна только назначенному технику на СВОЁМ наряде
// (order.technicianId === user.id), иначе null (чужой наряд — обе панели скрыты).
// Гейтинг по статусу конвейера: ASSIGNED → «Принять наряд», ACKNOWLEDGED → «Выехал»,
// EN_ROUTE|REOPENED → «Чек-ин» (Geolocation API), IN_PROGRESS → «Сдать работу».
// Mobile-first (подвалы/холодные цеха): size="large" block — крупные тач-таргеты.
// Гео: координаты обязательны — GPS-путь шлёт source: 'GPS'; при любой ошибке
// геолокации (denied/недоступна/таймаут) или отсутствии API (#180) панель показывает
// форму ручного ввода — чек-ин с source: 'MANUAL', без accuracyM (точность — только
// у GPS; бэк на MANUAL+accuracyM отвечает 400). Источник честно виден в данных
// (VisitView.coordinateSource) и отчётах; clientOperationId — crypto.randomUUID() на
// каждую попытку (идемпотентность повторного чек-ина). Успех: success-тост + onUpdated — карточка
// перечитывается GET'ом (ответ действия без агрегатов, урок W2-4); 400/403/409 →
// showProblem, кнопки не блокируются навсегда. 409 submit-gate — detail (перечень
// недостающего) показывается целиком, модал остаётся открытым.
import { Button, Card, Form, Input, InputNumber, Modal, Space, Typography, message } from 'antd';
import { useState } from 'react';
import {
  acknowledgeWorkOrder,
  checkIn,
  startEnRoute,
  submitWorkOrder,
  type CheckInRequest,
  type VisitView,
  type WorkOrderView,
} from '../api';
import { useAuth } from '../app/authContext';
import { showProblem } from './notifications';

/** Геолокация доступна: API есть и контекст защищён (localhost/HTTPS — D1; по LAN-IP
 *  по http браузер API не даст). isSecureContext === false — небезопасный контекст. */
function geoSupported(): boolean {
  return (
    typeof navigator !== 'undefined' &&
    'geolocation' in navigator &&
    (typeof window === 'undefined' || window.isSecureContext !== false)
  );
}

/** Человекочитаемые сообщения по кодам GeolocationPositionError (1/2/3). */
function geoErrorText(code: number): string {
  if (code === 1) {
    return 'Доступ к геолокации запрещён — проверьте настройки браузера';
  }
  if (code === 2) {
    return 'Геолокация недоступна';
  }
  return 'Не удалось получить координаты — попробуйте ещё раз';
}

interface SubmitModalProps {
  orderId: string;
  onClose: () => void;
  onDone: (view: WorkOrderView) => void;
}

/** Модал сдачи работы: комментарий опционален. Ошибка (в т.ч. 409-гейт бэка «Наряд
 *  нельзя сдать: …») — showProblem целиком, модал остаётся открытым с введённым
 *  текстом; успех — закрытие + перечитывание карточки через onDone. */
function SubmitModal({ orderId, onClose, onDone }: SubmitModalProps) {
  const [form] = Form.useForm();
  const [submitting, setSubmitting] = useState(false);
  const doSubmit = (values: { comment?: string }) => {
    setSubmitting(true);
    submitWorkOrder(orderId, values.comment?.trim() || undefined)
      .then((updated) => {
        message.success('Работа сдана на приёмку');
        onDone(updated);
      })
      .catch((error) => showProblem(error))
      .finally(() => setSubmitting(false));
  };
  return (
    <Modal
      open
      title="Сдать работу"
      okText="Сдать работу"
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" onFinish={doSubmit}>
        <Form.Item name="comment" label="Комментарий (опционально)">
          <Input.TextArea rows={3} placeholder="Что сделано, замечания" />
        </Form.Item>
      </Form>
    </Modal>
  );
}

/** Панель действий техника: одна крупная кнопка текущего статуса; в статусах без
 *  допустимых исполнительских переходов панель скрыта (окончательная инстанция
 *  переходов и прав — бэк, ошибки → showProblem). Результат onUpdated — ответ
 *  действия (WorkOrderView; чек-ин → VisitView 201): карточка перечитывается GET'ом. */
export function TechnicianActionsPanel({
  order,
  onUpdated,
}: {
  order: WorkOrderView;
  onUpdated: (result: WorkOrderView | VisitView) => void;
}) {
  const { user } = useAuth();
  // pending — короткая блокировка на время конкретной попытки (не навсегда).
  const [pending, setPending] = useState<'ack' | 'route' | 'checkin' | 'manual' | null>(null);
  const [submitOpen, setSubmitOpen] = useState(false);
  // #180: форма ручного ввода открывается при любой неудаче геолокации и остаётся
  // доступной (GPS можно повторить в любой момент — кнопка «Чек-ин» не блокируется).
  const [manualOpen, setManualOpen] = useState(false);
  const [manualForm] = Form.useForm<{ latitude: number; longitude: number }>();

  if (!user || !user.roles.includes('TECHNICIAN') || order.technicianId !== user.id) {
    return null;
  }

  const runAction = (key: 'ack' | 'route', action: () => Promise<WorkOrderView>, successText: string) => {
    setPending(key);
    action()
      .then((updated) => {
        message.success(successText);
        onUpdated(updated);
      })
      .catch((error) => showProblem(error))
      .finally(() => setPending(null));
  };

  /** Чек-ин: геолокация → POST (201 VisitView). Без координат запрос не отправляется:
   *  ошибки гео — человекочитаемый тост, попытка прекращается. */
  const requestCheckIn = () => {
    if (!geoSupported()) {
      message.error('Геолокация не поддерживается этим браузером или соединением');
      setManualOpen(true);
      return;
    }
    setPending('checkin');
    navigator.geolocation.getCurrentPosition(
      (position) => {
        const request: CheckInRequest = {
          latitude: position.coords.latitude,
          longitude: position.coords.longitude,
          source: 'GPS',
          accuracyM:
            position.coords.accuracy != null ? Math.round(position.coords.accuracy) : undefined,
          clientOperationId: crypto.randomUUID(),
        };
        checkIn(order.id, request)
          .then((visit: VisitView) => {
            message.success('Чек-ин выполнен');
            onUpdated(visit);
          })
          .catch((error) => showProblem(error))
          .finally(() => setPending(null));
      },
      (error) => {
        setPending(null);
        message.error(geoErrorText(error.code));
        setManualOpen(true);
      },
      { enableHighAccuracy: true, timeout: 10000 },
    );
  };

  /** Ручной чек-ин (#180): координаты из формы, source: 'MANUAL' — без accuracyM. */
  const submitManualCheckIn = (values: { latitude: number; longitude: number }) => {
    setPending('manual');
    checkIn(order.id, {
      latitude: values.latitude,
      longitude: values.longitude,
      source: 'MANUAL',
      clientOperationId: crypto.randomUUID(),
    })
      .then((visit: VisitView) => {
        message.success('Чек-ин выполнен');
        setManualOpen(false);
        manualForm.resetFields();
        onUpdated(visit);
      })
      .catch((error) => showProblem(error))
      .finally(() => setPending(null));
  };

  const submitDone = (view: WorkOrderView) => {
    setSubmitOpen(false);
    onUpdated(view);
  };

  const canAcknowledge = order.status === 'ASSIGNED';
  const canEnRoute = order.status === 'ACKNOWLEDGED';
  const canCheckIn = order.status === 'EN_ROUTE' || order.status === 'REOPENED';
  const canSubmit = order.status === 'IN_PROGRESS';

  if (!canAcknowledge && !canEnRoute && !canCheckIn && !canSubmit) {
    return null;
  }

  return (
    <Card size="small" title="Действия техника" data-testid="technician-actions">
      <Space direction="vertical" size={12} style={{ display: 'flex' }}>
        {canAcknowledge && (
          <Button
            type="primary"
            size="large"
            block
            loading={pending === 'ack'}
            onClick={() => runAction('ack', () => acknowledgeWorkOrder(order.id), 'Наряд принят')}
          >
            Принять наряд
          </Button>
        )}
        {canEnRoute && (
          <Button
            type="primary"
            size="large"
            block
            loading={pending === 'route'}
            onClick={() => runAction('route', () => startEnRoute(order.id), 'Выезд отмечен')}
          >
            Выехал
          </Button>
        )}
        {canCheckIn && (
          <>
            <Button
              type="primary"
              size="large"
              block
              loading={pending === 'checkin'}
              onClick={requestCheckIn}
            >
              Чек-ин
            </Button>
            {manualOpen && (
              <Form
                form={manualForm}
                layout="vertical"
                onFinish={submitManualCheckIn}
                data-testid="manual-checkin-form"
              >
                <Form.Item
                  name="latitude"
                  label="Широта"
                  rules={[
                    { required: true, message: 'Укажите широту' },
                    {
                      validator: (_, value: number | null) =>
                        value == null || (value >= -90 && value <= 90)
                          ? Promise.resolve()
                          : Promise.reject(new Error('Широта должна быть в диапазоне [-90; 90]')),
                    },
                  ]}
                >
                  <InputNumber min={-90} max={90} step={0.000001} style={{ width: '100%' }} />
                </Form.Item>
                <Form.Item
                  name="longitude"
                  label="Долгота"
                  rules={[
                    { required: true, message: 'Укажите долготу' },
                    {
                      validator: (_, value: number | null) =>
                        value == null || (value >= -180 && value <= 180)
                          ? Promise.resolve()
                          : Promise.reject(new Error('Долгота должна быть в диапазоне [-180; 180]')),
                    },
                  ]}
                >
                  <InputNumber min={-180} max={180} step={0.000001} style={{ width: '100%' }} />
                </Form.Item>
                <Button
                  type="primary"
                  size="large"
                  block
                  loading={pending === 'manual'}
                  onClick={() => manualForm.submit()}
                >
                  Чек-ин вручную
                </Button>
                <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                  Координаты будут помечены как введённые вручную — это видно в отчётах.
                </Typography.Text>
              </Form>
            )}
          </>
        )}
        {canSubmit && (
          <Button type="primary" size="large" block onClick={() => setSubmitOpen(true)}>
            Сдать работу
          </Button>
        )}
      </Space>
      {submitOpen && (
        <SubmitModal orderId={order.id} onClose={() => setSubmitOpen(false)} onDone={submitDone} />
      )}
    </Card>
  );
}

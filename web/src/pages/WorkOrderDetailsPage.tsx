// Карточка наряда (issue W2-3): общий роут /work-orders/:id без пункта меню —
// переиспользуется кабинетами W4 (техник), W5 (директор), W6 (подрядчик); доступ —
// любой аутентифицированный, скоупинг данных делает бэк (WorkOrderAccess). Один
// агрегат GET /api/work-orders/{id}: шапка, Descriptions, SLA-панель (статичные
// метки на момент загрузки — live-тик вне границ W2), таймлайн статусов, визиты
// с гео и чек-листом, запчасти, приёмки, акт, вложения. Имя оборудования бэк в
// агрегате не отдаёт (только equipmentId) — дозапрашивается GET /api/equipment/{id}.
// Вложения (ADR-8, токен в памяти): fetch(downloadUrl) с Bearer → blob → objectURL →
// AntD Image; прямому <img src> Bearer не передать. 404 → Result «Наряд не найден».
import {
  Button,
  Card,
  Descriptions,
  Flex,
  Image,
  Result,
  Space,
  Spin,
  Table,
  Tag,
  Timeline,
  Typography,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useState } from 'react';
import { useNavigate, useParams } from 'react-router';
import {
  getEquipment,
  getWorkOrder,
  getToken,
  isApiError,
  listNetworks,
  type AcceptanceView,
  type ChecklistTemplateItem,
  type EquipmentView,
  type NetworkView,
  type PartConsumptionView,
  type SlaTimerKind,
  type SlaTimerView,
  type StatusHistoryEntry,
  type VisitChecklistItem,
  type ActView,
  type VisitView,
  type WorkOrderStatus,
  type WorkOrderView,
} from '../api';
import { WorkOrderActionsPanel } from './WorkOrderActionsPanel';
import { DirectorAcceptancePanel } from '../components/DirectorAcceptancePanel';
import { ContractorAssignPanel } from '../components/ContractorAssignPanel';
import { ConfirmActModal } from '../components/ConfirmActModal';
// W4-3 (issue #170): панель действий техника — выбор панели по ролям ниже.
import { TechnicianActionsPanel } from '../components/TechnicianActionsPanel';
import { useAuth } from '../app/authContext';
// W4-4 (#171): секция «Выполнение работ» техника — импорт напрямую (минимальное
// подключение; панель сама гейтится по роли/наряду/статусу визита).
import { VisitExecutionPanel } from '../components/VisitExecutionPanel';
import {
  OriginTag,
  PriorityTag,
  SlaStatusTag,
  StatusBadge,
  STATUS_BADGES,
  SLA_TIMER_LABELS,
  formatDateTime,
  showProblem,
} from '../components';

/** Подписи вложений по kind (issue W2-3). */
const ATTACHMENT_KIND_LABELS: Record<string, string> = {
  PHOTO_BEFORE: 'Фото до',
  PHOTO_AFTER: 'Фото после',
  DOCUMENT: 'Документ',
  CHECKLIST_PHOTO: 'Фото чек-листа',
};

const ANSWER_TAGS: Record<NonNullable<VisitChecklistItem['answer']>, { label: string; color: string }> = {
  OK: { label: 'OK', color: 'green' },
  FAIL: { label: 'FAIL', color: 'red' },
  NA: { label: 'N/A', color: 'default' },
};const ACT_STATUS_TAGS: Record<string, { label: string; color: string }> = {
  DRAFT: { label: 'Черновик — на подтверждении', color: 'gold' },
  CONFIRMED: { label: 'Подтверждён', color: 'green' },
  CANCELLED: { label: 'Аннулирован', color: 'default' },
};

/** Цвет узла таймлайна по итоговому статусу перехода. */
function timelineColor(toStatus: WorkOrderStatus): string {
  if (toStatus === 'CLOSED') return 'green';
  if (toStatus === 'CANCELLED' || toStatus === 'REOPENED') return 'red';
  if (toStatus === 'ACCEPTED') return 'green';
  return 'blue';
}

function EmptyHint({ text }: { text: string }) {
  return (
    <Typography.Text type="secondary" data-testid="empty-hint">
      {text}
    </Typography.Text>
  );
}

// Колонки таблицы запчастей статичны — вне компонента.
const partColumns: ColumnsType<PartConsumptionView> = [
  { title: 'Наименование', dataIndex: 'name', key: 'name', ellipsis: true },
  {
    title: 'Код',
    dataIndex: 'partCode',
    key: 'partCode',
    width: 120,
    render: (partCode?: string | null) => partCode ?? '—',
  },
  { title: 'Кол-во', dataIndex: 'quantity', key: 'quantity', width: 80, align: 'right' },
  { title: 'Ед.', dataIndex: 'unit', key: 'unit', width: 70 },
  {
    title: 'Цена за ед.',
    dataIndex: 'unitPrice',
    key: 'unitPrice',
    width: 120,
    align: 'right',
    render: (unitPrice?: number | null) => (unitPrice == null ? '—' : unitPrice),
  },
  {
    title: 'Комментарий',
    dataIndex: 'comment',
    key: 'comment',
    ellipsis: true,
    render: (comment?: string | null) => comment ?? '—',
  },
];

/** Чек-лист визита: подпись свободного пункта — его label, пункта шаблона — из checklistTemplate
 *  наряда; сам ответ — тегом. */
function VisitChecklist({
  items,
  template,
}: {
  items: VisitChecklistItem[];
  template: ChecklistTemplateItem[];
}) {
  const labels = useMemo(
    () => new Map(template.map((item) => [item.id, item.label])),
    [template],
  );
  return (
    <Space direction="vertical" size={4} style={{ display: 'flex' }}>
      {items.map((item, index) => {
        const answer = item.answer ? ANSWER_TAGS[item.answer] : undefined;
        return (
          <Space key={'label' in item ? index : item.id} size={8} wrap>
            <Typography.Text>
              {'label' in item ? item.label : (labels.get(item.id) ?? `Пункт ${index + 1}`)}
            </Typography.Text>
            {answer ? <Tag color={answer.color}>{answer.label}</Tag> : null}
            {item.comment ? (
              <Typography.Text type="secondary">{item.comment}</Typography.Text>
            ) : null}
          </Space>
        );
      })}
    </Space>
  );
}

/** Визит техника: чек-ин/чек-аут, гео-бейдж, дистанция, чек-лист. */
function VisitCard({ visit, template }: { visit: VisitView; template: ChecklistTemplateItem[] }) {
  return (
    <Card type="inner" size="small" title={`Визит ${visit.id.slice(0, 8)}…`} style={{ width: '100%' }}>
      <Space direction="vertical" size={4} style={{ display: 'flex' }}>
        <Space size={8} wrap>
          <Tag color={visit.geofenceOk ? 'green' : 'red'}>{visit.geofenceOk ? 'Гео OK' : 'Вне геозоны'}</Tag>
          {visit.coordinateSource === 'MANUAL' && (
            <Tag color="orange">Координаты введены вручную</Tag>
          )}
          {visit.distanceM != null && (
            <Typography.Text type="secondary">{visit.distanceM} м от объекта</Typography.Text>
          )}
        </Space>
        <Space size={16} wrap>
          <Typography.Text>Чек-ин: {formatDateTime(visit.checkinAt)}</Typography.Text>
          <Typography.Text>Чек-аут: {formatDateTime(visit.checkoutAt)}</Typography.Text>
        </Space>
        {visit.checklistResult && visit.checklistResult.length > 0 && (
          <VisitChecklist items={visit.checklistResult} template={template} />
        )}
      </Space>
    </Card>
  );
}

interface LoadedAttachment {
  id: string;
  url: string;
  contentType: string;
}

/** Вложенный файл, загруженный через Bearer (ADR-8) в blob-objectURL. */
function AttachmentMedia({ url, contentType, originalName }: { url: string; contentType: string; originalName?: string | null }) {
  if (contentType.startsWith('image/')) {
    return <Image width={140} src={url} alt={originalName ?? 'Вложение'} />;
  }
  return (
    <Typography.Link href={url} download={originalName ?? true}>
      Скачать
    </Typography.Link>
  );
}

/** Секция вложений: объединяет агрегат наряда и вложения визитов, грузит blob-ы
 *  с Bearer-токеном (прямой <img> токен не передаст). Ошибка загрузки отдельного
 *  файла не валит секцию — подпись остаётся, медиа заменяется пометкой. */
function AttachmentsSection({ order }: { order: WorkOrderView }) {
  const attachments = useMemo(() => {
    const byId = new Map<string, NonNullable<WorkOrderView['attachments']>[number]>();
    for (const attachment of [...(order.attachments ?? []), ...(order.visits ?? []).flatMap((v) => v.attachments ?? [])]) {
      byId.set(attachment.id, attachment);
    }
    return [...byId.values()];
  }, [order]);

  const [loaded, setLoaded] = useState<Record<string, LoadedAttachment | 'failed'>>({});

  useEffect(() => {
    if (attachments.length === 0) {
      return;
    }
    let cancelled = false;
    const created: string[] = [];
    const token = getToken();
    attachments.forEach((attachment) => {
      if (!attachment.downloadUrl || !token) {
        // Без ссылки или сессии загрузить нечего — сразу помечаем, чтобы не висел спиннер.
        setLoaded((prev) => ({ ...prev, [attachment.id]: 'failed' }));
        return;
      }
      fetch(attachment.downloadUrl, { headers: { Authorization: `Bearer ${token}` } })
        .then(async (response) => {
          if (!response.ok) {
            throw new Error(`HTTP ${response.status}`);
          }
          const blob = await response.blob();
          const url = URL.createObjectURL(blob);
          created.push(url);
          return { id: attachment.id, url, contentType: blob.type || attachment.contentType };
        })
        .then((result) => {
          if (!cancelled && result) {
            setLoaded((prev) => ({ ...prev, [result.id]: result }));
          }
        })
        .catch(() => {
          if (!cancelled) {
            setLoaded((prev) => ({ ...prev, [attachment.id]: 'failed' }));
          }
        });
    });
    return () => {
      cancelled = true;
      for (const url of created) {
        URL.revokeObjectURL(url);
      }
    };
  }, [attachments]);

  if (attachments.length === 0) {
    return <EmptyHint text="Вложений нет" />;
  }
  return (
    <Image.PreviewGroup>
      <Flex gap={16} wrap="wrap">
        {attachments.map((attachment) => {
          const state = loaded[attachment.id];
          return (
            <Space key={attachment.id} direction="vertical" size={4}>
              {state && state !== 'failed' ? (
                <AttachmentMedia url={state.url} contentType={state.contentType} originalName={attachment.originalName} />
              ) : (
                <div style={{ width: 140, height: 100, display: 'grid', placeItems: 'center' }}>
                  {state === 'failed' ? (
                    <Typography.Text type="warning">Не удалось загрузить</Typography.Text>
                  ) : (
                    <Spin size="small" />
                  )}
                </div>
              )}
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {ATTACHMENT_KIND_LABELS[attachment.kind] ?? attachment.kind}
                {attachment.originalName ? ` · ${attachment.originalName}` : ''}
              </Typography.Text>
            </Space>
          );
        })}
      </Flex>
    </Image.PreviewGroup>
  );
}

/** SLA-панель: три таймера (статичные метки на момент загрузки — без live-тика). */
function SlaPanel({ timers }: { timers: SlaTimerView[] }) {
  if (timers.length === 0) {
    return <EmptyHint text="SLA-таймеры не заведены — дедлайны появятся после назначения исполнителя" />;
  }
  const rank: Record<SlaTimerKind | string, number> = { REACTION: 0, ARRIVAL: 1, RESOLUTION: 2 };
  const sorted = [...timers].sort((a, b) => (rank[a.kind] ?? 9) - (rank[b.kind] ?? 9));
  return (
    <Flex gap={12} wrap="wrap">
      {sorted.map((timer) => {
        const breached = timer.status === 'BREACHED';
        return (
          <Card
            key={timer.id}
            type="inner"
            size="small"
            title={SLA_TIMER_LABELS[timer.kind] ?? timer.kind}
            extra={<SlaStatusTag status={timer.status} breachedAt={timer.breachedAt} />}
            style={{ flex: '1 1 220px', ...(breached ? { borderColor: '#ff4d4f' } : null) }}
          >
            <Descriptions column={1} size="small">
              <Descriptions.Item label="Дедлайн">{formatDateTime(timer.dueAt)}</Descriptions.Item>
              {timer.breachedAt && (
                <Descriptions.Item label="Нарушен в">{formatDateTime(timer.breachedAt)}</Descriptions.Item>
              )}
              {(timer.escalatedLevel ?? 0) > 0 && (
                <Descriptions.Item label="Эскалация">уровень {timer.escalatedLevel}</Descriptions.Item>
              )}
            </Descriptions>
          </Card>
        );
      })}
    </Flex>
  );
}

/** Таймлайн истории статусов: время, from→to, комментарий, актёр. */
function HistoryTimeline({ history }: { history: StatusHistoryEntry[] }) {
  if (history.length === 0) {
    return <EmptyHint text="История статусов пуста" />;
  }
  return (
    <Timeline
      items={history.map((entry, index) => ({
        key: entry.id ?? index,
        color: timelineColor(entry.toStatus),
        children: (
          <Space direction="vertical" size={0}>
            <Space size={8} wrap>
              <Typography.Text>{formatDateTime(entry.occurredAt)}</Typography.Text>
              <Typography.Text>
                {entry.fromStatus ? `${STATUS_BADGES[entry.fromStatus].label} → ` : ''}
                {STATUS_BADGES[entry.toStatus].label}
              </Typography.Text>
            </Space>
            {entry.comment && <Typography.Text type="secondary">{entry.comment}</Typography.Text>}
            {(entry.actorUserName || entry.actorUserId) && (
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                Инициатор: {entry.actorUserName ?? entry.actorUserId}
              </Typography.Text>
            )}
          </Space>
        ),
      }))}
    />
  );
}

export function WorkOrderDetailsPage() {
  const { id } = useParams<{ id: string }>();
  const navigate = useNavigate();
  const { user } = useAuth();

  const [order, setOrder] = useState<WorkOrderView | null>(null);
  const [equipment, setEquipment] = useState<EquipmentView | null>(null);
  const [networks, setNetworks] = useState<NetworkView[]>([]);
  const [loading, setLoading] = useState(true);
  const [notFound, setNotFound] = useState(false);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  // W6-5 (#225): подтверждение акта операционной ролью прямо в карточке.
  const [actToConfirm, setActToConfirm] = useState<ActView | null>(null);
  const canConfirmAct = Boolean(
    user?.roles.some((role) => role === 'DISPATCHER' || role === 'ADMIN' || role === 'OPERATIONS_HEAD'),
  );

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setNotFound(false);
    setLoadFailed(false);
    setOrder(null);
    setEquipment(null);
    if (!id) {
      setNotFound(true);
      setLoading(false);
      return;
    }
    // Сеть нужна для подписи «Сеть» в Descriptions — одна страница на весь пилот;
    // грузится параллельно с карточкой, ошибка некритична (покажем id).
    listNetworks()
      .then((page) => {
        if (!cancelled) {
          setNetworks(page.content);
        }
      })
      .catch(() => undefined);
    getWorkOrder(id)
      .then((data) => {
        if (cancelled) {
          return;
        }
        setOrder(data);
        setLoading(false);
        if (data.equipmentId) {
          getEquipment(data.equipmentId)
            .then((view) => {
              if (!cancelled) {
                setEquipment(view);
              }
            })
            .catch(() => undefined); // имя оборудования некритично — останется id
        }
      })
      .catch((error) => {
        if (cancelled) {
          return;
        }
        setLoading(false);
        if (isApiError(error) && error.status === 404) {
          setNotFound(true);
          return;
        }
        setLoadFailed(true);
        showProblem(error);
      });
    return () => {
      cancelled = true;
    };
  }, [id, reloadKey]);

  /** «Назад к списку»: в пределах SPA — назад по истории (сохраняет фильтры списка),
   *  после deep-link (истории нет) — на список. */
  const goBackToList = () => {
    const idx = (window.history.state as { idx?: number } | null)?.idx ?? 0;
    if (idx > 0) {
      navigate(-1);
    } else {
      navigate('/dispatcher', { replace: true });
    }
  };

  if (notFound) {
    return (
      <Result
        status="404"
        title="Наряд не найден"
        subTitle="Наряд не существует или недоступен вашей роли."
        extra={
          <Button type="primary" onClick={() => navigate('/dispatcher')}>
            К списку нарядов
          </Button>
        }
      />
    );
  }

  if (loadFailed) {
    return (
      <Result
        status="error"
        title="Не удалось загрузить наряд"
        subTitle="Попробуйте повторить запрос."
        extra={
          <Button type="primary" onClick={() => setReloadKey((key) => key + 1)}>
            Повторить
          </Button>
        }
      />
    );
  }

  if (loading || !order) {
    return (
      <Flex justify="center" align="center" style={{ minHeight: 320 }}>
        <Spin />
      </Flex>
    );
  }

  const networkName = networks.find((n) => n.id === order.networkId)?.name ?? order.networkId;
  const template = order.checklistTemplate ?? [];

  return (
    <Flex vertical gap={16} data-testid="work-order-details">
      <Space wrap align="center">
        <Button onClick={goBackToList}>Назад к списку</Button>
        <Typography.Title level={4} style={{ margin: 0 }}>
          {order.number}
        </Typography.Title>
        <StatusBadge status={order.status} />
        <PriorityTag priority={order.priority} />
        <OriginTag origin={order.origin} />
      </Space>

      {/* W2-4 → W4-3 (issue #170) → W5-5 (issue #209) → W6-4 (issue #224): выбор панели
          действий по ролям — у техника (TECHNICIAN) TechnicianActionsPanel (свой наряд),
          у директора магазина (STORE_DIRECTOR) DirectorAcceptancePanel (свой магазин +
          SUBMITTED; чужой магазин/другой статус — панели нет), у подрядчика
          (CONTRACTOR_MANAGER) ContractorAssignPanel (свой подрядчик; NEW|REOPENED →
          назначить, ASSIGNED..IN_PROGRESS → переназначить), прочие роли — диспетчерская
          панель как раньше. Ответ действия не содержит агрегатов (их отдаёт только
          GET /{id}) — после успеха перечитываем карточку целиком (живая верификация
          W2-4: assign вернул view без истории/SLA). */}
      {user?.roles.includes('TECHNICIAN') ? (
        <TechnicianActionsPanel
          order={order}
          onUpdated={() => setReloadKey((key) => key + 1)}
        />
      ) : user?.roles.includes('STORE_DIRECTOR') ? (
        <DirectorAcceptancePanel
          order={order}
          onUpdated={() => setReloadKey((key) => key + 1)}
        />
      ) : user?.roles.includes('CONTRACTOR_MANAGER') ? (
        <ContractorAssignPanel
          order={order}
          onUpdated={() => setReloadKey((key) => key + 1)}
        />
      ) : (
        <WorkOrderActionsPanel
          order={order}
          onUpdated={() => setReloadKey((key) => key + 1)}
        />
      )}

      <Card size="small" title="Карточка наряда">
        <Descriptions bordered column={{ xs: 1, sm: 2 }}>
          <Descriptions.Item label="Магазин">{order.storeName ?? '—'}</Descriptions.Item>
          <Descriptions.Item label="Сеть">{networkName}</Descriptions.Item>
          <Descriptions.Item label="Оборудование">
            {equipment ? `${equipment.name} (${equipment.code})` : (order.equipmentId ?? '—')}
          </Descriptions.Item>
          <Descriptions.Item label="Название">{order.title}</Descriptions.Item>
          <Descriptions.Item label="Подрядчик">{order.contractorName ?? '—'}</Descriptions.Item>
          <Descriptions.Item label="Техник">{order.technicianName ?? '—'}</Descriptions.Item>
          <Descriptions.Item label="Плановое окно">
            {order.plannedWindowFrom || order.plannedWindowTo
              ? `${formatDateTime(order.plannedWindowFrom)} — ${formatDateTime(order.plannedWindowTo)}`
              : '—'}
          </Descriptions.Item>
          <Descriptions.Item label="Создан">
            <div>{formatDateTime(order.createdAt)}</div>
            {(order.createdByName || order.createdBy) && (
              <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                {order.createdByName ?? order.createdBy}
              </Typography.Text>
            )}
          </Descriptions.Item>
          <Descriptions.Item label="Принят">{formatDateTime(order.acceptedAt)}</Descriptions.Item>
          <Descriptions.Item label="Закрыт">{formatDateTime(order.closedAt)}</Descriptions.Item>
          {order.cancelReason && (
            <Descriptions.Item label="Причина отмены" span={2}>
              {order.cancelReason}
            </Descriptions.Item>
          )}
          {order.description && (
            <Descriptions.Item label="Описание" span={2}>
              {order.description}
            </Descriptions.Item>
          )}
        </Descriptions>
      </Card>

      <Card size="small" title="SLA-таймеры">
        <SlaPanel timers={order.slaTimers ?? []} />
      </Card>

      <Card size="small" title="История статусов">
        <HistoryTimeline history={order.statusHistory ?? []} />
      </Card>

      {/* W4-4 (#171): секция «Выполнение работ» техника — фото ДО/ПОСЛЕ, чек-лист, запчасти.
          Скрыта сама (не техник / чужой наряд / нет активного визита IN_PROGRESS); после
          успеха операций карточка перечитывается целиком (ответы без агрегатов — урок W2-4). */}
      <VisitExecutionPanel order={order} onUpdated={() => setReloadKey((key) => key + 1)} />

      <Card size="small" title="Визиты техника">
        {(order.visits ?? []).length === 0 ? (
          <EmptyHint text="Визитов нет" />
        ) : (
          <Flex vertical gap={8}>
            {(order.visits ?? []).map((visit) => (
              <VisitCard key={visit.id} visit={visit} template={template} />
            ))}
          </Flex>
        )}
      </Card>

      <Card size="small" title="Запчасти">
        {(order.parts ?? []).length === 0 ? (
          <EmptyHint text="Запчасти не зафиксированы" />
        ) : (
          <Table<PartConsumptionView>
            rowKey="id"
            columns={partColumns}
            dataSource={order.parts ?? []}
            pagination={false}
            size="small"
            /* #271: 6 колонок (фикс 390 + 2 flex) шире контента на 390px —
               внутренний скролл таблицы, как у «Мои наряды». */
            scroll={{ x: 700 }}
          />
        )}
      </Card>

      <Card size="small" title="Приёмки">
        {(order.acceptances ?? []).length === 0 ? (
          <EmptyHint text="Приёмок нет" />
        ) : (
          <Flex vertical gap={8}>
            {(order.acceptances ?? []).map((acceptance: AcceptanceView) => (
              <Card type="inner" size="small" key={acceptance.id} style={{ width: '100%' }}>
                <Space direction="vertical" size={4} style={{ display: 'flex' }}>
                  <Space size={8} wrap>
                    <Tag color={acceptance.decision === 'ACCEPTED' ? 'green' : 'red'}>
                      {acceptance.decision === 'ACCEPTED' ? 'Принят' : 'Отклонён'}
                    </Tag>
                    <Typography.Text>{formatDateTime(acceptance.decidedAt)}</Typography.Text>
                  </Space>
                  {acceptance.comment && <Typography.Text>{acceptance.comment}</Typography.Text>}
                  <Typography.Text type="secondary" style={{ fontSize: 12 }}>
                    Решение: {acceptance.decidedByName ?? acceptance.decidedBy}
                  </Typography.Text>
                </Space>
              </Card>
            ))}
          </Flex>
        )}
      </Card>

      <Card size="small" title="Акт выполненных работ">
        {!order.act ? (
          <EmptyHint text="Акт ещё не сформирован" />
        ) : (
          <Flex vertical gap={12}>
            <Descriptions column={{ xs: 1, sm: 3 }}>
              <Descriptions.Item label="Номер">{order.act.number}</Descriptions.Item>
              <Descriptions.Item label="Статус">
                <Tag color={ACT_STATUS_TAGS[order.act.status]?.color ?? 'default'}>
                  {ACT_STATUS_TAGS[order.act.status]?.label ?? order.act.status}
                </Tag>
              </Descriptions.Item>
              <Descriptions.Item label="Сумма">
                {order.act.amount.toLocaleString('ru-RU')} {order.act.currency}
              </Descriptions.Item>
            </Descriptions>
            {/* W6-5 (issue #225; решение владельца 2026-11-21 «оба»): подтверждение суммы
                операционной ролью прямо в карточке (подрядчик подтверждает свои акты из
                кабинета /contractor). Гейт: операционная роль + DRAFT (409 бэка из UI
                недостижим — CONFIRMED/CANCELLED без кнопки). Успех → перечитывание GET. */}
            {canConfirmAct && order.act.status === 'DRAFT' && (
              <Space wrap>
                <Button type="primary" onClick={() => setActToConfirm(order.act!)}>
                  Подтвердить акт
                </Button>
              </Space>
            )}
          </Flex>
        )}
      </Card>

      <Card size="small" title="Вложения">
        <AttachmentsSection order={order} />
      </Card>

      {actToConfirm && (
        <ConfirmActModal
          act={actToConfirm}
          onClose={() => setActToConfirm(null)}
          onDone={() => {
            setActToConfirm(null);
            setReloadKey((key) => key + 1);
          }}
        />
      )}
    </Flex>
  );
}

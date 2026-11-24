// Секция «Выполнение работ» техника в карточке наряда (issue W4-4/#171): активный
// визит IN_PROGRESS — фото ДО/ПОСЛЕ (multipart через api/visits.uploadPhoto, Bearer из
// памяти, clientOperationId — UUID на попытку), чек-лист (шаблонный ППР / свободный
// инцидентный — правило бэка Visit.checklistProblems: все пункты шаблона по id или ≥1 свой
// пункт текстом (label, без id — #183); ответ обязателен у каждого пункта) и запчасти ± (до
// submit; после — 409 →
// тост, кнопки не гейтит фронт — данные могли устареть, инстанция на бэке).
// Гейтинг секции: пользователь TECHNICIAN, свой наряд (technicianId === user.id),
// есть активный визит IN_PROGRESS; после submit визит COMPLETED → секция скрыта,
// снимок остаётся в read-only секциях карточки. Превью загруженных фото НЕ дублируем:
// секция «Вложения» карточки (W2-3) уже рендерит фото ДО/ПОСЛЕ с подписями из blob —
// перечитывание карточки после upload показывает новое фото там.
import { CameraOutlined, DeleteOutlined, PlusOutlined } from '@ant-design/icons';
import {
  Button,
  Card,
  Flex,
  Form,
  Input,
  InputNumber,
  Modal,
  Popconfirm,
  Segmented,
  Space,
  Table,
  Typography,
  Upload,
  message,
} from 'antd';
import type { ColumnsType } from 'antd/es/table';
import { useEffect, useMemo, useState } from 'react';
import { useAuth } from '../app/authContext';
import {
  addPart,
  deletePart,
  saveChecklist,
  uploadPhoto,
  type ChecklistItemUpdate,
  type PartConsumptionUpsert,
  type PartConsumptionView,
  type PhotoKind,
  type WorkOrderView,
} from '../api';
import { showProblem } from './notifications';

/** Ответ пункта чек-листа (контракт: OK/FAIL/NA — ответ обязателен, null бэк не принимает). */
type ChecklistAnswer = NonNullable<ChecklistItemUpdate['answer']>;

/** clientOperationId — UUID на попытку операции. crypto.randomUUID доступен только в
 *  secure context (localhost/HTTPS); вне его (http по LAN-IP) — UUID v4 из Math.random:
 *  здесь нужна уникальность, не криптостойкость. */
function newOperationId(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID();
  }
  return 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, (ch) => {
    const random = Math.floor(Math.random() * 16);
    const value = ch === 'x' ? random : (random & 0x3) | 0x8;
    return value.toString(16);
  });
}

/** Сегмент ответа чек-листа (подпись N/A — как в read-only карточке, W2-3). */
const ANSWER_OPTIONS: Array<{ label: string; value: ChecklistAnswer }> = [
  { label: 'OK', value: 'OK' },
  { label: 'FAIL', value: 'FAIL' },
  { label: 'N/A', value: 'NA' },
];

/** Свободный пункт чек-листа инцидента (наряд без шаблона): {label, answer, comment?} —
 *  id у него нет, строка идентифицируется позицией (#183). */
interface FreeChecklistRow {
  label: string;
  answer?: ChecklistAnswer;
  comment?: string;
}

interface PartFormValues {
  name: string;
  partCode?: string;
  quantity: number;
  unit?: string;
  unitPrice?: number;
  comment?: string;
}

interface VisitExecutionPanelProps {
  order: WorkOrderView;
  /** Карточка перечитывается целиком (ответы операций агрегатов не содержат — урок W2-4). */
  onUpdated: () => void;
}

/** Секция исполнения активного визита. Условия видимости (см. докстринг файла) не
 *  выполнены — компонент не рендерит ничего (секция скрыта). */
export function VisitExecutionPanel({ order, onUpdated }: VisitExecutionPanelProps) {
  const { user } = useAuth();

  const template = useMemo(() => order.checklistTemplate ?? [], [order.checklistTemplate]);
  const hasTemplate = template.length > 0;
  // Активный визит — последний из IN_PROGRESS (после submit visits содержат COMPLETED — секция скрыта).
  const activeVisit = useMemo(() => {
    const inProgress = (order.visits ?? []).filter((visit) => visit.status === 'IN_PROGRESS');
    return inProgress[inProgress.length - 1] ?? null;
  }, [order.visits]);

  // Чек-лист: предзаполнение из visit.checklistResult (перечитывание карточки после
  // успеха ремоунтит панель — состояние пересобирается от свежего агрегата).
  const [templateState, setTemplateState] = useState<Record<string, { answer?: ChecklistAnswer; comment: string }>>({});
  const [freeRows, setFreeRows] = useState<FreeChecklistRow[]>([]);
  const [savingChecklist, setSavingChecklist] = useState(false);
  const [uploadingKind, setUploadingKind] = useState<PhotoKind | null>(null);
  const [partModalOpen, setPartModalOpen] = useState(false);
  const [submittingPart, setSubmittingPart] = useState(false);
  const [deletingPartId, setDeletingPartId] = useState<string | null>(null);
  const [partForm] = Form.useForm<PartFormValues>();

  useEffect(() => {
    const saved = activeVisit?.checklistResult ?? [];
    if (hasTemplate) {
      setTemplateState(
        Object.fromEntries(
          template.map((item) => {
            const answered = saved.find((entry) => 'id' in entry && entry.id === item.id);
            return [item.id, { answer: answered?.answer, comment: answered?.comment ?? '' }];
          }),
        ),
      );
    } else {
      setFreeRows(
        saved.map((entry) => ({
          label: 'label' in entry ? entry.label : '',
          answer: entry.answer,
          comment: entry.comment ?? '',
        })),
      );
    }
  }, [activeVisit, hasTemplate, template]);

  if (!user || !user.roles.includes('TECHNICIAN') || order.technicianId !== user.id || !activeVisit) {
    return null;
  }

  /** Пункт к сохранению: ровно одно из id | label (контракт oneOf), answer без null (бэк:
   *  «Не указан ответ…»), комментарий — только непустой. */
  const toChecklistItem = (
    ref: { id: string } | { label: string },
    state: { answer?: ChecklistAnswer; comment?: string },
  ): ChecklistItemUpdate => ({
    ...ref,
    answer: state.answer as ChecklistAnswer,
    ...(state.comment && state.comment.trim() ? { comment: state.comment.trim() } : null),
  });

  const checklistComplete = hasTemplate
    ? template.every((item) => templateState[item.id]?.answer)
    : freeRows.length > 0 && freeRows.every((row) => row.label.trim() !== '' && row.answer);

  const handleSaveChecklist = () => {
    const items = hasTemplate
      ? template.map((item) => toChecklistItem({ id: item.id }, templateState[item.id] ?? {}))
      : freeRows.map((row) => toChecklistItem({ label: row.label.trim() }, row));
    setSavingChecklist(true);
    saveChecklist(activeVisit.id, items)
      .then(() => {
        message.success('Чек-лист сохранён');
        onUpdated();
      })
      .catch((error) => showProblem(error))
      .finally(() => setSavingChecklist(false));
  };

  const handleUpload = (file: File, kind: PhotoKind) => {
    setUploadingKind(kind);
    uploadPhoto(activeVisit.id, file, kind, newOperationId())
      .then(() => {
        message.success(
          kind === 'PHOTO_BEFORE'
            ? 'Фото ДО работ загружено'
            : kind === 'PHOTO_AFTER'
              ? 'Фото ПОСЛЕ работ загружено'
              : 'Фото чек-листа загружено',
        );
        onUpdated();
      })
      .catch((error) => showProblem(error))
      .finally(() => setUploadingKind(null));
  };

  const handleDeletePart = (part: PartConsumptionView) => {
    setDeletingPartId(part.id);
    deletePart(part.id)
      .then(() => {
        message.success('Запчасть удалена');
        onUpdated();
      })
      .catch((error) => showProblem(error))
      .finally(() => setDeletingPartId(null));
  };

  const handlePartSubmit = (values: PartFormValues) => {
    const part: PartConsumptionUpsert = {
      name: values.name.trim(),
      quantity: values.quantity,
      ...(values.partCode && values.partCode.trim() ? { partCode: values.partCode.trim() } : null),
      unit: values.unit?.trim() || 'шт',
      ...(values.unitPrice != null ? { unitPrice: values.unitPrice } : null),
      ...(values.comment && values.comment.trim() ? { comment: values.comment.trim() } : null),
    };
    setSubmittingPart(true);
    addPart(activeVisit.id, part)
      .then(() => {
        message.success('Запчасть добавлена');
        setPartModalOpen(false);
        onUpdated();
      })
      .catch((error) => showProblem(error))
      .finally(() => setSubmittingPart(false));
  };

  /** Ответ Segmented: AntD отдаёт string | number — тут всегда ключ из ANSWER_OPTIONS. */
  const answerOf = (value: string | number): ChecklistAnswer => value as ChecklistAnswer;

  /** Компактный список частей наряда; удаление — только у записей текущего техника. */
  const partColumns: ColumnsType<PartConsumptionView> = [
    {
      title: 'Наименование',
      dataIndex: 'name',
      key: 'name',
      ellipsis: true,
      render: (name: string, part) => (
        <Space size={4} wrap>
          <Typography.Text>{name}</Typography.Text>
          {part.partCode ? <Typography.Text type="secondary">({part.partCode})</Typography.Text> : null}
        </Space>
      ),
    },
    { title: 'Кол-во', key: 'quantity', width: 100, render: (_, part) => `${part.quantity} ${part.unit}` },
    {
      title: 'Цена за ед.',
      dataIndex: 'unitPrice',
      key: 'unitPrice',
      width: 110,
      align: 'right',
      render: (unitPrice?: number | null) => (unitPrice == null ? '—' : unitPrice),
    },
    {
      title: '',
      key: 'actions',
      width: 110,
      render: (_, part) =>
        part.recordedBy === user.id ? (
          <Popconfirm
            title={`Удалить запчасть «${part.name}»`}
            description="Запись расхода будет удалена."
            okText="Удалить"
            cancelText="Отмена"
            okButtonProps={{ danger: true }}
            onConfirm={() => handleDeletePart(part)}
          >
            <Button
              type="link"
              size="small"
              danger
              loading={deletingPartId === part.id}
              aria-label={`Удалить запчасть ${part.name}`}
            >
              Удалить
            </Button>
          </Popconfirm>
        ) : null,
    },
  ];

  return (
    <Card size="small" title="Выполнение работ" data-testid="visit-execution-panel">
      <Flex vertical gap={16}>
        {/* ===== Фото ДО/ПОСЛЕ: multipart через api/visits (Bearer из памяти, clientOperationId) ===== */}
        <Flex vertical gap={8}>
          <Typography.Title level={5} style={{ margin: 0 }}>
            Фото
          </Typography.Title>
          <Space wrap size={16}>
            <div data-testid="upload-photo-before">
              <Upload
                accept="image/*"
                capture="environment"
                showUploadList={false}
                beforeUpload={(file) => {
                  handleUpload(file, 'PHOTO_BEFORE');
                  return false; // AntD не отправляет сам — POST делает uploadPhoto
                }}
              >
                <Button size="large" icon={<CameraOutlined />} loading={uploadingKind === 'PHOTO_BEFORE'}>
                  Фото ДО работ
                </Button>
              </Upload>
            </div>
            <div data-testid="upload-photo-after">
              <Upload
                accept="image/*"
                capture="environment"
                showUploadList={false}
                beforeUpload={(file) => {
                  handleUpload(file, 'PHOTO_AFTER');
                  return false;
                }}
              >
                <Button size="large" icon={<CameraOutlined />} loading={uploadingKind === 'PHOTO_AFTER'}>
                  Фото ПОСЛЕ работ
                </Button>
              </Upload>
            </div>
            {/* #179: CHECKLIST_PHOTO — фото-доказательство по пункту чек-листа; привязка
                к конкретному пункту вне контракта (см. issue, вне границ) */}
            <div data-testid="upload-checklist-photo">
              <Upload
                accept="image/*"
                capture="environment"
                showUploadList={false}
                beforeUpload={(file) => {
                  handleUpload(file, 'CHECKLIST_PHOTO');
                  return false;
                }}
              >
                <Button size="large" icon={<CameraOutlined />} loading={uploadingKind === 'CHECKLIST_PHOTO'}>
                  Фото чек-листа
                </Button>
              </Upload>
            </div>
          </Space>
          <Typography.Text type="secondary" style={{ fontSize: 12 }}>
            Загруженные фото видны в разделе «Вложения» ниже.
          </Typography.Text>
        </Flex>

        {/* ===== Чек-лист: шаблонный (ППР) или свободный (инцидент) ===== */}
        <Flex vertical gap={8}>
          <Typography.Title level={5} style={{ margin: 0 }}>
            Чек-лист
          </Typography.Title>
          {hasTemplate ? (
            <Flex vertical gap={12}>
              {template.map((item) => {
                const state = templateState[item.id] ?? {};
                return (
                  <Flex key={item.id} vertical gap={4} data-testid={`checklist-item-${item.id}`}>
                    <Flex justify="space-between" align="center" gap={8} wrap="wrap">
                      <Typography.Text strong>{item.label}</Typography.Text>
                      <Segmented
                        options={ANSWER_OPTIONS}
                        value={state.answer ?? ''}
                        onChange={(value) =>
                          setTemplateState((prev) => ({
                            ...prev,
                            [item.id]: { ...prev[item.id], answer: answerOf(value) },
                          }))
                        }
                      />
                    </Flex>
                    <Input
                      placeholder="Комментарий (опционально)"
                      value={state.comment ?? ''}
                      onChange={(event) =>
                        setTemplateState((prev) => ({
                          ...prev,
                          [item.id]: { ...prev[item.id], comment: event.target.value },
                        }))
                      }
                      allowClear
                    />
                  </Flex>
                );
              })}
            </Flex>
          ) : (
            <Flex vertical gap={8}>
              {freeRows.map((row, index) => (
                <Flex key={index} vertical gap={4} data-testid={`checklist-item-${index}`}>
                  <Flex gap={8} align="center" wrap="wrap">
                    <Input
                      placeholder="Текст пункта"
                      value={row.label}
                      maxLength={200}
                      aria-label={`Текст пункта ${index + 1}`}
                      onChange={(event) =>
                        setFreeRows((prev) =>
                          prev.map((item, i) => (i === index ? { ...item, label: event.target.value } : item)),
                        )
                      }
                      style={{ flex: '1 1 200px' }}
                    />
                    <Segmented
                      options={ANSWER_OPTIONS}
                      value={row.answer ?? ''}
                      onChange={(value) =>
                        setFreeRows((prev) =>
                          prev.map((item, i) => (i === index ? { ...item, answer: answerOf(value) } : item)),
                        )
                      }
                    />
                    <Button
                      type="text"
                      danger
                      icon={<DeleteOutlined />}
                      aria-label="Удалить пункт"
                      onClick={() => setFreeRows((prev) => prev.filter((_, i) => i !== index))}
                    />
                  </Flex>
                  <Input
                    placeholder="Комментарий (опционально)"
                    value={row.comment ?? ''}
                    onChange={(event) =>
                      setFreeRows((prev) =>
                        prev.map((item, i) => (i === index ? { ...item, comment: event.target.value } : item)),
                      )
                    }
                    allowClear
                  />
                </Flex>
              ))}
              {freeRows.length === 0 && (
                <Typography.Text type="secondary">
                  Добавьте хотя бы один пункт — без чек-листа наряд сдать нельзя.
                </Typography.Text>
              )}
              <div>
                <Button
                  icon={<PlusOutlined />}
                  onClick={() =>
                    setFreeRows((prev) => [...prev, { label: '', answer: undefined, comment: '' }])
                  }
                >
                  Добавить пункт
                </Button>
              </div>
            </Flex>
          )}
          <div>
            <Button
              type="primary"
              size="large"
              disabled={!checklistComplete}
              loading={savingChecklist}
              onClick={handleSaveChecklist}
            >
              Сохранить чек-лист
            </Button>
          </div>
        </Flex>

        {/* ===== Запчасти: компактный список + добавление (Modal) / удаление своей записи ===== */}
        <Flex vertical gap={8}>
          <Typography.Title level={5} style={{ margin: 0 }}>
            Запчасти
          </Typography.Title>
          <Table<PartConsumptionView>
            rowKey="id"
            size="small"
            columns={partColumns}
            dataSource={order.parts ?? []}
            pagination={false}
            locale={{ emptyText: 'Запчастей пока нет' }}
            /* #271: без scroll.x таблица (колонки 320px + наименование) шире
               контента на 390px — распирает страницу; внутренний скролл, как
               у «Мои наряды». */
            scroll={{ x: 520 }}
          />
          <div>
            <Button
              type="primary"
              size="large"
              icon={<PlusOutlined />}
              onClick={() => {
                partForm.resetFields();
                setPartModalOpen(true);
              }}
            >
              Добавить запчасть
            </Button>
          </div>
        </Flex>
      </Flex>

      {/* Форма расхода запчасти: name и quantity (больше нуля) обязательны, unit default «шт», comment ≤500. */}
      <Modal
        open={partModalOpen}
        title="Добавить запчасть"
        okText="Добавить"
        cancelText="Отмена"
        confirmLoading={submittingPart}
        onOk={() => partForm.submit()}
        onCancel={() => setPartModalOpen(false)}
        destroyOnHidden
      >
        <Form form={partForm} layout="vertical" initialValues={{ unit: 'шт' }} onFinish={handlePartSubmit}>
          <Form.Item
            name="name"
            label="Наименование"
            rules={[{ required: true, whitespace: true, message: 'Укажите наименование запчасти' }]}
          >
            <Input placeholder="Наименование запчасти" />
          </Form.Item>
          <Form.Item name="partCode" label="Код запчасти">
            <Input placeholder="Код запчасти (опционально)" allowClear />
          </Form.Item>
          <Form.Item
            name="quantity"
            label="Количество"
            rules={[
              { required: true, message: 'Укажите количество (больше нуля)' },
              {
                validator: (_, value: number | null) =>
                  value == null || value > 0
                    ? Promise.resolve()
                    : Promise.reject(new Error('Укажите количество (больше нуля)')),
              },
            ]}
          >
            <InputNumber min={0} style={{ width: '100%' }} placeholder="Количество (больше нуля)" />
          </Form.Item>
          <Form.Item name="unit" label="Единица измерения">
            <Input placeholder="Единица измерения" />
          </Form.Item>
          <Form.Item name="unitPrice" label="Цена за единицу">
            <InputNumber min={0} style={{ width: '100%' }} placeholder="Цена за единицу (опционально)" />
          </Form.Item>
          <Form.Item name="comment" label="Комментарий">
            <Input.TextArea rows={2} maxLength={500} placeholder="Комментарий (до 500 символов, опционально)" />
          </Form.Item>
        </Form>
      </Modal>
    </Card>
  );
}

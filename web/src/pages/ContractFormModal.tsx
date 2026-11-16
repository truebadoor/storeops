// Модал создания/редактирования договора (issue W3-6): POST /api/contracts (ADMIN)
// или PATCH /api/contracts/{id}. Обязательные поля — contractorId, networkId, number,
// validFrom, validUntil (окончание строго позже начала); зоны — multi-select из
// справочника. На редактировании скалярные поля сохраняются PATCH, набор зон —
// отдельным PUT /{id}/zones («отдельное управление набором зон», замена целиком).
// Подрядчик/сеть менять можно только в черновике (правило core) — в остальных статусах
// селекты заблокированы. 400 → инлайн-ошибки, 403/409 → тост problem+json.
import { DatePicker, Form, Input, Modal, Select, message } from 'antd';
import dayjs, { type Dayjs } from 'dayjs';
import { useState } from 'react';
import {
  createContract,
  replaceContractZones,
  updateContract,
  type ContractorView,
  type ContractUpsert,
  type ContractView,
  type NetworkView,
  type ServiceZoneView,
} from '../api';
import { applyProblemErrors } from '../components';

interface ContractFormModalProps {
  /** null — создание; запись — редактирование (форма предзаполняется). */
  contract: ContractView | null;
  contractors: ContractorView[];
  networks: NetworkView[];
  zones: ServiceZoneView[];
  onClose: () => void;
  onSaved: (contract: ContractView) => void;
}

/** Значения формы: даты — dayjs, зоны — массив id. */
interface ContractFormValues {
  contractorId?: string;
  networkId?: string;
  number?: string;
  validFrom?: Dayjs;
  validUntil?: Dayjs;
  zoneIds?: string[];
}

/** Имена полей формы — для маппинга problem+json errors («поле: сообщение»). */
const FORM_FIELDS = [
  'contractorId',
  'networkId',
  'number',
  'validFrom',
  'validUntil',
  'zoneIds',
] as const;

const datePickerProps = { format: 'YYYY-MM-DD', style: { width: '100%' } } as const;

export function ContractFormModal({
  contract,
  contractors,
  networks,
  zones,
  onClose,
  onSaved,
}: ContractFormModalProps) {
  const [form] = Form.useForm<ContractFormValues>();
  const [submitting, setSubmitting] = useState(false);
  const editing = contract !== null;
  // Подрядчик/сеть неизменяемы вне черновика (правило core: смена только в DRAFT).
  const partiesLocked = editing && contract?.status !== 'DRAFT';

  const contractorOptions = contractors.map((c) => ({ value: c.id, label: c.name }));
  const networkOptions = networks.map((n) => ({ value: n.id, label: n.name }));
  const zoneOptions = zones.map((z) => ({ value: z.id, label: z.name }));

  const initialValues: ContractFormValues = {
    contractorId: contract?.contractorId ?? '',
    networkId: contract?.networkId ?? '',
    number: contract?.number ?? '',
    validFrom: contract?.validFrom ? dayjs(contract.validFrom) : undefined,
    validUntil: contract?.validUntil ? dayjs(contract.validUntil) : undefined,
    zoneIds: contract?.zoneIds ?? [],
  };

  const onFinish = (values: ContractFormValues) => {
    // Валидация гарантирует обязательные поля.
    const scalars: ContractUpsert = {
      contractorId: values.contractorId!,
      networkId: values.networkId!,
      number: (values.number ?? '').trim(),
      validFrom: values.validFrom!.format('YYYY-MM-DD'),
      validUntil: values.validUntil!.format('YYYY-MM-DD'),
    };
    const zoneIds = values.zoneIds ?? [];
    setSubmitting(true);
    const result = contract
      ? // PATCH скалярных полей, затем отдельный PUT набора зон
        updateContract(contract.id, scalars).then((saved) =>
          replaceContractZones(contract.id, zoneIds).then(() => saved),
        )
      : createContract({ ...scalars, zoneIds });
    result
      .then((saved) => {
        message.success(editing ? 'Договор изменён' : 'Договор создан');
        onSaved(saved);
      })
      .catch((error: unknown) => applyProblemErrors(form, error, FORM_FIELDS))
      .finally(() => setSubmitting(false));
  };

  return (
    <Modal
      open
      title={editing ? 'Изменить договор' : 'Новый договор'}
      okText={editing ? 'Сохранить' : 'Создать'}
      cancelText="Отмена"
      confirmLoading={submitting}
      onOk={() => form.submit()}
      onCancel={onClose}
      destroyOnHidden
    >
      <Form form={form} layout="vertical" initialValues={initialValues} onFinish={onFinish}>
        <Form.Item
          name="contractorId"
          label="Подрядчик"
          rules={[{ required: true, message: 'Подрядчик обязателен' }]}
        >
          <Select
            placeholder="Выберите подрядчика"
            options={contractorOptions}
            virtual={false}
            showSearch
            optionFilterProp="label"
            disabled={partiesLocked}
          />
        </Form.Item>
        <Form.Item
          name="networkId"
          label="Сеть"
          rules={[{ required: true, message: 'Сеть обязательна' }]}
        >
          <Select
            placeholder="Выберите сеть"
            options={networkOptions}
            virtual={false}
            showSearch
            optionFilterProp="label"
            disabled={partiesLocked}
          />
        </Form.Item>
        <Form.Item
          name="number"
          label="Номер"
          rules={[{ required: true, message: 'Номер обязателен' }]}
        >
          <Input placeholder="Например: AL-2026/001" />
        </Form.Item>
        <Form.Item
          name="validFrom"
          label="Действует с"
          rules={[{ required: true, message: 'Дата начала обязательна' }]}
        >
          <DatePicker {...datePickerProps} placeholder="дд.мм.гггг" />
        </Form.Item>
        <Form.Item
          name="validUntil"
          label="Действует по"
          dependencies={['validFrom']}
          rules={[
            { required: true, message: 'Дата окончания обязательна' },
            {
              validator: async (_, value: Dayjs | undefined) => {
                const from = form.getFieldValue('validFrom') as Dayjs | undefined;
                if (value && from && !value.isAfter(from, 'day')) {
                  throw new Error('Окончание должно быть позже начала');
                }
              },
            },
          ]}
        >
          <DatePicker {...datePickerProps} placeholder="дд.мм.гггг" />
        </Form.Item>
        <Form.Item
          name="zoneIds"
          label="Зоны обслуживания"
          extra="Набор зон договора; можно изменить и позже."
        >
          <Select
            mode="multiple"
            placeholder="Выберите зоны"
            options={zoneOptions}
            virtual={false}
            allowClear
          />
        </Form.Item>
      </Form>
    </Modal>
  );
}

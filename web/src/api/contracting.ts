// Подрядчики, договоры и SLA-политики (docs/api/openapi.yaml, тег contracting).
// Серверная пагинация (page/size), пустые фильтры не отправляются (omitEmptyQuery).
// DELETE в контракте нет — архивация односторонняя; ЖЦ договора: DRAFT →
// activate (нужна хотя бы одна зона) → ACTIVE → terminate → TERMINATED, EXPIRED
// присваивается по сроку (авто-EXPIRED — backlog P2). Ошибки наружу отдаёт
// интерцептор http.ts как ApiError (problem+json): 400/403/409.
import { http } from './http';
import { omitEmptyQuery } from './query';
import type {
  ContractorUpsert,
  ContractorView,
  ContractStatus,
  ContractUpsert,
  ContractView,
  DirectoryStatus,
  PageEnvelope,
  Priority,
  SlaPolicyUpsert,
  SlaPolicyView,
} from './types';

/** Фильтры GET /api/contractors; зона/сеть — через активные договоры подрядчика. */
export interface ContractorListParams {
  zoneId?: string;
  networkId?: string;
  status?: DirectoryStatus;
  page?: number;
  size?: number;
}

/** Фильтры GET /api/contracts. */
export interface ContractListParams {
  networkId?: string;
  contractorId?: string;
  status?: ContractStatus;
  page?: number;
  size?: number;
}

/** Фильтры GET /api/sla-policies. */
export interface SlaPolicyListParams {
  priority?: Priority;
  page?: number;
  size?: number;
}

/** Тело PUT /api/contracts/{id}/zones (inline-схема openapi) — набор заменяется целиком. */
export interface ContractZonesRequest {
  zoneIds: string[];
}

/** Список подрядчиков страницей (GET /api/contractors). */
export async function listContractorsPage(
  params: ContractorListParams = {},
): Promise<PageEnvelope<ContractorView>> {
  const { data } = await http.get<PageEnvelope<ContractorView>>('/api/contractors', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Подрядчик по id (GET /api/contractors/{id}). */
export async function getContractor(id: string): Promise<ContractorView> {
  const { data } = await http.get<ContractorView>(`/api/contractors/${id}`);
  return data;
}

/** Создать подрядчика (POST /api/contractors, ADMIN); 409 — дубликат ИНН. */
export async function createContractor(request: ContractorUpsert): Promise<ContractorView> {
  const { data } = await http.post<ContractorView>('/api/contractors', request);
  return data;
}

/** Изменить подрядчика (PATCH /api/contractors/{id}, ADMIN). */
export async function updateContractor(
  id: string,
  request: ContractorUpsert,
): Promise<ContractorView> {
  const { data } = await http.patch<ContractorView>(`/api/contractors/${id}`, request);
  return data;
}

/** Архивировать подрядчика (POST /api/contractors/{id}/archive, ADMIN); 409 — есть
 *  незавершённые договоры. */
export async function archiveContractor(id: string): Promise<ContractorView> {
  const { data } = await http.post<ContractorView>(`/api/contractors/${id}/archive`);
  return data;
}

/** Список договоров страницей (GET /api/contracts). */
export async function listContractsPage(
  params: ContractListParams = {},
): Promise<PageEnvelope<ContractView>> {
  const { data } = await http.get<PageEnvelope<ContractView>>('/api/contracts', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** Договор по id (GET /api/contracts/{id}) — с набором зон. */
export async function getContract(id: string): Promise<ContractView> {
  const { data } = await http.get<ContractView>(`/api/contracts/${id}`);
  return data;
}

/** Создать договор (POST /api/contracts, ADMIN); 409 — дубликат (networkId, number). */
export async function createContract(request: ContractUpsert): Promise<ContractView> {
  const { data } = await http.post<ContractView>('/api/contracts', request);
  return data;
}

/** Изменить договор (PATCH /api/contracts/{id}, ADMIN). */
export async function updateContract(id: string, request: ContractUpsert): Promise<ContractView> {
  const { data } = await http.patch<ContractView>(`/api/contracts/${id}`, request);
  return data;
}

/** Заменить набор зон обслуживания договора (PUT /api/contracts/{id}/zones, ADMIN). */
export async function replaceContractZones(id: string, zoneIds: string[]): Promise<ContractView> {
  const { data } = await http.put<ContractView>(`/api/contracts/${id}/zones`, { zoneIds });
  return data;
}

/** Активировать договор (POST /api/contracts/{id}/activate, ADMIN); 409 — нет зон. */
export async function activateContract(id: string): Promise<ContractView> {
  const { data } = await http.post<ContractView>(`/api/contracts/${id}/activate`);
  return data;
}

/** Расторгнуть договор (POST /api/contracts/{id}/terminate, ADMIN). */
export async function terminateContract(id: string): Promise<ContractView> {
  const { data } = await http.post<ContractView>(`/api/contracts/${id}/terminate`);
  return data;
}

/** Список SLA-политик страницей (GET /api/sla-policies). */
export async function listSlaPoliciesPage(
  params: SlaPolicyListParams = {},
): Promise<PageEnvelope<SlaPolicyView>> {
  const { data } = await http.get<PageEnvelope<SlaPolicyView>>('/api/sla-policies', {
    params: omitEmptyQuery(params),
  });
  return data;
}

/** SLA-политика по id (GET /api/sla-policies/{id}). */
export async function getSlaPolicy(id: string): Promise<SlaPolicyView> {
  const { data } = await http.get<SlaPolicyView>(`/api/sla-policies/${id}`);
  return data;
}

/** Создать SLA-политику (POST /api/sla-policies, ADMIN); 409 — дубликат code. */
export async function createSlaPolicy(request: SlaPolicyUpsert): Promise<SlaPolicyView> {
  const { data } = await http.post<SlaPolicyView>('/api/sla-policies', request);
  return data;
}

/** Изменить SLA-политику (PATCH /api/sla-policies/{id}, ADMIN). */
export async function updateSlaPolicy(
  id: string,
  request: SlaPolicyUpsert,
): Promise<SlaPolicyView> {
  const { data } = await http.patch<SlaPolicyView>(`/api/sla-policies/${id}`, request);
  return data;
}

/** Архивировать SLA-политику (POST /api/sla-policies/{id}/archive, W3-1, ADMIN);
 *  409 — на политику ссылаются активные ППР-планы. */
export async function archiveSlaPolicy(id: string): Promise<SlaPolicyView> {
  const { data } = await http.post<SlaPolicyView>(`/api/sla-policies/${id}/archive`);
  return data;
}

// Исполнительский контур техника по контракту (docs/api/openapi.yaml, тег visits):
// чек-ин (гео), фото визита (multipart), чек-лист, запчасти. Переходы статусов
// наряда (acknowledge/en-route/submit) — в workOrders.ts. Ошибки наружу отдаёт
// интерцептор http.ts как ApiError (problem+json; 409 — повторный чек-ин/гейт submit).
import { http } from './http';
import type {
  AttachmentView,
  CheckInRequest,
  ChecklistItemUpdate,
  ChecklistUpdateRequest,
  PartConsumptionUpsert,
  PartConsumptionView,
  PhotoKind,
  VisitView,
} from './types';

/** Чек-ин техника на объекте (EN_ROUTE|REOPENED → IN_PROGRESS; в IN_PROGRESS — идемпотентный
 *  no-op бэка). geofenceOk вычисляет бэк по координатам магазина (радиус 300 м; вне радиуса
 *  визит создаётся с false — допустимо). clientOperationId — UUID на попытку: повтор с тем же
 *  id возвращает существующий визит (200), без него повторный чек-ин — 409. 201 → VisitView. */
export async function checkIn(workOrderId: string, body: CheckInRequest): Promise<VisitView> {
  const { data } = await http.post<VisitView>(`/api/work-orders/${workOrderId}/check-in`, body);
  return data;
}

/** Загрузить фото визита (свой визит, visit.status = IN_PROGRESS) — multipart/form-data
 *  чистым axios, не AntD Upload action: нужен Bearer из памяти и clientOperationId.
 *  Явный Content-Type обязателен — иначе дефолтный application/json POST заставит axios
 *  превратить FormData в JSON. 413 — размер файла (лимит nginx 25m). 201 → AttachmentView. */
export async function uploadPhoto(
  visitId: string,
  file: File,
  kind: PhotoKind,
  clientOperationId?: string,
): Promise<AttachmentView> {
  const form = new FormData();
  form.append('file', file);
  form.append('kind', kind);
  if (clientOperationId) {
    form.append('clientOperationId', clientOperationId);
  }
  const { data } = await http.post<AttachmentView>(`/api/visits/${visitId}/photos`, form, {
    headers: { 'Content-Type': 'multipart/form-data' },
  });
  return data;
}

/** Сохранить результат чек-листа визита (свой визит): PUT перезаписывает чек-лист целиком.
 *  Правило бэка: шаблон непустой — покрываются все пункты шаблона, вне-шаблонные id запрещены;
 *  шаблон пустой (инциденты) — минимум одна запись, id произвольные. 200 → VisitView. */
export async function saveChecklist(
  visitId: string,
  items: ChecklistItemUpdate[],
): Promise<VisitView> {
  const request: ChecklistUpdateRequest = { items };
  const { data } = await http.put<VisitView>(`/api/visits/${visitId}/checklist`, request);
  return data;
}

/** Добавить расход запчасти по визиту (свой визит; quantity > 0; unit по умолчанию бэка — «шт»).
 *  201 → PartConsumptionView. */
export async function addPart(
  visitId: string,
  part: PartConsumptionUpsert,
): Promise<PartConsumptionView> {
  const { data } = await http.post<PartConsumptionView>(`/api/visits/${visitId}/parts`, part);
  return data;
}

/** Удалить запись расхода запчасти (автор записи или DISPATCHER) — только до submit наряда;
 *  после submit — 409. 204 без тела. */
export async function deletePart(partId: string): Promise<void> {
  await http.delete(`/api/parts/${partId}`);
}

// Node-only хелперы живого DOM-прогона (#237): вынесены из harness.tsx, чтобы
// браузерный tsconfig остался чист от node-типов (types: ["node"] убран из
// web/tsconfig.json; этот файл компилируется отдельным tsconfig.livedom.json,
// который включает node-типы и исключён из app-конфигурации).
//
// Файл не содержит тестов: запуск — только через раннер
// `bash scripts/dom-regression.sh` (STOREOPS_LIVE=1).
import axiosDefault from 'axios';
import { pngBytes } from './harness';

/** POST фото multipart'ом через form-data (штатный node-путь axios http-адаптера):
 *  jsdom-FormData/File не сериализуются, а ручной boundary — 413 (наблюдение
 *  liveDom-прогона W4-4). Возвращает HTTP-код. */
export async function postPhotoMultipart(
  coreUrl: string,
  token: string,
  visitId: string,
  kind: 'PHOTO_BEFORE' | 'PHOTO_AFTER' | 'CHECKLIST_PHOTO',
  clientOperationId: string,
): Promise<number> {
  // eslint-disable-next-line @typescript-eslint/no-require-imports
  const NodeFormData = require('form-data');
  const form = new NodeFormData();
  form.append('file', Buffer.from(pngBytes()), { filename: 'live.png', contentType: 'image/png' });
  form.append('kind', kind);
  form.append('clientOperationId', clientOperationId);
  const response = await axiosDefault.post(`${coreUrl}/api/visits/${visitId}/photos`, form, {
    headers: { Authorization: `Bearer ${token}`, ...form.getHeaders() },
    adapter: 'http',
  });
  return response.status;
}

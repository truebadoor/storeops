// Инлайн-ошибки полей из problem+json (W1-2): errors — массив строк «поле: сообщение».
// Общее для форм справочников (issue W3-3): 400 с errors → подсветка полей,
// 403/409 (без errors) → тост showProblem. Форма не очищается — пользователь
// правит значения и повторяет отправку.
import type { FormInstance } from 'antd';
import { isApiError } from '../api';
import { showProblem } from './notifications';

/** Раскладывает ApiError.errors по полям формы; что не легло на поля — тостом. */
export function applyProblemErrors(
  form: Pick<FormInstance, 'setFields'>,
  error: unknown,
  fieldNames: readonly string[],
): void {
  if (!isApiError(error) || error.errors.length === 0) {
    showProblem(error);
    return;
  }
  const mapped = error.errors
    .map((line) => {
      const sep = line.indexOf(':');
      const name = sep > 0 ? line.slice(0, sep).trim() : '';
      return { name, errors: [sep > 0 ? line.slice(sep + 1).trim() : line] };
    })
    .filter((item) => fieldNames.includes(item.name));
  if (mapped.length === 0) {
    showProblem(error);
    return;
  }
  form.setFields(mapped);
}

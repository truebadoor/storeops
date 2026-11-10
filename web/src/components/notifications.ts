// Глобальные уведомления об ошибках API (AntD notification) — helper из issue W1-2.
// Тексты сообщений формирует ApiError (src/api/problem.ts); здесь — только раскладка тоста:
// заголовок = status/title, тело = detail (+ список ошибок валидации), network — своя формулировка.
import { notification } from 'antd';
import { ApiError, toApiError } from '../api/problem';

export function showProblem(error: unknown): void {
  const e: ApiError = toApiError(error);

  const message =
    e.kind === 'network'
      ? 'Сервер недоступен'
      : e.kind === 'problem'
        ? [e.status, e.title].filter(Boolean).join(' · ')
        : e.status > 0
          ? `Ошибка HTTP ${e.status}`
          : 'Ошибка приложения';

  const descriptionParts: string[] = [];
  if (e.kind !== 'network' && e.detail) {
    descriptionParts.push(e.detail);
  }
  for (const line of e.errors) {
    descriptionParts.push(`• ${line}`);
  }
  if (descriptionParts.length === 0) {
    descriptionParts.push(e.message);
  }

  notification.error({
    message,
    description: descriptionParts.join('\n'),
    placement: 'top',
  });
}

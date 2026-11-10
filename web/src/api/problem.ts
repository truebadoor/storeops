// Разбор ошибок API — единый контракт бэка: RFC 7807 problem+json
// (docs/api/openapi.yaml, components.schemas.ProblemDetail).
// Фикстуры живых ответов и наблюдения по контракту: ./fixtures/README.md.
import { isAxiosError } from 'axios';

/** Откуда взялась ошибка — определяет формулировку уведомления (см. showProblem). */
export type ApiErrorKind =
  /** Бэк ответил problem+json — контрактный путь, поля из тела ответа. */
  | 'problem'
  /** Ответ не по контракту (иной JSON, HTML-страница) или ошибка вне axios. */
  | 'bad-response'
  /** Ответа нет: сервер недоступен или истёк timeout. */
  | 'network';

const PROBLEM_CONTENT_TYPE = 'application/problem+json';

export interface ApiErrorOptions {
  kind: ApiErrorKind;
  /** HTTP-статус; 0 — сеть/нет ответа. */
  status: number;
  type?: string;
  title?: string;
  detail?: string;
  instance?: string;
  /** Ошибки валидации из problem+json: ["password: Пароль должен быть…", …]. */
  errors?: string[];
  cause?: unknown;
}

/** Ошибка API: problem+json от бэка либо человекочитаемая обёртка прочих сбоев.
 *  `message` всегда содержит готовый русский текст для показа пользователю. */
export class ApiError extends Error {
  readonly kind: ApiErrorKind;
  readonly status: number;
  readonly type?: string;
  readonly title?: string;
  readonly detail?: string;
  readonly instance?: string;
  readonly errors: string[];

  constructor(message: string, options: ApiErrorOptions) {
    super(message, { cause: options.cause });
    this.name = 'ApiError';
    this.kind = options.kind;
    this.status = options.status;
    this.type = options.type;
    this.title = options.title;
    this.detail = options.detail;
    this.instance = options.instance;
    this.errors = options.errors ?? [];
  }
}

export function isApiError(error: unknown): error is ApiError {
  return error instanceof ApiError;
}

function asNonEmptyString(value: unknown): string | undefined {
  return typeof value === 'string' && value.length > 0 ? value : undefined;
}

/** Разбор тела problem+json. Возвращает null, если тело не похоже на problem. */
function parseProblemBody(body: unknown): Omit<ApiErrorOptions, 'kind' | 'status'> | null {
  if (typeof body !== 'object' || body === null || Array.isArray(body)) {
    return null;
  }
  const raw = body as Record<string, unknown>;
  const errors = Array.isArray(raw.errors)
    ? raw.errors.filter((e): e is string => typeof e === 'string' && e.length > 0)
    : [];
  return {
    type: asNonEmptyString(raw.type),
    title: asNonEmptyString(raw.title),
    detail: asNonEmptyString(raw.detail),
    instance: asNonEmptyString(raw.instance),
    errors,
  };
}

/** Приводит любую ошибку (AxiosError из интерцептора, что угодно из catch) к ApiError.
 *  Ветки по issue W1-2: problem+json / иной JSON / HTML / network. */
export function toApiError(error: unknown): ApiError {
  if (isApiError(error)) {
    return error;
  }

  if (!isAxiosError(error)) {
    // Отклонение из кода приложения (не HTTP) — показываем нейтральный текст.
    return new ApiError('Неизвестная ошибка приложения', {
      kind: 'bad-response',
      status: 0,
      cause: error,
    });
  }

  const { response } = error;
  if (!response) {
    const timedOut = error.code === 'ECONNABORTED';
    return new ApiError(
      timedOut
        ? 'Истекло время ожидания ответа сервера. Повторите попытку позже'
        : 'Не удалось связаться с сервером. Проверьте подключение и попробуйте ещё раз',
      { kind: 'network', status: 0, cause: error },
    );
  }

  const status = response.status;
  const contentType = String(response.headers?.['content-type'] ?? '');

  if (contentType.includes(PROBLEM_CONTENT_TYPE)) {
    const problem = parseProblemBody(response.data);
    if (problem) {
      const message = problem.detail ?? problem.title ?? `Ошибка запроса (HTTP ${status})`;
      return new ApiError(message, { kind: 'problem', status, ...problem, cause: error });
    }
    // Content-Type контрактный, но тело не разобралось — считаем ответом не по контракту.
  }

  const isHtml = contentType.includes('text/html');
  return new ApiError(
    isHtml
      ? `Сервер вернул HTML-страницу вместо JSON (HTTP ${status})`
      : `Неожиданный формат ответа сервера (HTTP ${status})`,
    { kind: 'bad-response', status, cause: error },
  );
}

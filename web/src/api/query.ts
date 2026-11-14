// Сборка query-параметров для GET-запросов API-модулей (W2-1).
// Отдельный модуль, чтобы listWorkOrders и справочники делили одну семантику
// «пустой параметр не отправляется» (issue W2-1); http.ts/problem.ts не меняются.

/** Пустое значение фильтра: null/undefined, пустая или из одних пробелов строка.
 *  false/0 — осмысленные значения (явный фильтр), не считаются пустыми. */
function isEmptyValue(value: unknown): boolean {
  return value === null || value === undefined || (typeof value === 'string' && value.trim() === '');
}

/** Приводит параметры запроса к виду для axios `params`: ключи без значений
 *  (null/undefined/'') выбрасываются — бэк не должен получать пустые фильтры.
 *  Порядок ключей сохраняется. Параметр — object, чтобы принимал интерфейсы
 *  параметров без index-сигнатуры (WorkOrderListParams и т.п.). */
export function omitEmptyQuery(
  params: object,
): Record<string, string | number | boolean> {
  const query: Record<string, string | number | boolean> = {};
  for (const [key, value] of Object.entries(params)) {
    if (!isEmptyValue(value)) {
      query[key] = value as string | number | boolean;
    }
  }
  return query;
}

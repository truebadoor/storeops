// Общий каркас страниц-справочников (issue W3-3): серверная пагинация 20/50,
// URL-sync через useSearchParams (deep-link и F5 возвращают состояние), повторная
// загрузка по кнопке «Обновить» и при возврате на вкладку. Страницы дают свои
// фильтры, колонки и формы; здесь — только одинаковая механика (W3-4…W3-8 могут
// переиспользовать).
import { useCallback, useEffect, useRef, useState } from 'react';
import type { PageEnvelope } from '../api';
import { showProblem } from '../components';

export const LIST_PAGE_SIZE_DEFAULT = 20;
export const LIST_PAGE_SIZE_OPTIONS = [20, 50];
/** Верхний предел size из URL: deep-link с мусором не уходит гигантской страницей на бэк. */
const MAX_PAGE_SIZE = 100;

export interface ListPaging {
  /** Номер страницы, 0-based (как в API). */
  page: number;
  size: number;
}

function intParam(params: URLSearchParams, key: string): number | null {
  const raw = params.get(key);
  if (raw === null || !/^\d+$/.test(raw)) {
    return null;
  }
  const value = Number(raw);
  return Number.isSafeInteger(value) ? value : null;
}

/** Разбор page/size из URL: мусор и значения вне границ → дефолты. */
export function parseListPaging(params: URLSearchParams): ListPaging {
  const page = intParam(params, 'page');
  const size = intParam(params, 'size');
  return {
    page: page !== null && page >= 0 ? page : 0,
    size: size !== null && size >= 1 && size <= MAX_PAGE_SIZE ? size : LIST_PAGE_SIZE_DEFAULT,
  };
}

/** Обратная сборка query: пустые фильтры и дефолтные page/size не пишутся. */
export function buildListQuery(
  filters: Record<string, string | undefined>,
  paging: ListPaging,
): URLSearchParams {
  const params = new URLSearchParams();
  for (const [key, value] of Object.entries(filters)) {
    if (value) {
      params.set(key, value);
    }
  }
  if (paging.page > 0) {
    params.set('page', String(paging.page));
  }
  if (paging.size !== LIST_PAGE_SIZE_DEFAULT) {
    params.set('size', String(paging.size));
  }
  return params;
}

export interface PagedList<T> {
  data: PageEnvelope<T> | null;
  loading: boolean;
  loadFailed: boolean;
  reload: () => void;
}

/** Загрузка страницы справочника. `query` — мемоизированный объект (useMemo),
 *  `fetchPage` — стабильная функция из src/api. Ошибка → loadFailed (экран
 *  показывает «Повторить») и тост problem+json. Возврат на вкладку перезапрашивает
 *  список с троттлингом 5 с: справочники правят и мимо этого экрана (прецедент #83). */
export function usePagedList<T, Q extends object>(
  fetchPage: (query: Q) => Promise<PageEnvelope<T>>,
  query: Q,
): PagedList<T> {
  const [data, setData] = useState<PageEnvelope<T> | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadFailed, setLoadFailed] = useState(false);
  const [reloadKey, setReloadKey] = useState(0);
  const reload = useCallback(() => setReloadKey((key) => key + 1), []);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    setLoadFailed(false);
    fetchPage(query)
      .then((page) => {
        if (!cancelled) {
          setData(page);
        }
      })
      .catch((error: unknown) => {
        if (cancelled) {
          return;
        }
        setLoadFailed(true);
        showProblem(error);
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });
    return () => {
      cancelled = true;
    };
  }, [fetchPage, query, reloadKey]);

  const lastFocusReloadRef = useRef(0);
  useEffect(() => {
    const onVisibility = () => {
      if (document.visibilityState !== 'visible') {
        return;
      }
      const now = Date.now();
      if (now - lastFocusReloadRef.current < 5000) {
        return;
      }
      lastFocusReloadRef.current = now;
      reload();
    };
    document.addEventListener('visibilitychange', onVisibility);
    return () => document.removeEventListener('visibilitychange', onVisibility);
  }, [reload]);

  return { data, loading, loadFailed, reload };
}

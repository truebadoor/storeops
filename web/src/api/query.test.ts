// Юнит-тесты сборки query-параметров: пустые фильтры не отправляются (issue W2-1).
import { describe, expect, it } from 'vitest';
import { omitEmptyQuery } from './query';

describe('omitEmptyQuery', () => {
  it('пустые значения (null/undefined/пустая строка) выбрасываются', () => {
    expect(
      omitEmptyQuery({
        status: undefined,
        origin: null,
        q: '',
        q2: '   ',
        storeId: 's-1',
      }),
    ).toEqual({ storeId: 's-1' });
  });

  it('false и 0 — осмысленные значения, сохраняются', () => {
    expect(omitEmptyQuery({ overdueOnly: false, page: 0 })).toEqual({ overdueOnly: false, page: 0 });
  });

  it('заполненные фильтры сохраняются, порядок ключей не меняется', () => {
    const query = omitEmptyQuery({
      status: 'NEW',
      origin: 'INCIDENT',
      priority: 'HIGH',
      overdueOnly: true,
      q: 'ВО-2026',
      page: 2,
      size: 50,
    });
    expect(query).toEqual({
      status: 'NEW',
      origin: 'INCIDENT',
      priority: 'HIGH',
      overdueOnly: true,
      q: 'ВО-2026',
      page: 2,
      size: 50,
    });
    expect(Object.keys(query)).toEqual([
      'status',
      'origin',
      'priority',
      'overdueOnly',
      'q',
      'page',
      'size',
    ]);
  });

  it('все параметры пусты — query пуст (axios ничего не отправит)', () => {
    expect(omitEmptyQuery({ status: undefined, q: '', networkId: null })).toEqual({});
  });
});

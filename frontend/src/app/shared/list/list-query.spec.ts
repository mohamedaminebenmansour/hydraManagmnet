import { convertToParamMap } from '@angular/router';
import { emptyQuery, fromParams, toApiParams, toParams, withFilter } from './list-query';

describe('list-query (F6, FB-05: filters in the URL survive a reload)', () => {
  const keys = ['status', 'projectId', 'from', 'to'];

  it('URL → query → URL gives the same URL', () => {
    const url = { q: 'hydro', status: 'DRAFT,CONFIRMED', from: '2026-01-01', sort: 'reference', page: '2' };
    const query = fromParams(convertToParamMap(url), keys, '-date');
    expect(query.q).toBe('hydro');
    expect(query.f['status']).toEqual(['DRAFT', 'CONFIRMED']);
    expect(query.page).toBe(2);
    expect(toParams(query, '-date')).toEqual(url);
  });

  it('ignores filters the list does not declare and bad page numbers', () => {
    const query = fromParams(convertToParamMap({ hack: 'x', page: '-3', size: '9999' }), keys);
    expect(query.f).toEqual({});
    expect(query.page).toBe(0);
    expect(query.size).toBe(50);
  });

  it('a filter change goes back to page 1 and an empty filter disappears from the URL', () => {
    let q = { ...emptyQuery('-date'), page: 4 };
    q = withFilter(q, 'status', ['DRAFT']);
    expect(q.page).toBe(0);
    q = withFilter(q, 'status', []);
    expect(toParams(q, '-date')).toEqual({});
  });

  it('sends a multi-value filter as repeated API parameters', () => {
    const q = withFilter(emptyQuery(), 'status', ['DRAFT', 'CLOSED']);
    expect(toApiParams(q, false)).toEqual({ status: ['DRAFT', 'CLOSED'] });
  });
});

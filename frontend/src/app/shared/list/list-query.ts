import { ParamMap, Params } from '@angular/router';

/**
 * F6 (FB-05): the state of a list (search, filters, sort, page) lives in the URL, so a copied link or a reload
 * gives the same list. Pure functions: tested in list-query.spec.ts.
 */
export interface ListQuery {
  q: string;
  /** Filter key → selected values. A single-value filter (date, select) holds one value. */
  f: Readonly<Record<string, readonly string[]>>;
  sort: string;
  page: number;
  size: number;
}

export const DEFAULT_SIZE = 50;

/** A search or a filter is chosen: an empty list may come from it, so the empty state offers to clear them. */
export function isFiltered(q: ListQuery): boolean {
  return !!q.q?.trim() || Object.values(q.f).some(v => v.length > 0);
}

/** What to ask when a filtered list comes back empty: how many lines exist without the filters. Null: nothing to ask. */
export function outsideParams(q: ListQuery, found: number): Record<string, string | string[]> | null {
  return found === 0 && isFiltered(q) ? { page: '0', size: '1' } : null;
}

/** Same list, same sort, without search nor filter. */
export function cleared(q: ListQuery): ListQuery {
  return { ...q, q: '', f: {}, page: 0 };
}

export function emptyQuery(sort = ''): ListQuery {
  return { q: '', f: {}, sort, page: 0, size: DEFAULT_SIZE };
}

/** URL → query. Only the filter keys the list declares are read (others in the URL are ignored). */
export function fromParams(p: ParamMap, filterKeys: readonly string[], defaultSort = ''): ListQuery {
  const f: Record<string, string[]> = {};
  for (const k of filterKeys) {
    const raw = p.get(k);
    if (raw) f[k] = raw.split(',').map(v => v.trim()).filter(v => v.length > 0);
  }
  const page = Number(p.get('page'));
  const size = Number(p.get('size'));
  return {
    q: p.get('q') ?? '',
    f,
    sort: p.get('sort') ?? defaultSort,
    page: Number.isInteger(page) && page > 0 ? page : 0,
    size: Number.isInteger(size) && size > 0 && size <= 200 ? size : DEFAULT_SIZE,
  };
}

/** Query → URL. Empty values are left out, so the default list has a clean URL. */
export function toParams(query: ListQuery, defaultSort = ''): Params {
  const p: Params = {};
  if (query.q.trim()) p['q'] = query.q.trim();
  for (const [k, values] of Object.entries(query.f)) {
    if (values.length > 0) p[k] = values.join(',');
  }
  if (query.sort && query.sort !== defaultSort) p['sort'] = query.sort;
  if (query.page > 0) p['page'] = String(query.page);
  if (query.size !== DEFAULT_SIZE) p['size'] = String(query.size);
  return p;
}

/** Query → API parameters: same names as the URL, a multi-value filter repeated (status=A&status=B). */
export function toApiParams(query: ListQuery, withPage = true): Record<string, string | string[]> {
  const p: Record<string, string | string[]> = {};
  if (query.q.trim()) p['q'] = query.q.trim();
  for (const [k, values] of Object.entries(query.f)) {
    if (values.length > 0) p[k] = [...values];
  }
  if (query.sort) p['sort'] = query.sort;
  if (withPage) {
    p['page'] = String(query.page);
    p['size'] = String(query.size);
  }
  return p;
}

/** Any change of search or filter goes back to the first page. */
export function withFilter(query: ListQuery, key: string, values: readonly string[]): ListQuery {
  const f = { ...query.f };
  if (values.length > 0) f[key] = [...values]; else delete f[key];
  return { ...query, f, page: 0 };
}

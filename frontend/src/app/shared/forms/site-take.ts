/** T114, T380: what a paper takes of the quantities accepted on site. The server says it (`toTake`); an answer without it: what the site has more than the papers. */
export function siteTake(l: { before: number; onSite?: number | null; toTake?: number | null }): number | null {
  return l.toTake !== undefined ? l.toTake : l.onSite != null && l.onSite > l.before ? l.onSite - l.before : null;
}

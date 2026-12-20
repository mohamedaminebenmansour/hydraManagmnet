/**
 * Dates as people in Tunisia write them: day first. `20/12/2026`, `20122026`, `20-12-26`, `2/1/27` all give `2026-12-20` (ISO, sent to
 * the server). Empty text gives ''. A text that is not a real date gives undefined, so the page says it instead of guessing.
 */
export function readDate(text: string): string | undefined {
  const t = text.trim();
  if (!t) return '';
  let d: number, m: number, y: number;
  const parts = t.split(/[/.\-\s]+/).filter(Boolean);
  if (parts.length === 3) {
    [d, m, y] = parts.map(Number);
    if (parts[2].length <= 2) y += 2000;
  } else if (/^\d{6}$|^\d{8}$/.test(t)) {
    d = Number(t.slice(0, 2));
    m = Number(t.slice(2, 4));
    y = Number(t.slice(4));
    if (t.length === 6) y += 2000;
  } else {
    return undefined;
  }
  if (![d, m, y].every(Number.isInteger) || y < 1900 || y > 2200) return undefined;
  const date = new Date(Date.UTC(y, m - 1, d));
  if (date.getUTCFullYear() !== y || date.getUTCMonth() !== m - 1 || date.getUTCDate() !== d) return undefined;
  return `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
}

/** `2026-12-20` → `20/12/2026`. Anything else stays as it is. */
export function dateText(iso: string | null | undefined): string {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(iso ?? '');
  return m ? `${m[3]}/${m[2]}/${m[1]}` : (iso ?? '');
}

/** What a person may type for an amount: `1250,5`, `1 250,500`, `1.250,500`, `1250.5`. `undefined`: not an amount. */
export function readMoney(text: string): number | null | undefined {
  let t = text.replace(/[\s\u00a0\u202f]|tnd|dt/gi, '');
  if (!t) return null;
  const comma = t.lastIndexOf(',');
  const dot = t.lastIndexOf('.');
  // The last separator is the decimal one; the other kind only groups the thousands.
  if (comma >= 0 && dot >= 0) t = comma > dot ? t.replace(/\./g, '').replace(',', '.') : t.replace(/,/g, '');
  else t = t.replace(',', '.');
  if (!/^\d+(\.\d{1,3})?$/.test(t)) return undefined; // more than 3 decimals is refused, never rounded in silence
  return Number(t);
}

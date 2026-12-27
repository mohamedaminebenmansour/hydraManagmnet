/**
 * What a person may type for a quantity, a rate or a factor: `2.5`, `2,5`, `1 250,5`, `1.250,5`, `,5`. `null`: empty. `undefined`: not a number that can be kept.
 * Same reading as `readMoney`: the last separator is the decimal one, and too many decimals are refused, never rounded in silence.
 */
export function readDecimal(text: string, decimals = 3, negative = false): number | null | undefined {
  let t = text.replace(/[\s\u00a0\u202f]/g, '');
  const minus = negative && /^[-−]/.test(t);
  if (minus) t = t.slice(1);
  if (!t) return minus ? undefined : null;
  const comma = t.lastIndexOf(','), dot = t.lastIndexOf('.');
  if (comma >= 0 && dot >= 0) t = comma > dot ? t.replace(/\./g, '').replace(',', '.') : t.replace(/,/g, '');
  else t = t.replace(',', '.');
  if (!(decimals ? new RegExp(`^(\\d+\\.?|\\d*\\.\\d{1,${decimals}})$`) : /^\d+$/).test(t)) return undefined; // 0: a whole number, 2,5 is refused
  return minus ? -Number(t) : Number(t);
}

/** `1 250,5`: the French way, without zeros that nobody typed. Empty when there is no value. */
export function decimalText(value: number | null | undefined, decimals = 3): string {
  if (value == null || Number.isNaN(value)) return '';
  return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: decimals }).format(value).replace(/\u202f/g, '\u00a0');
}

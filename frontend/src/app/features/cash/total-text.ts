import { balanceText } from '@app/core/models/cash.model';

/**
 * The total of the accounts, only when every balance is known. One hidden until the count (D154), one not read or one still loading:
 * the words say it, never a sum without it. Pure; tested in money-screens.spec.ts.
 */
export function totalText(ids: readonly string[], balances: Readonly<Record<string, number | null | undefined>>, failed: ReadonlySet<string>): string {
  if (ids.some(id => balances[id] === null)) return balanceText(null);
  if (ids.some(id => failed.has(id))) return 'Indisponible';
  if (ids.some(id => balances[id] === undefined)) return '…';
  return balanceText(ids.reduce((m, id) => m + Math.round(balances[id]! * 1000), 0) / 1000);   // whole millimes: 0,1 + 0,2 = 0,300
}

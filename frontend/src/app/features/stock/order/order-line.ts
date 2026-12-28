import { moneyText } from '@app/shared/ui/money.component';

/** A line of an order being typed. id: a line already in the draft. */
export interface OrderDraft { id?: string; itemId: string | null; qty: number | null; uom: string; price: number | null }

/** Mirrors tn.hydra.purchase.price.KnownPriceQuery (T37 A9). */
export interface KnownPrice { itemId: string; uom: string; price: number; document: string | null; day: string; sameDay: boolean }

export interface PriceNote { text: string; price: number; different: boolean }

export const emptyLine = (): OrderDraft => ({ itemId: null, qty: null, uom: '', price: null });
const round = (n: number) => Math.round(n * 1000) / 1000;
const unit = (u: string) => u.replace('²', '2').replace('³', '3').replace(/[\s.]/g, '').toLowerCase();

export const amountOf = (qty: number | null | undefined, price: number | null | undefined): number | null => qty == null || price == null ? null : round(qty * price);

/** null while a price is missing: a partial total would look like the total. */
export function totalOf(lines: { qty: number | null; price: number | null }[]): number | null {
  const all = lines.map(l => amountOf(l.qty, l.price));
  return !all.length || all.some(a => a == null) ? null : round(all.reduce<number>((t, a) => t + a!, 0));
}

/** What to say beside a price: nothing when it is the same; the other price, its document and the gap when it is not. */
/** T297: the unit written is not the one of the article, so nothing could be added in stock. The server refuses it too (stock/ItemUnit). */
export function unitNote(ofItem: string | undefined, written: string): string {
  return ofItem && unit(written) && unit(written) !== unit(ofItem) ? `Cet article se compte en ${ofItem} : écrivez la quantité en ${ofItem}.` : '';
}

export function priceNote(itemId: string | null, uom: string, price: number | null, known: KnownPrice[]): PriceNote | null {
  const k = known.find(x => x.itemId === itemId && unit(x.uom) === unit(uom));
  if (!k || price === k.price) return null;
  const from = `${k.document ?? 'sans numéro'}, ${k.day.split('-').reverse().join('/')}`;
  const gap = price == null ? 0 : (price - k.price) / k.price * 100;
  const pct = Math.abs(gap) < 0.1 ? '' : ` Soit ${gap > 0 ? '+' : '−'}${Math.abs(gap).toLocaleString('fr-FR', { maximumFractionDigits: 1 })}\u00a0%.`;
  return { price: k.price, different: price != null,
    text: `${k.sameDay ? 'Le même jour, ce fournisseur avait un prix de' : 'Dernier prix de ce fournisseur :'} ${moneyText(k.price)} TND par ${k.uom} (${from}).${pct}` };
}

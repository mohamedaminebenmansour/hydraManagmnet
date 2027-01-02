import { LineState } from './match.api';

/** One line being typed. With `from`, it is a line of the order: its name and unit are known, only quantity and price change. */
export interface LineDraft { from: LineState | null; description: string; qty: number | null; uom: string; unitPrice: number | null;
  /** T459: what the line of a corrected invoice pointed to. */
  kept?: { itemId: string | null; bcLineId: string | null; blLineId: string | null } }

export const freeLine = (): LineDraft => ({ from: null, description: '', qty: null, uom: '', unitPrice: null });

/** What was received and is not invoiced yet is written in; a line not received stays empty; a line already invoiced in full is left out. */
export function linesOf(order: LineState[]): LineDraft[] {
  return order.filter(l => l.toInvoice > 0 || l.invoiced < l.ordered)
    .map(l => ({ from: l, description: l.itemName, qty: l.toInvoice > 0 ? l.toInvoice : null, uom: l.uom, unitPrice: l.unitPrice }));
}

const round = (n: number) => Math.round(n * 1000) / 1000;

export const lineAmount = (l: LineDraft): number | null => l.qty == null || l.unitPrice == null ? null : round(l.qty * l.unitPrice);

/** A line is sent when it has a quantity and a name. */
export const isFilled = (l: LineDraft): boolean => !!l.description.trim() && (l.qty ?? 0) > 0;

/** Sum of the lines, or null while one of them has no price: a partial sum would look like a gap. */
export function sumOf(lines: LineDraft[]): number | null {
  const amounts = lines.filter(isFilled).map(lineAmount);
  return amounts.length === 0 || amounts.some(a => a == null) ? null : round(amounts.reduce<number>((s, a) => s + a!, 0));
}

/** Units in excess of what was received, or 0. */
export const overReceived = (l: LineDraft): number => l.from && l.qty != null ? Math.max(0, round(l.qty - l.from.toInvoice)) : 0;

/** Same tolerance as the server (Gaps.ROUNDING). */
export const ROUNDING = 5;

/** What an invoice still needs before it can be created. The supplier may come from the order. */
export function factureMissing(f: { projectId: string | null; supplierId: string | null; bcId: string | null;
                                    reference: string; ttc: number }): string[] {
  const out: string[] = [];
  if (!f.projectId) out.push('le projet');
  if (!f.supplierId && !f.bcId) out.push('le fournisseur');
  if (!f.reference.trim()) out.push('le numéro de la facture');
  if (!(f.ttc > 0)) out.push('le montant');
  return out;
}

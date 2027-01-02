import { Facture } from '@app/core/models/stock.model';
import { TaxFamily, TaxMode } from '@app/core/services/purchase-tax.service';
import { LineDraft } from './invoice-line';
import { TAX_GAP, TaxDraft, emptyVat } from './invoice-taxes';
import { LineState } from './match.api';

/** T459 (docs/modules/purchase/corriger-une-facture.md CF2): the wrong invoice, back in its form. Only what was wrong is typed again. */

const round = (n: number) => Math.round(n * 1000) / 1000;

/** The lines as they were. An invoice without detail has one line « Selon facture »: it is left out, it follows the total. A line of the order may take again what this invoice took. */
export function linesAgain(f: Facture, order: LineState[]): LineDraft[] {
  const lines = f.lines ?? [];
  if (lines.length === 1 && !lines[0].bcLineId && !lines[0].blLineId && lines[0].qty === 1 && lines[0].description === 'Selon facture') return [];
  return lines.map(l => {
    const o = order.find(x => x.bcLineId === l.bcLineId), mine = f.status === 'VALIDATED' ? l.qty : 0;
    return { from: o ? { ...o, toInvoice: round(o.toInvoice + mine), invoiced: round(o.invoiced - mine) } : null, description: l.description, qty: l.qty, uom: l.uom ?? '', unitPrice: l.unitPrice ?? null,
      kept: { itemId: l.itemId ?? null, bcLineId: l.bcLineId ?? null, blLineId: l.blLineId ?? null } };
  });
}

/** The taxes as they were. One that followed its rate still follows it when the total changes; one that a person typed stays as typed. */
export function taxesAgain(f: Facture): TaxDraft[] {
  if (!f.taxes?.length) return [{ ...emptyVat(0), amount: f.amountTva ?? null, typed: f.amountTva != null }];
  const again = f.taxes.map((t, key): TaxDraft => ({ key, id: t.taxId, name: t.name, family: t.family as TaxFamily, mode: t.mode as TaxMode, value: t.value, inVatBase: false, base: t.base ?? null, amount: t.amount,
    typed: t.value == null || t.expected == null || Math.abs(t.amount - t.expected) > TAX_GAP, bad: false }));
  return again.some(t => t.family === 'VAT') ? again : [emptyVat(again.length), ...again];
}

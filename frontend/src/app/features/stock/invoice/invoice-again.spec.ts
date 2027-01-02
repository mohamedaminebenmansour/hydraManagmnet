import { Facture } from '@app/core/models/stock.model';
import { linesAgain, taxesAgain } from './invoice-again';
import { LineState } from './match.api';

/** T459 (docs/modules/purchase/corriger-une-facture.md CF2): invented figures. */
describe('A wrong invoice, back in its form (T459)', () => {
  const invoice = (over: object) => ({ status: 'VALIDATED', lines: [], taxes: [], amountTva: 19, ...over }) as unknown as Facture;
  const line = { description: 'Ciment', qty: 4, uom: 'sac', unitPrice: 10, bcLineId: 'o1', itemId: 'i1', blLineId: null };

  it('a line of the order may take again what the wrong invoice took', () => {
    const again = linesAgain(invoice({ lines: [line] }), [{ bcLineId: 'o1', toInvoice: 6, invoiced: 4 } as LineState]);
    expect(again[0].from!.toInvoice).toBe(10);
    expect(again[0].from!.invoiced).toBe(0);
    expect(again[0].kept).toEqual({ itemId: 'i1', bcLineId: 'o1', blLineId: null });
  });

  it('an invoice without detail stays without detail: its total is free', () => {
    expect(linesAgain(invoice({ lines: [{ description: 'Selon facture', qty: 1 }] }), [])).toEqual([]);
  });

  it('a tax that followed its rate still follows it, a typed one stays typed', () => {
    const tax = { taxId: 't', name: 'TVA 19 %', family: 'VAT', mode: 'PERCENT', value: 19, base: 100, expected: 19 };
    expect(taxesAgain(invoice({ taxes: [{ ...tax, amount: 19 }, { ...tax, family: 'OTHER', amount: 20 }] })).map(t => t.typed)).toEqual([false, true]);
  });
});

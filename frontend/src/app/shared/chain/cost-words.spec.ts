import type { ChainEffect } from '@app/core/services/chain.service';
import { wentText } from './chain-words';

const effect = (x: Partial<ChainEffect>): ChainEffect => ({ code: 'COST', name: 'PRJ-B', nature: 'MATERIEL', amount: 85, waiting: false, id: null, ...x });

/** docs/modules/couts.md: R3 and R4 (the invoice is the cost, not its payment), R7 (a box that is filled), R11 (the work of a subcontractor). */
describe('Words of the cost (T313)', () => {
  for (const waiting of [true, false]) {
    it(`the payment of an invoice is not a second cost, waiting: ${waiting}`, () => {
      const cost = effect({ waiting }), all = [cost, effect({ code: 'INVOICE_LEFT', name: 'F-112', amount: 0 })];
      expect(wentText(cost, all)).toBe('Paiement pour PRJ-B, matériel : 85,000\u00a0TND. Le coût du chantier est la facture, pas ce paiement');
    });
    it(`a subcontractor and a box: no word on the cost, waiting: ${waiting}`, () => {
      expect(wentText(effect({ waiting, nature: 'SOUS_TRAITANCE' }))).toBe('Paiement pour PRJ-B, sous-traitance : 85,000\u00a0TND');
      expect(wentText(effect({ waiting, nature: 'ALIM_CAISSE' }))).not.toContain('coûts');
    });
  }

  it('without an invoice, the payment is the cost, once it is approved', () => {
    expect(wentText(effect({ waiting: true }))).toBe('Comptera, une fois validé, dans les coûts de PRJ-B, matériel : +85,000\u00a0TND');
  });
});

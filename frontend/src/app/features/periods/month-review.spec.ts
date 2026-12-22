import { checkLink } from './month-review.component';

describe('« Valider le mois » (V1.6)', () => {
  it('sends each control to the page where it is fixed', () => {
    expect(checkLink('GAP_OPEN')).toEqual({ path: '/tresorerie/ecarts', query: { state: 'OPEN' }, label: 'Voir les écarts' });
    expect(checkLink('NOT_AT_BANK')?.path).toBe('/tresorerie/non-vues');
    expect(checkLink('BANK_UNEXPLAINED')?.path).toBe('/tresorerie/a-expliquer');
    expect(checkLink('PROOFS_OPEN')).toEqual({ path: '/deux-preuves', query: { status: 'GAP', period: 'ALL' }, label: 'Voir les écarts' });
    expect(checkLink('NO_INVOICE')?.path).toBe('/tresorerie/a-payer/sans-facture');
  });

  it('shows no link for a control it does not know', () => {
    expect(checkLink('INVOICE_DRAFT')).toBeNull();
  });
});

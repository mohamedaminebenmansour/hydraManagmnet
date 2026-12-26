import { asksReason, checkLink } from './month-review.component';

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

  it('T42: what is not there yet opens the paper itself when there is one, else the list of this month', () => {
    expect(checkLink('MONTH_DELIVERY', '2026-02', 'd1')).toEqual({ path: '/stock/receptions/d1', query: {}, label: 'Voir la livraison' });
    expect(checkLink('MONTH_DELIVERY', '2026-02')?.query).toEqual({ todo: 'INVOICE', from: '2026-02-01', to: '2026-02-28' });
    expect(checkLink('MONTH_ATTACHMENT', '2026-02', 'c1')).toEqual({ path: '/sous-traitants/c1', query: { onglet: 'attachements' }, label: 'Voir l\'attachement' });
    expect(checkLink('MONTH_MESSAGE', '2026-12')?.query).toEqual({ state: 'WAITING', from: '2026-12-01', to: '2026-12-31' });
  });

  it('T42: a reason is asked when the company wants one, or when the gérant goes on against a block; one press otherwise', () => {
    const c = (level: 'BLOCK' | 'REASON' | 'WARN') => ({ code: 'MONTH_DELIVERY', level, message: 'x', count: 1 });
    expect(asksReason({ blocks: [], warnings: [c('WARN')], canForce: true })).toBeFalse();
    expect(asksReason({ blocks: [], warnings: [c('WARN'), c('REASON')], canForce: false })).toBeTrue();
    expect(asksReason({ blocks: [c('BLOCK')], warnings: [], canForce: true })).toBeTrue();
    expect(asksReason({ blocks: [c('BLOCK')], warnings: [c('REASON')], canForce: false })).toBeFalse();
  });
});

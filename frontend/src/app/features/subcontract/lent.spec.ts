import { LENT, linesOf, newRow, notLent, rowsOf } from '../field/site-day-words';
import { Candidate } from './subcontract.api';
import { handedWords, priceMissing } from './subcontract-words';

/** T168: ours, lent to him. */
describe('lent to a subcontractor', () => {
  const lent = { source: 'LENT', refId: 'r', date: '2026-12-24', label: 'Pelle 1', who: 'Chef 1', quantity: 20, unit: 'h', decision: 'DEDUCT' } as Candidate;

  it('one choice says whose and for whom, and never both', () => {
    const line = (team: string) => linesOf([{ ...newRow(), name: 'Pelle 1', team }], 'MACHINE', '')[0];
    expect([line('').contractId, line('').lentTo]).toEqual([null, null]);
    expect([line('c1').contractId, line('c1').lentTo]).toEqual(['c1', null]);
    expect([line(LENT + 'c1').contractId, line(LENT + 'c1').lentTo]).toEqual([null, 'c1']);
  });

  it('a sheet opened again keeps the loan; « Reprendre » never copies it', () => {
    const sheet = { lines: [{ kind: 'MACHINE', name: 'Pelle 1', quantity: 1, hours: 8, lentId: 'c1', lentTo: 'ST-A' }] } as never;
    const rows = rowsOf(sheet, 'MACHINE', '', new Set(), new Set(['c1']));
    expect(rows[0].team).toBe(LENT + 'c1');
    expect(notLent(rows)[0].team).toBe('');
  });

  it('a price is needed, except for what the contract says we lend free', () => {
    expect(priceMissing(lent, null)).toBe(true);
    expect(priceMissing(lent, 90)).toBe(false);
    expect(priceMissing({ ...lent, decision: 'OFFERED' }, null)).toBe(false);
    expect(priceMissing({ ...lent, source: 'STOCK', decision: 'OFFERED' }, null)).toBe(true);
  });

  it('says in one sentence what waits', () => {
    expect(handedWords([lent, lent, { ...lent, source: 'PAYMENT' }], 'ST-A')).toBe('2 prêts et 1 paiement pour ST-A : pas encore sur son compte.');
  });
});

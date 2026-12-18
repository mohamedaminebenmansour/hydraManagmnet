import { actionLink, actionQuery } from '@app/core/services/my-actions.service';
import { bankLineLook, bankLineState, profileUsable } from './bank.model';

/** V1.2 helpers: state of a bank line by age (colour + icon + word), usable column choice, « Mes actions » link. */
describe('bank V1.2 helpers', () => {
  it('shows a linked line as linked and an open line by its age', () => {
    expect(bankLineState({ status: 'MATCHED', ageBand: 'OVER_90' })).toBe('MATCHED');
    expect(bankLineState({ status: 'UNMATCHED', ageBand: 'OVER_90' })).toBe('OVER_90');
    const old = bankLineLook('OVER_90');
    expect(old.label).toContain('> 90 j');
    expect(old.icon).toBe('pi-exclamation-triangle');
    expect(bankLineLook('MATCHED').label).toBe('Rapprochée');
  });

  it('needs date, label and an amount or debit + credit', () => {
    const base = { headerRow: 0, date: 0, valueDate: null, label: 1, debit: null, credit: null, amount: null, balance: null };
    expect(profileUsable(base)).toBeFalse();
    expect(profileUsable({ ...base, amount: 2 })).toBeTrue();
    expect(profileUsable({ ...base, debit: 2 })).toBeFalse();
    expect(profileUsable({ ...base, debit: 2, credit: 3 })).toBeTrue();
    expect(profileUsable(null)).toBeFalse();
  });

  it('sends old unexplained bank lines to « À expliquer »', () => {
    expect(actionLink({ subjectType: 'BANK_LINE', stepInstanceId: 'l1', instanceId: '', subjectId: 'l1' }))
      .toEqual(['/tresorerie/a-expliquer']);
  });

  it('shows D141 states and opens « À expliquer » on the right filter', () => {
    expect(bankLineState({ status: 'UNMATCHED', ageBand: '0_30', proposedBy: 'Trésorier 1' })).toBe('TO_APPROVE');
    expect(bankLineState({ status: 'MATCHED', ageBand: '0_30', toReview: true })).toBe('TO_REVIEW');
    expect(bankLineLook('TO_REVIEW').label).toBe('À vérifier');
    expect(actionQuery({ subjectType: 'BANK_REVIEW' })).toEqual({ status: 'TO_REVIEW' });
    expect(actionQuery({ subjectType: 'BANK_APPROVAL' })).toEqual({ status: 'TO_APPROVE' });
    expect(actionQuery({ subjectType: 'TICKET' })).toEqual({});
  });
});

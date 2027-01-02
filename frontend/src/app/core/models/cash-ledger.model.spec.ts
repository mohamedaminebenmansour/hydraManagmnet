import { timelineActionVisual } from './cash.model';
import { actionLink } from '@app/core/services/my-actions.service';
import { mapBalance, moneyKindLabel, ribKeyMatches } from './cash.model';

/** V1.1 helpers: RIB key (same rule as RibKey.java), labels of the type of money, balance mapping, « Mes actions ». */
describe('cash ledger V1.1 helpers', () => {
  function fakeRib(first18: string): string {
    let rest = 0;
    for (const c of first18 + '00') rest = (rest * 10 + Number(c)) % 97;
    return first18 + String(97 - rest).padStart(2, '0');
  }

  it('accepts the right key and warns on a wrong one', () => {
    const rib = fakeRib('010203000000012345');
    expect(ribKeyMatches(rib)).toBeTrue();
    const wrong = rib.substring(0, 18) + String((Number(rib.substring(18)) + 1) % 98).padStart(2, '0');
    expect(ribKeyMatches(wrong)).toBeFalse();
    expect(ribKeyMatches('1234')).toBeFalse();
  });

  it('labels the type of money in French', () => {
    expect(moneyKindLabel('LOAN')).toBe('Prêt');
    expect(moneyKindLabel(null)).toBe('Argent réel');
  });

  it('maps the balance with real = written when the server sends no detail', () => {
    const b = mapBalance({ potId: 'p', balance: '100.5' });
    expect(b.real).toBe(100.5);
    expect(b.nonReal).toBe(0);
    expect(mapBalance({ balance: 8000, nonReal: -2000, real: 10000, transitOut: 2000 }).transitOut).toBe(2000);
  });

  it('maps the transit gap, 0 when the server sends none', () => {
    expect(mapBalance({ balance: 0, transitGap: '200.000' }).transitGap).toBe(200);
    expect(mapBalance({ balance: 0 }).transitGap).toBe(0);
  });

  it('opens the movement when money is waiting to be received', () => {
    expect(actionLink({ subjectType: 'CASH_TRANSIT', stepInstanceId: 'm1', instanceId: '', subjectId: 'm1' }))
      .toEqual(['/tresorerie/operations', 'm1']);
  });

  it('a step of a visa is said in words, never by its code (T440)', () => {
    for (const a of ['STEP_COMPLETED', 'STEP_PARTIAL_APPROVAL', 'STEP_OWNER_OVERRIDE', 'STEP_COMPLETED_BY_SUBSTITUTE', 'STEP_REJECTED']) expect(timelineActionVisual(a).label).not.toContain('_');
  });
});

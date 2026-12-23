import { countState, countTotal, decisionNeedsNote, decisionsFor } from '@app/core/models/cash-count.model';
import { actionLink, actionQuery, actionTarget } from './my-actions.service';

describe('cash count (V1.4)', () => {
  it('adds notes and coins without rounding errors', () => {
    expect(countTotal({ '20': 3, '0.1': 3, '0.005': 1, '5': null })).toBe(60.305);
    expect(countTotal({})).toBe(0);
  });

  it('offers only the decisions that make sense', () => {
    expect(decisionsFor({ source: 'COUNT', amount: -10, firstCount: false })).toEqual(['COMPANY', 'HOLDER', 'EXPLAINED']);
    expect(decisionsFor({ source: 'COUNT', amount: 10, firstCount: true })).toEqual(['OPENING', 'COMPANY', 'EXPLAINED']);
    expect(decisionsFor({ source: 'TRANSIT', amount: -10, firstCount: false })).toContain('RETURNED');
    expect(decisionNeedsNote('HOLDER')).toBeTrue();
    expect(decisionNeedsNote('COMPANY')).toBeFalse();
  });

  it('shows what still has to be signed', () => {
    expect(countState({ status: 'COUNTED', signature: 'WAITING', handoverToName: null, handoverSigned: false })).toBe('TO_SIGN');
    expect(countState({ status: 'COUNTED', signature: 'SELF', handoverToName: 'X', handoverSigned: false })).toBe('TO_SIGN');
    expect(countState({ status: 'COUNTED', signature: 'SELF', handoverToName: null, handoverSigned: false })).toBe('DONE');
    expect(countState({ status: 'REQUESTED', signature: null, handoverToName: null, handoverSigned: false })).toBe('REQUESTED');
  });

  it('opens the right page from « Mes actions »', () => {
    const base = { stepInstanceId: 's', instanceId: 'i', subjectId: 'pot' };
    expect(actionLink({ ...base, subjectType: 'CASH_COUNT' })).toEqual(['/tresorerie/caisses', 'pot']);
    expect(actionQuery({ subjectType: 'CASH_COUNT' })).toEqual({ compter: '1' });
    expect(actionLink({ ...base, subjectType: 'CASH_GAP' })).toEqual(['/tresorerie/ecarts']);
    expect(actionQuery({ subjectType: 'CASH_SIGN' })).toEqual({ state: 'TO_SIGN' });
  });
});

describe('actionTarget (T95, D224)', () => {
  const a = (subjectType: string) => ({ subjectType, stepInstanceId: 's', instanceId: 'i', subjectId: 'x' });

  it('sends the holder without the right to read the cash pages to « Ma caisse »', () => {
    for (const t of ['CASH_TRANSIT', 'CASH_COUNT', 'CASH_SIGN']) expect(actionTarget(a(t), () => false)).toEqual([['/ma-caisse'], {}]);
    expect(actionTarget(a('CASH_COUNT'), () => true)).toEqual([['/tresorerie/caisses', 'x'], { compter: '1' }]);
    expect(actionTarget(a('SITE_ENTRY'), () => false)).toEqual([['/terrain', 'x'], {}]);
  });
});

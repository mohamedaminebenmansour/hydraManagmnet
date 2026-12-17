import { monthAction } from './periods.component';

describe('Clôtures (F8)', () => {
  const today = new Date(2026, 11, 17); // 17/12/2026

  it('offers to close a past or current month, never a future one', () => {
    expect(monthAction({ month: '2026-11', closed: false, scope: null }, today, false, false)).toBe('CLOSE');
    expect(monthAction({ month: '2026-12', closed: false, scope: null }, today, false, false)).toBe('CLOSE');
    expect(monthAction({ month: '2027-01', closed: false, scope: null }, today, false, false)).toBe('NONE');
  });

  it('only the gérant may re-open', () => {
    expect(monthAction({ month: '2026-03', closed: true, scope: 'COMPANY' }, today, false, true)).toBe('REOPEN');
    expect(monthAction({ month: '2026-03', closed: true, scope: 'COMPANY' }, today, false, false)).toBe('NONE');
  });

  it('a company close is re-opened from the company view, not from a chantier', () => {
    expect(monthAction({ month: '2026-03', closed: true, scope: 'COMPANY' }, today, true, true)).toBe('NONE');
    expect(monthAction({ month: '2026-03', closed: true, scope: 'PROJECT' }, today, true, true)).toBe('REOPEN');
  });
});

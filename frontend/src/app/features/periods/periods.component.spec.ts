import { canForceClose, monthAction } from './periods.component';

describe('Clôtures (F8)', () => {
  const today = new Date(2026, 11, 17); // 17/12/2026

  it('offers nothing on a month frozen by a later close (D220)', () => {
    expect(monthAction({ month: '2026-08', closed: false, scope: null, closedWith: 'novembre 2026' }, new Date(2026, 11, 23), false, true)).toBe('NONE');
    expect(canForceClose({ error: { code: 'PREVIOUS_BLOCKED' } }, true)).toBeTrue();
    expect(canForceClose({ error: { code: 'PREVIOUS_BLOCKED' } }, false)).toBeFalse();
  });

  it('offers to close a past or current month, never a future one', () => {
    expect(monthAction({ month: '2026-11', closed: false, scope: null }, today, false, false)).toBe('CLOSE');
    expect(monthAction({ month: '2026-12', closed: false, scope: null }, today, false, false)).toBe('CLOSE');
    expect(monthAction({ month: '2027-01', closed: false, scope: null }, today, false, false)).toBe('NONE');
  });

  it('only the gérant may re-open', () => {
    expect(monthAction({ month: '2026-03', closed: true, scope: 'COMPANY' }, today, false, true)).toBe('REOPEN');
    expect(monthAction({ month: '2026-03', closed: true, scope: 'COMPANY' }, today, false, false)).toBe('NONE');
  });

  it('offers « Clôturer quand même » to the gérant only, for transit or bank lines', () => {
    const transit = { error: { code: 'TRANSIT_OPEN' } };
    expect(canForceClose(transit, true)).toBe(true);
    expect(canForceClose({ error: { code: 'BANK_UNEXPLAINED' } }, true)).toBe(true);
    expect(canForceClose(transit, false)).toBe(false);
    expect(canForceClose({ error: { code: 'ALREADY_CLOSED' } }, true)).toBe(false);
  });

  it('a company close is re-opened from the company view, not from a chantier', () => {
    expect(monthAction({ month: '2026-03', closed: true, scope: 'COMPANY' }, today, true, true)).toBe('NONE');
    expect(monthAction({ month: '2026-03', closed: true, scope: 'PROJECT' }, today, true, true)).toBe('REOPEN');
  });
});

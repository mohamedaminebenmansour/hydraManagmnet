import { nearDay } from './day-words';

describe('a day as a person says it (T42)', () => {
  const today = new Date('2026-12-26T09:00:00+01:00');
  it('counts the days, before and after', () => {
    expect(nearDay('2027-01-08', today)).toBe('vendredi 8 janvier, dans 13 jours');
    expect(nearDay('2027-01-01', today)).toBe('vendredi 1er janvier, dans 6 jours');
    expect(nearDay('2026-12-27', today)).toBe('demain, dimanche 27 décembre');
    expect(nearDay('2026-12-26', today)).toBe('aujourd\'hui, samedi 26 décembre');
    expect(nearDay('2026-12-20', today)).toBe('dimanche 20 décembre, il y a 6 jours');
    expect(nearDay('2025-12-26', today)).toBe('vendredi 26 décembre 2025, il y a 365 jours');
  });
});

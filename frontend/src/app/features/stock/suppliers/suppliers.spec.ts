import { onTime, prices, refusals } from './suppliers.component';

describe('T247 « Nos fournisseurs »', () => {
  it('says facts, and says when there is nothing to judge', () => {
    expect(onTime({ judged: 0, late: 0 })).toBe('Pas de date promise');
    expect(onTime({ judged: 1, late: 0 })).toBe('À l\'heure');
    expect(onTime({ judged: 5, late: 2 })).toBe('2 sur 5 en retard');
    expect(refusals({ lines: 0, refused: 0 })).toBe('Rien reçu');
    expect(refusals({ lines: 8, refused: 1 })).toBe('1 ligne sur 8');
    expect(prices({ compared: 0, up: 0, most: null })).toBe('Rien à comparer');
    expect(prices({ compared: 4, up: 0, most: null })).toBe('Aucune hausse');
    expect(prices({ compared: 4, up: 2, most: 12.5 })).toContain('2 en hausse, jusqu\'à +12,5 %');
  });
});

import { TradeWork, monthName, monthPlus, outputLine, tradeLine } from './workforce.component';

const work = (over: Partial<TradeWork> = {}): TradeWork => ({
  articleId: 'a', label: 'Pose', unit: 'ML', trades: [{ name: 'Poseur', people: 4, hours: 64, amount: null }], hours: 64, days: 2, quantity: 96, perDay: 48, before: 40, hoursPerUnit: 0.67, amount: null, ...over,
});

describe('T170 hours by trade', () => {
  it('says a trade and a number, never a person', () => {
    expect(tradeLine(work())).toBe('4 poseurs · 64 h · 96 ml');
    expect(tradeLine(work({ quantity: null }))).toBe('4 poseurs · 64 h');
  });

  it('puts the month before beside the output, and says when there is no quantity', () => {
    expect(outputLine(work())).toBe('48 ml par jour de travail, 40 ml le mois d\'avant.');
    expect(outputLine(work({ before: null }))).toBe('48 ml par jour de travail.');
    expect(outputLine(work({ perDay: null }))).toContain('Rendement inconnu');
    expect(outputLine(work({ articleId: null, perDay: null }))).toBe('');
  });

  it('goes over the new year', () => {
    expect(monthPlus('2026-01', -1)).toBe('2025-12');
    expect(monthPlus('2026-12', 1)).toBe('2027-01');
    expect(monthName('2026-08')).toBe('août 2026');
  });
});

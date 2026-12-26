import { csvCell } from './csv-cell';

describe('csvCell (MP7)', () => {
  it('keeps as a word what Excel would run', () => {
    for (const s of ['=1+1', '+216 20 000 000', '-2+3', '@SOMME(A1)', '=HYPERLINK("x")']) expect(csvCell(s)).toBe(`"'${s.replace(/"/g, '""')}"`);
  });
  it('leaves numbers, names and empty cells alone', () => {
    expect(['-12,500', '-3', 'Tuyau DN 200', null].map(csvCell)).toEqual(['"-12,500"', '"-3"', '"Tuyau DN 200"', '""']);
  });
});

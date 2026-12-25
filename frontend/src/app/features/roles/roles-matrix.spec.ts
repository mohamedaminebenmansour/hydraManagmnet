import { PERM_GROUPS, PERM_SENTENCES } from '@app/core/permissions';
import { matrixCsv, rightText } from './roles-matrix.component';

describe('Who may do what (T174)', () => {
  it('every right has French words, never its code', () => {
    const silent = PERM_GROUPS.flatMap(g => g.ids).filter(p => !PERM_SENTENCES[p]);
    expect(silent).toEqual([]);
    expect(rightText('STOCK_VIEW')).toBe('Voir le stock');
  });

  it('the file has one line per right and one column per role', () => {
    const lines = matrixCsv([{ id: '1', code: 'X', label: 'Pointeur "nuit"', isSystem: false, permissions: ['STOCK_VIEW'], userCount: 0, scope: 'ASSIGNED' }]).split('\r\n');
    expect(lines[0]).toContain('"Pointeur ""nuit"""');
    expect(lines.length).toBe(2 + PERM_GROUPS.flatMap(g => g.ids).length);
    expect(lines.filter(l => l.endsWith('"Oui"'))).toEqual(['"Voir le stock";"Oui"']);
  });
});

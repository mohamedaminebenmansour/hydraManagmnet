import { accountantWords } from './accountant-month.component';

describe('accountantWords (T207)', () => {
  const none = { at: null, by: null, provisional: false, changed: 0, toAsk: 0 };

  it('says nothing when the month is closed, complete and never sent', () => { expect(accountantWords(none, true)).toEqual([]); });

  it('says that an open month gives a provisional file, and what is missing', () => {
    const w = accountantWords({ ...none, toAsk: 3 }, false).join(' ');
    expect(w).toContain('PROVISOIRE');
    expect(w).toContain('3 pièces ou validations manquent');
    expect(accountantWords({ ...none, toAsk: 1 }, true)[0]).toContain('1 pièce ou validation manque');
  });

  it('says what changed since the last file', () => {
    expect(accountantWords({ at: '2027-02-03T09:00:00Z', by: 'Personne A', provisional: true, changed: 4, toAsk: 0 }, true)[0]).toMatch(/provisoire.*Personne A\. 4 lignes ont changé depuis/);
    expect(accountantWords({ at: '2027-02-03T09:00:00Z', by: 'Personne A', provisional: false, changed: 0, toAsk: 0 }, true)[0]).toContain('Rien n\'a changé depuis.');
  });
});

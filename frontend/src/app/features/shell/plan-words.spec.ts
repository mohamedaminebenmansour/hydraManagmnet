import { planWords } from './plan-words';

describe('planWords (T205)', () => {
  it('says nothing when there is nothing to say', () => { expect(planWords(null)).toBeNull(); });

  it('tells the gérant the day, that nothing is lost, and who to call', () => {
    const s = planWords({ state: 'ENDING', trial: true, last: '2027-01-25', readOnlyFrom: '2027-02-02', contact: '00 000 000' });
    expect(s).toContain('Votre essai se termine le 25/01/2027');
    expect(s).toContain('rien n\'est effacé');
    expect(s).toContain('00 000 000');
    expect(planWords({ state: 'GRACE', trial: false, last: '2027-01-25', readOnlyFrom: '2027-02-02' })).toContain('Votre abonnement s\'est terminé le 25/01/2027. HYDRA passe en lecture seule le 02/02/2027.');
  });

  it('never gives a day to somebody of the site', () => {
    const s = planWords({ state: 'READ_ONLY', trial: null, last: null, readOnlyFrom: null, contact: null });
    expect(s).toContain('Votre gérant sait pourquoi');
    expect(s).not.toMatch(/\d/);
  });
});

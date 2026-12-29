import { factsText } from './audit-words';

describe("Journal d'activité: before and after (T345)", () => {
  it('shows the facts, then the changes, three at most', () => {
    expect(factsText({ details: '{"name":"PRJ-A"}', changes: ['État : Ouvert → Clos'] })).toBe('Nom : PRJ-A · État : Ouvert → Clos');
    expect(factsText({ details: null, changes: ['a', 'b', 'c', 'd', 'e'] })).toBe('a · b · c · et 2 autres');
  });

  it('a line that has nothing to show says so, and so does a closed one', () => {
    expect(factsText({ details: '{"projectId":"x"}' })).toBe("Rien de plus n'est noté");
    expect(factsText({ details: '{}', changes: [], closed: true })).toBe('Le détail est réservé à qui ouvre la fiche');
  });
});

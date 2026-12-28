import { peopleSay, siteText } from '@app/features/place/place-words';
import { EveningSite } from '@app/features/place/place.api';
import { otherTeamSay, yesterdayLine } from './crew-words';

const his = { name: 'ST-A', people: 6, hours: 48, machines: 1, unseen: false }, away = { name: 'ST-B', people: 0, hours: 0, machines: 0, unseen: true };

describe('T353 ours and his, apart', () => {
  it('one line per subcontractor; planned and not seen is a fact, never « absent »', () => {
    expect(otherTeamSay(his)).toBe('ST-A : 6 personnes, 48 h, 1 engin');
    expect(otherTeamSay(away)).toBe('ST-B : prévu, personne vu');
  });

  it('« Hier » says ours first, then each subcontractor', () => {
    const line = yesterdayLine({ projectId: 'p', name: 'PRJ-A', written: true, people: 4, hours: 32, article: null, quantity: null, uom: null, others: 0, teams: [his, away] }, '2026-12-01', false);
    expect(line.detail).toBe('Nous : 4 personnes, 32 h. ST-A : 6 personnes, 48 h, 1 engin. ST-B : prévu, personne vu');
  });

  it('« Ce soir », on the page and in the copied text', () => {
    const s = { projectId: 'p', name: 'PRJ-A', news: true, lastNews: null, sheet: true, people: 0, hours: 0, teams: [his], works: [], photos: 0, deliveries: [], voices: null, alerts: [], more: 0, waiting: [] } as EveningSite;
    expect(peopleSay(s)).toBe('Nous : personne');
    expect(siteText(s, '2026-12-01')).toContain('ST-A : 6 personnes');
    expect(peopleSay({ ...s, teams: [], people: 4, hours: 32 })).toBe('4 personnes, 32 h');
  });
});

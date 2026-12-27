import { MODULES } from '../../app.modules';
import { buildPlaces, groupsOf, locate } from './places';
import { FIRST_PAGES, simpler } from './simple-menu';

/** T207 (D312): the simple menu puts pages under « Plus », it never removes one. */
describe('The simple menu', () => {
  const all = buildPlaces(MODULES, () => true), simple = all.map(simpler);

  it('keeps every page of every place', () => {
    for (const [i, p] of simple.entries()) expect(p.pages.map(e => e.path).sort()).withContext(p.label).toEqual(all[i].pages.map(e => e.path).sort());
  });

  it('shows five tabs at most, without groups', () => {
    for (const p of simple.filter(x => x.code !== 'compte')) {
      expect(p.pages.filter(e => !e.tab.more).length).withContext(p.label).toBeLessThanOrEqual(5);
      expect(groupsOf(p)).withContext(p.label).toEqual([]);
    }
  });

  it('names only pages that exist', () => {
    const paths = MODULES.flatMap(m => m.menu).map(e => e.path);
    expect(FIRST_PAGES.filter(p => !paths.includes(p))).toEqual([]);
  });

  it('still finds a page that is under « Plus »', () => {
    const at = locate(simple, '/tresorerie/prevision')!;
    expect([at.place.label, at.page.tab.label, at.page.tab.more]).toEqual(['Argent', 'Prévision', true]);
  });

  it('leaves a person with few pages as they are', () => {
    const mechanic = buildPlaces(MODULES, e => ['', 'PROJECT_READ', 'TICKET_READ', 'MACHINE_READ', 'FIELD_CREATE'].includes(e.perm ?? '')).find(p => p.code === 'chantiers')!;
    expect(simpler({ ...mechanic, pages: mechanic.pages.slice(0, 5) }).pages.some(p => p.tab.more)).toBeFalse();
  });
});

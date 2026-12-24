import { MODULES } from '../../app.modules';
import { MenuEntry } from './menu';
import { buildPlaces, searchPages } from './places';
import { navAt, navOf, phoneBar, worksOnSite } from './site-menu';

/** T76 (D206): the short menu of who works on site. The two tests of places.spec.ts on the six places are unchanged. */
describe('The pages of the site manager (T76)', () => {
  const SITE = 'PROJECT_READ TICKET_READ STOCK_VIEW STOCK_MOVE FIELD_CREATE SITE_DAY_READ';
  const can = (perms: string) => (p: string) => perms.split(' ').includes(p);
  const places = (perms: string, box = true) => buildPlaces(MODULES, (e: MenuEntry) => !e.ownerOnly && (!e.boxHolderOnly || box) && (!e.perm || can(perms)(e.perm))).filter(p => p.code !== 'compte');
  const words = (perms: string, box = true) => navOf(places(perms, box), can(perms)).map(i => i.label);

  it('six pages, in the order of the study, with the sheet of the day (T59); five without a cash box', () => {
    expect(words(SITE)).toEqual(['Accueil', 'Mes saisies', 'Fiche du jour', 'Ma caisse', 'Problèmes', 'Chantier']);
    expect(words(SITE, false)).toEqual(['Accueil', 'Mes saisies', 'Fiche du jour', 'Problèmes', 'Chantier']);
  });

  it('« Arrêts » comes with its right, and stays out of the bar of a phone (T94)', () => {
    const stops = SITE + ' STOP_DECLARE';
    expect(words(stops)).toEqual(['Accueil', 'Mes saisies', 'Fiche du jour', 'Ma caisse', 'Problèmes', 'Arrêts', 'Chantier']);
    expect(phoneBar(navOf(places(stops), can(stops))).map(i => i.label)).toEqual(['Accueil', 'Mes saisies', 'Ma caisse', 'Chantier']);
  });

  it('« Essais » comes with its right, under « Menu » on a phone (T123)', () => {
    const tests = SITE + ' TEST_NOTE';
    expect(words(tests)).toEqual(['Accueil', 'Mes saisies', 'Fiche du jour', 'Ma caisse', 'Problèmes', 'Essais', 'Chantier']);
    expect(phoneBar(navOf(places(tests), can(tests))).map(i => i.label)).toEqual(['Accueil', 'Mes saisies', 'Ma caisse', 'Chantier']);
  });

  it('« En plus » comes with its right, under « Menu » on a phone (T122)', () => {
    const extra = SITE + ' EXTRA_WRITE';
    expect(words(extra)).toEqual(['Accueil', 'Mes saisies', 'Fiche du jour', 'Ma caisse', 'Problèmes', 'En plus', 'Chantier']);
    expect(phoneBar(navOf(places(extra), can(extra))).map(i => i.label)).toEqual(['Accueil', 'Mes saisies', 'Ma caisse', 'Chantier']);
  });

  it('a storekeeper keeps « Stock », and one right of the office gives the whole menu back', () => {
    expect(words('STOCK_VIEW STOCK_MOVE')).toEqual(['Accueil', 'Stock']);
    for (const more of ['STOCK_ADMIN', 'PURCHASE_READ', 'CASH_READ', 'COST_READ', 'FIELD_CHECK', 'INVOICE_READ', 'CASH_DRAFT', 'BANK_READ', 'PURCHASE_WRITE']) {
      expect(worksOnSite(can(`${SITE} ${more}`))).withContext(more).toBeFalse();
      expect(words(`${SITE} ${more}`)).withContext(more).toContain('Stock');
    }
    for (const less of SITE.split(' ').filter(p => p !== 'STOCK_VIEW' && p !== 'SITE_DAY_READ')) expect(worksOnSite(can(SITE.replace(less, '')))).withContext(less).toBeFalse();
  });

  it('hides, never removes: « Ctrl K » still finds the pages of Stock', () => {
    expect(searchPages(places(SITE), 'mouvements').map(f => f.path)).toContain('/stock/mouvements');
    expect(searchPages(places(SITE), 'receptions').map(f => f.path)).toContain('/stock/receptions');
  });

  it('lights the open page, also inside it, and none on a page of Stock', () => {
    const items = navOf(places(SITE), can(SITE));
    expect(['/', '/mes-actions', '/terrain?status=PENDING', '/tickets/4', '/projects/p1?onglet=equipe', '/ma-caisse', '/fiches/p1/2026-12-23', '/stock/receptions'].map(u => navAt(items, u)))
      .toEqual(['accueil', 'accueil', 'saisies', 'problemes', 'chantier', 'caisse', 'fiches', null]);
  });

  it('four words beside « Menu » on a phone; a problem has its big button on the home page', () => {
    expect(phoneBar(navOf(places(SITE), can(SITE))).map(i => i.label)).toEqual(['Accueil', 'Mes saisies', 'Ma caisse', 'Chantier']);
    expect(phoneBar(navOf(places(SITE, false), can(SITE))).map(i => i.label)).toEqual(['Accueil', 'Mes saisies', 'Fiche du jour', 'Chantier']);
  });
});

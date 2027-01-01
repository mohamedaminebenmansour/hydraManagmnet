import { Route } from '@angular/router';
import { MODULES } from '../../app.modules';
import { PAGES } from '../../app.pages';
import { MenuEntry } from './menu';
import { Place, buildPlaces, groupsOf, locate, searchPages } from './places';

/**
 * Rights of the 16 default roles, copied from the migrations V2, V4, V11, V14, V22, V30, V63 to V78, V125 (only those that open a page).
 * The server side of the same table is AccessMatrixTest. If a migration changes a role, change it here too.
 */
const ROLES: Record<string, string> = {
  DIRECTION: 'PROJECT_READ TICKET_READ AUDIT_VIEW STOCK_VIEW PERIOD_CLOSE BANK_RECONCILE COST_READ PURCHASE_READ INVOICE_READ CASH_READ',
  FINANCE: 'PROJECT_READ TICKET_READ CASH_READ CASH_DRAFT CASH_SUBMIT BANK_RECONCILE COST_READ FIELD_CREATE PURCHASE_READ INVOICE_READ CTL_READ VOICE_LISTEN',
  COMPTABLE_EXT: 'PROJECT_READ TICKET_READ CASH_READ CTL_READ AUDIT_VIEW COST_READ PURCHASE_READ INVOICE_READ',
  ACHAT: 'PROJECT_READ STOCK_VIEW STOCK_MOVE FIELD_CREATE PURCHASE_READ PURCHASE_WRITE INVOICE_READ INVOICE_WRITE VOICE_LISTEN',
  CHEF_PROJET: 'PROJECT_READ TICKET_READ CASH_READ CASH_DRAFT CASH_SUBMIT STOCK_VIEW STOCK_MOVE COST_READ FIELD_CREATE PURCHASE_READ PURCHASE_WRITE INVOICE_READ EXTRA_WRITE TEST_NOTE VOICE_LISTEN',
  CONDUCTEUR: 'PROJECT_READ TICKET_READ CASH_READ CASH_DRAFT STOCK_VIEW STOCK_MOVE COST_READ FIELD_CREATE PURCHASE_READ EXTRA_WRITE TEST_NOTE VOICE_LISTEN',
  BUREAU: 'PROJECT_READ TICKET_READ FIELD_CREATE PURCHASE_READ VOICE_LISTEN',
  TEAM_LEAD: 'PROJECT_READ TICKET_READ TICKET_WRITE SITE_DAY_READ MACHINE_READ FIELD_CREATE PAPER_SEND',
  MECHANIC: 'PROJECT_READ TICKET_READ TICKET_WRITE MACHINE_READ MACHINE_REPAIR FIELD_CREATE PAPER_SEND',
  CHEF_CHANTIER: 'PROJECT_READ TICKET_READ STOCK_VIEW STOCK_MOVE FIELD_CREATE EXTRA_WRITE TEST_NOTE VOICE_LISTEN',
  INGENIEUR: 'PROJECT_READ TICKET_READ FIELD_CREATE EXTRA_WRITE TEST_NOTE',
  QA: 'PROJECT_READ TICKET_READ QUALITY_WRITE TEST_NOTE',
  HSE: 'PROJECT_READ TICKET_READ STOP_DECLARE',
  MAGASIN: 'PROJECT_READ TICKET_READ STOCK_VIEW STOCK_MOVE STOCK_ADMIN FIELD_CREATE VOICE_LISTEN',
  METREUR: 'PROJECT_READ TICKET_READ MARKET_READ SUBCONTRACT_READ FIELD_CREATE EXTRA_WRITE TEST_NOTE',
  DOC_CTRL: 'PROJECT_READ',
  SOUS_TRAITANT: 'PROJECT_READ',
};

const entries = MODULES.flatMap(m => m.menu);
const owner = buildPlaces(MODULES, () => true);
const may = (perms: string) => (e: MenuEntry) => !e.ownerOnly && (!e.perm || perms.split(' ').includes(e.perm));
const menuOf = (places: Place[]) => places.filter(p => p.code !== 'compte').map(p => p.label).join(', ');
const tabsOf = (places: Place[], label: string) => places.find(p => p.label === label)?.pages.map(p => p.tab.label);

describe('The menu in six places (T18, FRONT-V2.md §3)', () => {
  it('gives each default role its places, and nothing else', () => {
    const found = Object.fromEntries(Object.entries(ROLES).map(([role, perms]) => [role, menuOf(buildPlaces(MODULES, may(perms)))]));
    expect(found).toEqual({
      DIRECTION: 'Accueil, Chantiers, Achats, Stock, Argent',
      FINANCE: 'Accueil, Chantiers, Achats, Argent',
      COMPTABLE_EXT: 'Accueil, Chantiers, Achats, Argent',
      ACHAT: 'Accueil, Chantiers, Achats, Stock',
      CHEF_PROJET: 'Accueil, Chantiers, Achats, Stock, Argent',
      CONDUCTEUR: 'Accueil, Chantiers, Achats, Stock, Argent',
      BUREAU: 'Accueil, Chantiers, Achats',
      TEAM_LEAD: 'Accueil, Chantiers',
      MECHANIC: 'Accueil, Chantiers',
      CHEF_CHANTIER: 'Accueil, Chantiers, Stock',
      INGENIEUR: 'Accueil, Chantiers',
      QA: 'Accueil, Chantiers',
      HSE: 'Accueil, Chantiers',
      MAGASIN: 'Accueil, Chantiers, Stock',
      METREUR: 'Accueil, Chantiers',
      DOC_CTRL: 'Accueil, Chantiers',
      SOUS_TRAITANT: 'Accueil, Chantiers',
    });
    expect(menuOf(owner)).toBe('Accueil, Chantiers, Achats, Stock, Argent, Réglages');
  });

  it('loses no page: whoever has the right to a page finds it once', () => {
    for (const perms of [...Object.values(ROLES), 'AUDIT_VIEW', 'STOCK_VIEW', 'CTL_READ', 'PERIOD_CLOSE', '']) {
      const shown = buildPlaces(MODULES, may(perms)).flatMap(p => p.pages.map(e => e.path)).sort();
      expect(shown).withContext(perms).toEqual(entries.filter(may(perms)).map(e => e.path).sort());
    }
  });

  it('every list page of the app is in the menu', () => {
    // Opened from another page, by name on purpose.
    const inside = ['mon-compte', 'mes-taches', 'processes/start', 'processes/builder', 'roles/matrice', 'couts/depenses', 'couts/marge', 'couts/a-la-fin',
      'tresorerie/a-payer/sans-facture', 'tresorerie/a-payer/on-nous-doit', 'tresorerie/non-vues', 'tresorerie/parties/importer', 'stock/articles/importer', 'soldes-de-depart', 'tresorerie/demandes', 'soucis', 'fiches-de-role', 'engins/gasoil', 'papiers-du-mois', 'egal', 'entreprise/modules'];
    const pages: Route[] = PAGES;
    const missing = pages.map(r => r.path ?? '').filter(p => !/:|\/(new|nouveau|reglages)$/.test(p) && !inside.includes(p))
      .filter(p => !entries.some(e => e.path === '/' + p));
    expect(missing).toEqual([]);
  });

  it('puts the deliveries under Stock for who does not see the purchases, the journal under the account for who sets nothing', () => {
    expect(tabsOf(buildPlaces(MODULES, may(ROLES['CHEF_CHANTIER'])), 'Stock')).toContain('Réceptions');
    expect(tabsOf(buildPlaces(MODULES, may(ROLES['ACHAT'])), 'Achats')).toContain('Réceptions');
    expect(tabsOf(buildPlaces(MODULES, may(ROLES['ACHAT'])), 'Stock')).not.toContain('Réceptions');
    expect(tabsOf(buildPlaces(MODULES, may(ROLES['COMPTABLE_EXT'])), 'Mon compte')).toEqual(['Journal']);
    expect(tabsOf(owner, 'Réglages')).toContain('Journal');
  });

  it('opens « Argent » on « À payer » for who pays, on « Où va l\'argent » for who only reads', () => {
    expect(buildPlaces(MODULES, may(ROLES['FINANCE'])).find(p => p.code === 'argent')?.path).toBe('/tresorerie/a-payer');
    expect(buildPlaces(MODULES, may(ROLES['CONDUCTEUR'])).find(p => p.code === 'argent')?.path).toBe('/tresorerie/ou-va-argent');
  });

  it('sorts every page of « Argent » in three groups by moment, seven at most in each (T58)', () => {
    const argent = (perms: string) => buildPlaces(MODULES, may(perms)).find(p => p.code === 'argent')!;
    const all = owner.find(p => p.code === 'argent')!;
    expect(all.pages.filter(p => !p.tab.group || p.tab.more).map(p => p.path)).toEqual([]);
    expect(Object.fromEntries(groupsOf(all).map(g => [g.label, g.pages.map(p => p.tab.label)]))).toEqual({
      'Chaque jour': ['À payer', 'Caisses', 'Banque', 'Bons pour paiement', 'Relevés de caisse', 'Avances ouvertes'],
      'Contrôler': ['État des comptes', 'Fin de mois', 'Contrôle Excel', 'Deux preuves', 'À regarder', 'Comptages de caisse', 'Écarts de caisse', 'Retenues à la source'],
      'Décider': ['Où va l\'argent', 'Prévision', 'Tiers'],
    });
    for (const perms of Object.values(ROLES).filter(r => r.includes('CASH_READ'))) {
      expect(groupsOf(argent(perms)).flatMap(g => g.pages).length).toBe(argent(perms).pages.length);
    }
    expect(groupsOf(owner.find(p => p.code === 'achats')!)).toEqual([]);
  });

  it('sorts the pages of « Chantiers » in three groups; who sees five or fewer keeps one line (T138)', () => {
    const all = owner.find(p => p.code === 'chantiers')!;
    expect(Object.fromEntries(groupsOf(all).map(g => [g.label, g.pages.map(p => p.tab.label)]))).toEqual({
      'Chaque jour': ['Liste', 'Ce soir', 'Avancement', 'À écouter', 'Demandes', 'La semaine', 'Réunion', 'Fiches du jour', 'Pointage', 'Saisies', 'Engins', 'Signalements'],
      'Contrôler': ['Coûts', 'Heures par métier', 'Essais du chantier', 'PV d\'essais', 'Arrêts', 'Papiers à renouveler'],
      'Client': ['Marchés clients', 'Travaux en plus', 'Courriers', 'À réclamer'],
    });
    expect(groupsOf(all).flatMap(g => g.pages).length).withContext('no page is lost').toBe(all.pages.length);
    expect(all.path).toBe('/projects');
    const few = buildPlaces(MODULES, may('PROJECT_READ TICKET_READ COST_READ MARKET_READ')).find(p => p.code === 'chantiers')!;
    expect(few.pages.length).toBe(5);
    expect(groupsOf(few)).toEqual([]);
  });

  it('knows the place of an address, also for a fiche', () => {
    const at = (url: string) => { const f = locate(owner, url); return f && `${f.place.label} / ${f.page.tab.label}${f.exact ? '' : ' / fiche'}`; };
    expect(at('/')).toBe('Accueil / Aujourd\'hui');
    expect(at('/tresorerie?page=2')).toBe('Argent / Caisses');
    expect(at('/tresorerie/operations/12')).toBe('Argent / Caisses / fiche');
    expect(at('/tresorerie/caisses/12')).toBe('Argent / Caisses / fiche');
    expect(at('/stock/receptions/4')).toBe('Achats / Réceptions / fiche');
    expect(at('/tresorerie/a-payer/sans-facture')).toBe('Argent / À payer');   // a tab inside the page: those of the place stay
    expect(at('/tresorerie/non-vues')).toBe('Argent / Banque');
    expect(at('/documents/9')).toBe('Chantiers / Liste / fiche');
    expect(at('/mon-compte')).toBeNull();
    expect(at('/stockage')).toBeNull();
  });

  it('finds a page by its new name, its old name, without accents', () => {
    const find = (q: string) => searchPages(owner, q).map(f => f.path);
    expect(find('trésorerie')[0]).toBe('/tresorerie/caisses');
    expect(find('TRESORERIE')[0]).toBe('/tresorerie/caisses');
    expect(find('materiel')).toEqual(['/stock']);
    expect(find('expliquer')).toEqual(['/tresorerie/a-expliquer']);
    expect(find('mes actions')).toEqual(['/mes-actions']);
    expect(find('argent caisse').length).toBeGreaterThan(2);
    expect(find('zzz')).toEqual([]);
    expect(searchPages(buildPlaces(MODULES, may(ROLES['HSE'])), 'caisse')).toEqual([]);
  });
});

import { homeTiles, rareActs, siteTiles } from './home-acts';

const has = (perms: string) => (p: string) => perms.split(' ').includes(p);
const SITE = 'PROJECT_READ TICKET_READ TICKET_WRITE STOCK_VIEW STOCK_MOVE FIELD_CREATE';
const tiles = (perms: string) => { const t = siteTiles(has(perms)); return t && [t.first.label, ...t.others.map(a => a.short)]; };

describe('Tiles of who works on site (T127)', () => {
  it('each person begins with their most used act, and nothing is lost', () => {
    expect(tiles(SITE + ' SITE_DAY_READ')).toEqual(['Fiche du jour', 'Bon de caisse', 'Problème', 'Sortie', 'Réception']);
    expect(tiles(SITE + ' STOCK_ADMIN')).withContext('the storekeeper').toEqual(['Réceptionner', 'Sortie', 'Problème', 'Bon de caisse']);
    expect(tiles(SITE)).withContext('without the sheet of the day').toEqual(['Bon de caisse', 'Travail', 'Problème', 'Sortie', 'Réception']);
    expect(tiles('FIELD_CREATE PURCHASE_WRITE')).withContext('the office keeps its own').toBeNull();
  });

  it('the four big buttons, by right; what does not fit is under them, never lost (T138)', () => {
    const seen = (perms: string, owner = false) => { const t = homeTiles(p => owner || has(perms)(p), owner); return [t.tiles.map(a => a.short), t.rest.map(a => a.short)]; };
    expect(seen(SITE + ' SITE_DAY_READ STOP_DECLARE')).toEqual([['Fiche du jour', 'Bon de caisse', 'Problème', 'Sortie'], ['Dire', 'J\'ai besoin de…', 'Réception', 'Arrêt']]);
    expect(seen('', true)).withContext('the gérant').toEqual([['Décider', 'Argent', 'Chantiers', 'Blocages'], ['Opération', 'Commande', 'Facture', 'Réception', 'Déposer un papier']]);
    expect(seen('CASH_READ BANK_READ CASH_DRAFT BANK_RECONCILE INVOICE_WRITE TICKET_WRITE')).withContext('finance').toEqual([['Payer', 'Encaisser', 'Facture', 'Banque'], ['Papiers', 'Problème']]);
    expect(seen('PURCHASE_WRITE MARKET_READ COST_READ STOCK_MOVE')).withContext('project manager').toEqual([['Commande', 'Décomptes', 'Coûts', 'Réception'], []]);
    expect(seen('PURCHASE_WRITE INVOICE_WRITE STOCK_MOVE')).withContext('buyer').toEqual([['Commande', 'Facture', 'Réception'], []]);
    expect(seen('PROJECT_READ')).withContext('who only reads').toEqual([[], []]);
  });

  it('one drawing, one meaning: two buttons of one person never look the same (T138)', () => {
    for (const [perms, owner] of [[SITE + ' SITE_DAY_READ', false], ['', true], ['CASH_READ BANK_READ CASH_DRAFT BANK_RECONCILE INVOICE_WRITE', false], ['PURCHASE_WRITE MARKET_READ COST_READ STOCK_MOVE', false]] as const) {
      const pictures = homeTiles(p => owner || has(perms)(p), owner).tiles.map(a => a.picture);
      expect(new Set(pictures).size).withContext(pictures.join()).toBe(pictures.length);
    }
  });

  it('« Problème » goes straight to the form of a problem', () => {
    expect(siteTiles(has(SITE))!.others.find(a => a.short === 'Problème')?.params).toEqual({ type: 'PROBLEME' });
  });

  it('what is rare is one press away, by right, and never for the office', () => {
    expect(rareActs(has('FIELD_CREATE STOP_DECLARE TEST_NOTE')).map(a => a.short)).toEqual(['Arrêt', 'Essai']);
    expect(rareActs(has('FIELD_CREATE STOP_DECLARE PURCHASE_WRITE'))).toEqual([]);
  });
});

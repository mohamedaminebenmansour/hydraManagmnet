import { rareActs, siteTiles } from './home-acts';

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

  it('« Problème » goes straight to the form of a problem', () => {
    expect(siteTiles(has(SITE))!.others.find(a => a.short === 'Problème')?.params).toEqual({ type: 'PROBLEME' });
  });

  it('what is rare is one press away, by right, and never for the office', () => {
    expect(rareActs(has('FIELD_CREATE STOP_DECLARE TEST_NOTE')).map(a => a.short)).toEqual(['Arrêt', 'Essai']);
    expect(rareActs(has('FIELD_CREATE STOP_DECLARE PURCHASE_WRITE'))).toEqual([]);
  });
});

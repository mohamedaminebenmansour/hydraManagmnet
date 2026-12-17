import { MODULES } from '../../app.modules';
import { MenuEntry, buildMenu } from './menu';

describe('buildMenu (F6, SH-01: menu from the module manifests and the permissions)', () => {
  const can = (perms: string[]) => (e: MenuEntry) => !e.perm || perms.includes(e.perm);

  it('shows only the pages the user may open', () => {
    const lines = buildMenu(MODULES, can(['CASH_READ']));
    const labels = lines.map(l => (l.kind === 'item' ? l.entry.label : l.label));
    expect(labels).toContain('Trésorerie');
    expect(labels).not.toContain('Chantiers');
    expect(labels).not.toContain('Achats');
  });

  it('groups the purchase pages under « Achats », in order', () => {
    const achats = buildMenu(MODULES, can(['STOCK_VIEW'])).find(l => l.kind === 'group');
    expect(achats?.kind === 'group' ? achats.children.map(c => c.label) : [])
      .toEqual(['Commandes', 'Réceptions fournisseur', 'Factures', 'Rapprochement']);
  });

  it('every entry path is unique', () => {
    const paths = MODULES.flatMap(m => m.menu.map(e => e.path));
    expect(new Set(paths).size).toBe(paths.length);
  });
});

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
    const achats = (perms: string[]) => {
      const g = buildMenu(MODULES, can(perms)).find(l => l.kind === 'group');
      return g?.kind === 'group' ? g.children.map(c => c.label) : [];
    };
    expect(achats(['STOCK_VIEW', 'PURCHASE_READ', 'INVOICE_READ']))
      .toEqual(['Commandes', 'Réceptions fournisseur', 'Factures', 'Rapprochement']);
    // T16 (D151): one right per job
    expect(achats(['STOCK_VIEW'])).toEqual(['Réceptions fournisseur']);
    expect(achats(['INVOICE_READ'])).toEqual(['Factures']);
  });

  it('every entry path is unique', () => {
    const paths = MODULES.flatMap(m => m.menu.map(e => e.path));
    expect(new Set(paths).size).toBe(paths.length);
  });
});

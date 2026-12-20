import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Matériel et achats » module. The route guard uses the same permission. */
export const STOCK_MANIFEST: ModuleManifest = {
  code: 'stock',
  label: 'Matériel et achats',
  menu: [
    { label: 'Matériel', icon: 'pi-box', path: '/stock', perm: PERM.STOCK_VIEW, color: '#0d9488', order: 80 },
    { label: 'Commandes', icon: 'pi-shopping-cart', path: '/stock/commandes', perm: PERM.PURCHASE_READ, color: '#2563eb', order: 90, group: { label: 'Achats', icon: 'pi-shopping-cart', color: '#2563eb' } },
    { label: 'Réceptions fournisseur', icon: 'pi-truck', path: '/stock/receptions', perm: PERM.STOCK_VIEW, color: '#16a34a', order: 91, group: { label: 'Achats', icon: 'pi-shopping-cart', color: '#2563eb' } },
    { label: 'Factures', icon: 'pi-file', path: '/stock/factures', perm: PERM.INVOICE_READ, color: '#7c3aed', order: 92, group: { label: 'Achats', icon: 'pi-shopping-cart', color: '#2563eb' } },
    { label: 'Rapprochement', icon: 'pi-verify', path: '/stock/rapprochement', perm: PERM.PURCHASE_READ, color: '#7c3aed', order: 93, group: { label: 'Achats', icon: 'pi-shopping-cart', color: '#2563eb' } },
  ]
};

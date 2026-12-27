import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Matériel et achats » module. The route guard uses the same permission. */
export const STOCK_MANIFEST: ModuleManifest = {
  code: 'stock',
  label: 'Matériel et achats',
  menu: [
    { label: 'Matériel', icon: 'pi-box', path: '/stock', perm: PERM.STOCK_VIEW, color: 'var(--hy-brand)', order: 80,
      tab: { place: 'stock', label: 'Vue d\'ensemble', order: 1 } },
    { label: 'Commandes', icon: 'pi-shopping-cart', path: '/stock/commandes', perm: PERM.PURCHASE_READ, color: 'var(--hy-brand)', order: 90, group: { label: 'Achats', icon: 'pi-shopping-cart', color: 'var(--hy-brand)' },
      tab: { place: 'achats', label: 'Commandes', order: 1, opensOn: { perm: PERM.PURCHASE_WRITE, params: { status: 'CONFIRMED' } } } },
    { label: 'Réceptions fournisseur', icon: 'pi-truck', path: '/stock/receptions', perm: PERM.STOCK_VIEW, color: 'var(--hy-ok)', order: 91, group: { label: 'Achats', icon: 'pi-shopping-cart', color: 'var(--hy-brand)' },
      tab: { place: 'achats', label: 'Réceptions', order: 2, otherwise: 'stock' } },
    { label: 'Factures', icon: 'pi-file', path: '/stock/factures', perm: PERM.INVOICE_READ, color: 'var(--hy-info)', order: 92, group: { label: 'Achats', icon: 'pi-shopping-cart', color: 'var(--hy-brand)' },
      tab: { place: 'achats', label: 'Factures', order: 3, opensOn: { perm: PERM.INVOICE_WRITE, params: { status: 'DRAFT' } } } },
    { label: 'Rapprochement', icon: 'pi-verified', path: '/stock/rapprochement', perm: PERM.PURCHASE_READ, color: 'var(--hy-info)', order: 93, group: { label: 'Achats', icon: 'pi-shopping-cart', color: 'var(--hy-brand)' },
      tab: { place: 'achats', label: 'Rapprochement', order: 4 } },
    { label: 'Livraisons à valoriser', icon: 'pi-exclamation-triangle', path: '/stock/a-valoriser', perm: PERM.PURCHASE_READ, color: 'var(--hy-brand)', order: 94,
      tab: { place: 'achats', label: 'À valoriser', order: 5 } },
    { label: 'Devis fournisseurs', icon: 'pi-file', path: '/stock/devis', perm: PERM.PURCHASE_READ, color: 'var(--hy-brand)', order: 95,
      tab: { place: 'achats', label: 'Devis', order: 6 } },
    { label: 'Devis à comparer', icon: 'pi-arrow-right-arrow-left', path: '/stock/a-comparer', perm: PERM.PURCHASE_READ, color: 'var(--hy-brand)', order: 96,
      tab: { place: 'achats', label: 'À comparer', order: 7 } },
    { label: 'Agréments', icon: 'pi-verified', path: '/stock/agrements', perm: PERM.PURCHASE_READ, color: 'var(--hy-brand)', order: 97,
      tab: { place: 'achats', label: 'Agréments', order: 8 } },
    { label: 'Nos fournisseurs', icon: 'pi-truck', path: '/stock/fournisseurs', perm: PERM.PURCHASE_READ, color: 'var(--hy-brand)', order: 98,
      tab: { place: 'achats', label: 'Nos fournisseurs', order: 9, more: true } },
    { label: 'Stock par emplacement', icon: 'pi-box', path: '/stock/stocks', perm: PERM.STOCK_VIEW, color: 'var(--hy-brand)', order: 81,
      tab: { place: 'stock', label: 'En stock', order: 2 } },
    { label: 'Mouvements de stock', icon: 'pi-history', path: '/stock/mouvements', perm: PERM.STOCK_VIEW, color: 'var(--hy-brand)', order: 82,
      tab: { place: 'stock', label: 'Mouvements', order: 3 } },
    { label: 'Bons de sortie', icon: 'pi-sign-out', path: '/stock/sorties', perm: PERM.STOCK_VIEW, color: 'var(--hy-brand)', order: 82,
      tab: { place: 'stock', label: 'Sorties', order: 4 } },
    { label: 'Chez les sous-traitants', icon: 'pi-users', path: '/stock/chez-qui', perm: PERM.STOCK_VIEW, color: 'var(--hy-brand)', order: 82,
      tab: { place: 'stock', label: 'Chez qui ?', order: 5 } },
    { label: 'Articles', icon: 'pi-tag', path: '/stock/articles', perm: PERM.STOCK_VIEW, color: 'var(--hy-brand)', order: 83,
      tab: { place: 'stock', label: 'Articles', order: 6 } },
    { label: 'Emplacements', icon: 'pi-map-marker', path: '/stock/emplacements', perm: PERM.STOCK_VIEW, color: 'var(--hy-brand)', order: 84,
      tab: { place: 'stock', label: 'Emplacements', order: 7 } },
    { label: 'Non posé (inventaire)', icon: 'pi-box', path: '/stock/non-pose', perm: PERM.STOCK_VIEW, color: 'var(--hy-brand)', order: 85,
      tab: { place: 'stock', label: 'Non posé', order: 8, more: true } },
  ]
};

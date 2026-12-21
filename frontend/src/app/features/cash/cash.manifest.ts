import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Trésorerie » module. The route guard uses the same permission. */
export const CASH_MANIFEST: ModuleManifest = {
  code: 'cash',
  label: 'Trésorerie',
  menu: [
    { label: 'Trésorerie', icon: 'pi-wallet', path: '/tresorerie', perm: PERM.CASH_READ, color: '#0d9488', order: 30,
      tab: { place: 'argent', label: 'Vue d\'ensemble', order: 15, more: true } },
    { label: 'Espace Finance', icon: 'pi-briefcase', path: '/tresorerie/finance', perm: PERM.CASH_READ, color: '#0891b2', order: 50,
      tab: { place: 'argent', label: 'Espace Finance', order: 13, more: true } },
    { label: 'À payer', icon: 'pi-money-bill', path: '/tresorerie/a-payer', perm: PERM.CASH_SUBMIT, color: '#b45309', order: 52,
      tab: { place: 'argent', label: 'À payer', order: 1, also: ['/tresorerie/a-payer/sans-facture'] } },
    { label: 'Bons pour paiement', icon: 'pi-receipt', path: '/tresorerie/bons', perm: PERM.CASH_READ, color: '#0f766e', order: 53,
      tab: { place: 'argent', label: 'Bons pour paiement', order: 10, more: true } },
    { label: 'Comptages de caisse', icon: 'pi-calculator', path: '/tresorerie/comptages', perm: PERM.CASH_READ, color: '#7c3aed', order: 54,
      tab: { place: 'argent', label: 'Comptages de caisse', order: 11, more: true } },
    { label: 'Relevés de caisse', icon: 'pi-list-check', path: '/tresorerie/releves', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 54.5,
      tab: { place: 'argent', label: 'Relevés de caisse', order: 11.5, more: true } },
    { label: 'Avances ouvertes', icon: 'pi-user-minus', path: '/tresorerie/avances', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 54.6,
      tab: { place: 'argent', label: 'Avances ouvertes', order: 11.6, more: true } },
    { label: 'À expliquer (banque)', icon: 'pi-question-circle', path: '/tresorerie/a-expliquer', perm: PERM.BANK_RECONCILE, color: '#1d4ed8', order: 55,
      tab: { place: 'argent', label: 'Banque', order: 5, also: ['/tresorerie/non-vues'] } },
    { label: 'Caisses et comptes', icon: 'pi-wallet', path: '/tresorerie/caisses', perm: PERM.CASH_READ, color: '#0d9488', order: 31,
      tab: { place: 'argent', label: 'Caisses', order: 4 } },
    { label: 'Écarts de caisse', icon: 'pi-exclamation-triangle', path: '/tresorerie/ecarts', perm: PERM.CASH_READ, color: '#7c3aed', order: 56,
      tab: { place: 'argent', label: 'Écarts de caisse', order: 12, more: true } },
    { label: 'Sous-traitants et fournisseurs', icon: 'pi-users', path: '/tresorerie/parties', perm: PERM.CASH_READ, color: '#0d9488', order: 57,
      tab: { place: 'argent', label: 'Tiers', order: 14, more: true } },
    { label: 'Où va l\'argent', icon: 'pi-sitemap', path: '/tresorerie/ou-va-argent', perm: PERM.CASH_READ, color: '#0d9488', order: 32,
      tab: { place: 'argent', label: 'Où va l\'argent', order: 2 } },
    { label: 'État des comptes', icon: 'pi-shield', path: '/tresorerie/etat-comptes', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 33,
      tab: { place: 'argent', label: 'État des comptes', order: 3 } },
    { label: 'Prévision', icon: 'pi-chart-line', path: '/tresorerie/prevision', perm: PERM.BANK_READ, color: 'var(--hy-brand)', order: 34,
      tab: { place: 'argent', label: 'Prévision', order: 3.5 } },
    { label: 'Tableau de bord', icon: 'pi-chart-bar', path: '/tableau-de-bord', perm: PERM.BANK_READ, color: 'var(--hy-brand)', order: 11,
      tab: { place: 'accueil', label: 'Tableau de bord', order: 2 } },
    { label: 'Réglages de paiement', icon: 'pi-cog', path: '/tresorerie/reglages-paiement', perm: PERM.ORG_SETTINGS, color: '#0f766e', order: 131,
      tab: { place: 'reglages', label: 'Paiements', order: 4 } },
  ]
};

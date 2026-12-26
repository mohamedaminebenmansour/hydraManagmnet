import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Trésorerie » module. The route guard uses the same permission. */
export const CASH_MANIFEST: ModuleManifest = {
  code: 'cash',
  label: 'Trésorerie',
  menu: [
    { label: 'Trésorerie', icon: 'pi-wallet', path: '/tresorerie', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 30,
      tab: { place: 'argent', group: 'Chaque jour', label: 'Vue d\'ensemble', order: 15 } },
    { label: 'Espace Finance', icon: 'pi-briefcase', path: '/tresorerie/finance', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 50,
      tab: { place: 'argent', group: 'Décider', label: 'Espace Finance', order: 13 } },
    { label: 'À payer', icon: 'pi-money-bill', path: '/tresorerie/a-payer', perm: PERM.CASH_SUBMIT, color: 'var(--hy-wait)', order: 52,
      tab: { place: 'argent', group: 'Chaque jour', label: 'À payer', order: 1, also: ['/tresorerie/a-payer/sans-facture', '/tresorerie/a-payer/on-nous-doit'] } },
    { label: 'Bons pour paiement', icon: 'pi-receipt', path: '/tresorerie/bons', perm: PERM.CASH_READ, color: 'var(--hy-brand-strong)', order: 53,
      tab: { place: 'argent', group: 'Chaque jour', label: 'Bons pour paiement', order: 10 } },
    { label: 'Comptages de caisse', icon: 'pi-calculator', path: '/tresorerie/comptages', perm: PERM.CASH_READ, color: 'var(--hy-info)', order: 54,
      tab: { place: 'argent', group: 'Contrôler', label: 'Comptages de caisse', order: 11 } },
    { label: 'Relevés de caisse', icon: 'pi-list-check', path: '/tresorerie/releves', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 54.5,
      tab: { place: 'argent', group: 'Chaque jour', label: 'Relevés de caisse', order: 11.5 } },
    { label: 'Avances ouvertes', icon: 'pi-user-minus', path: '/tresorerie/avances', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 54.6,
      tab: { place: 'argent', group: 'Chaque jour', label: 'Avances ouvertes', order: 11.6 } },
    { label: 'À expliquer (banque)', icon: 'pi-question-circle', path: '/tresorerie/a-expliquer', perm: PERM.BANK_RECONCILE, color: 'var(--hy-brand)', order: 55,
      tab: { place: 'argent', group: 'Chaque jour', label: 'Banque', order: 5, also: ['/tresorerie/non-vues'] } },
    { label: 'Caisses et comptes', icon: 'pi-wallet', path: '/tresorerie/caisses', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 31,
      tab: { place: 'argent', group: 'Chaque jour', label: 'Caisses', order: 4, also: ['/tresorerie/demandes'] } },
    { label: 'Écarts de caisse', icon: 'pi-exclamation-triangle', path: '/tresorerie/ecarts', perm: PERM.CASH_READ, color: 'var(--hy-info)', order: 56,
      tab: { place: 'argent', group: 'Contrôler', label: 'Écarts de caisse', order: 12 } },
    { label: 'Sous-traitants et fournisseurs', icon: 'pi-users', path: '/tresorerie/parties', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 57,
      tab: { place: 'argent', group: 'Décider', label: 'Tiers', order: 14 } },
    { label: 'Où va l\'argent', icon: 'pi-sitemap', path: '/tresorerie/ou-va-argent', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 32,
      tab: { place: 'argent', group: 'Décider', label: 'Où va l\'argent', order: 2 } },
    { label: 'État des comptes', icon: 'pi-shield', path: '/tresorerie/etat-comptes', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 33,
      tab: { place: 'argent', group: 'Contrôler', label: 'État des comptes', order: 3, also: ['/soldes-de-depart'] } },
    { label: 'Prévision', icon: 'pi-chart-line', path: '/tresorerie/prevision', perm: PERM.BANK_READ, color: 'var(--hy-brand)', order: 34,
      tab: { place: 'argent', group: 'Décider', label: 'Prévision', order: 3.5 } },
    { label: 'Retenues à la source', icon: 'pi-percentage', path: '/tresorerie/retenues', perm: PERM.BANK_READ, color: 'var(--hy-brand)', order: 58,
      tab: { place: 'argent', group: 'Contrôler', label: 'Retenues à la source', order: 13 } },
    { label: 'Tableau de bord', icon: 'pi-chart-bar', path: '/tableau-de-bord', perm: PERM.BANK_READ, color: 'var(--hy-brand)', order: 11,
      tab: { place: 'accueil', label: 'Tableau de bord', order: 2 } },
    { label: 'Réglages de paiement', icon: 'pi-cog', path: '/tresorerie/reglages-paiement', perm: PERM.ORG_SETTINGS, color: 'var(--hy-brand-strong)', order: 131,
      tab: { place: 'reglages', label: 'Paiements', order: 4 } },
  ]
};

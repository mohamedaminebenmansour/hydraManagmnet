import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Trésorerie » module. The route guard uses the same permission. */
export const CASH_MANIFEST: ModuleManifest = {
  code: 'cash',
  label: 'Trésorerie',
  menu: [
    { label: 'Trésorerie', icon: 'pi-wallet', path: '/tresorerie', perm: PERM.CASH_READ, color: '#0d9488', order: 30 },
    { label: 'Espace Finance', icon: 'pi-briefcase', path: '/tresorerie/finance', perm: PERM.CASH_READ, color: '#0891b2', order: 50 },
    { label: 'À payer', icon: 'pi-money-bill', path: '/tresorerie/a-payer', perm: PERM.CASH_SUBMIT, color: '#b45309', order: 52 },
    { label: 'Bons pour paiement', icon: 'pi-receipt', path: '/tresorerie/bons', perm: PERM.CASH_READ, color: '#0f766e', order: 53 },
    { label: 'Comptages de caisse', icon: 'pi-calculator', path: '/tresorerie/comptages', perm: PERM.CASH_READ, color: '#7c3aed', order: 54 },
    { label: 'À expliquer (banque)', icon: 'pi-question-circle', path: '/tresorerie/a-expliquer', perm: PERM.BANK_RECONCILE, color: '#1d4ed8', order: 55 },
  ]
};

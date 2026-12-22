import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** T38 (D174): « Deux preuves », a tab of the money. The route guard uses the same permission. */
export const CHECK_MANIFEST: ModuleManifest = {
  code: 'check',
  label: 'Deux preuves',
  menu: [
    { label: 'Deux preuves', icon: 'pi-clone', path: '/deux-preuves', perm: PERM.CASH_READ, color: 'var(--hy-brand)', order: 33.5,
      tab: { place: 'argent', group: 'Contrôler', label: 'Deux preuves', order: 9.5 } },
  ]
};

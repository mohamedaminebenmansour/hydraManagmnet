import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Signalements » module. The route guard uses the same permission. */
export const TICKETS_MANIFEST: ModuleManifest = {
  code: 'tickets',
  label: 'Signalements',
  menu: [
    { label: 'Signalements', icon: 'pi-flag', path: '/tickets', perm: PERM.TICKET_READ, color: 'var(--hy-wait)', order: 100,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Signalements', order: 3 } },
  ]
};

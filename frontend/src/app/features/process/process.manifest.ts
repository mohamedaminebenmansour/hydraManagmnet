import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Processus » module. The route guard uses the same permission. */
export const PROCESS_MANIFEST: ModuleManifest = {
  code: 'process',
  label: 'Processus',
  menu: [
    { label: 'Mes actions', icon: 'pi-inbox', path: '/mes-actions', perm: '', color: 'var(--hy-wait)', order: 20, badge: 'count',
      tab: { place: 'accueil', label: 'À faire', order: 2 } },
    { label: 'Qui bloque quoi', icon: 'pi-users', path: '/qui-bloque', perm: '', color: 'var(--hy-bad)', order: 25, ownerOnly: true,
      tab: { place: 'accueil', label: 'Qui bloque quoi', order: 3 } },
    { label: 'Processus', icon: 'pi-sitemap', path: '/processus', perm: PERM.PROJECT_READ, color: 'var(--hy-info)', order: 60,
      tab: { place: 'accueil', label: 'Demandes et circuits', order: 4, also: ['/processes'] } },
  ]
};

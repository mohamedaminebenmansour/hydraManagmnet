import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Utilisateurs » module. The route guard uses the same permission. */
export const USERS_MANIFEST: ModuleManifest = {
  code: 'users',
  label: 'Utilisateurs',
  menu: [
    { label: 'Utilisateurs', icon: 'pi-users', path: '/users', perm: PERM.USER_CREATE, color: 'var(--hy-brand)', order: 110,
      tab: { place: 'reglages', label: 'Personnes', order: 2 } },
  ]
};

import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Rôles » module. The route guard uses the same permission. */
export const ROLES_MANIFEST: ModuleManifest = {
  code: 'roles',
  label: 'Rôles',
  menu: [
    { label: 'Rôles', icon: 'pi-id-card', path: '/roles', perm: PERM.ROLE_MANAGE, color: 'var(--hy-brand)', order: 120,
      tab: { place: 'reglages', label: 'Rôles et accès', order: 3 } },
  ]
};

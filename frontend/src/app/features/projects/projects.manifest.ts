import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Chantiers » module. The route guard uses the same permission. */
export const PROJECTS_MANIFEST: ModuleManifest = {
  code: 'projects',
  label: 'Chantiers',
  menu: [
    { label: 'Chantiers', icon: 'pi-briefcase', path: '/projects', perm: PERM.PROJECT_READ, color: 'var(--hy-brand)', order: 70,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Liste', order: 1, also: ['/documents'] } },
  ]
};

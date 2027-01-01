import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Entreprise » module. The route guard uses the same permission. */
export const ENTREPRISE_MANIFEST: ModuleManifest = {
  code: 'entreprise',
  label: 'Entreprise',
  menu: [
    { label: 'Entreprise', icon: 'pi-building', path: '/entreprise', perm: PERM.ORG_SETTINGS, color: 'var(--hy-brand-strong)', order: 130,
      tab: { place: 'reglages', label: 'Entreprise', order: 1, also: ['/entreprise/modules'] } },
  ]
};

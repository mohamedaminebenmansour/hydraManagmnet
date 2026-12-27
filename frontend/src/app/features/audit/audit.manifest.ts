import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Journal » module. The route guard uses the same permission. */
export const AUDIT_MANIFEST: ModuleManifest = {
  code: 'audit',
  label: 'Journal',
  menu: [
    { label: 'Journal', icon: 'pi-history', path: '/audit', perm: PERM.AUDIT_VIEW, color: 'var(--hy-ink-2)', order: 140,
      tab: { place: 'reglages', label: 'Journal', order: 5, otherwise: 'compte' } },
  ]
};

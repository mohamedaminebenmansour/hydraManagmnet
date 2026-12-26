import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** T157 (docs/modules/platform/mise-en-route.md): « Mise en route », first tab of Réglages. */
export const START_MANIFEST: ModuleManifest = {
  code: 'mise-en-route',
  label: 'Mise en route',
  menu: [
    { label: 'Mise en route', icon: 'pi-flag', path: '/mise-en-route', perm: PERM.ORG_SETTINGS, color: 'var(--hy-brand-strong)', order: 129,
      tab: { place: 'reglages', label: 'Mise en route', order: 0.5 } },
  ]
};

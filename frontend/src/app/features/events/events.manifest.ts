import { ModuleManifest } from '@app/core/modules/menu';

/** F6 (MOD-01): menu entries of the « Journal des événements » module. The route guard uses the same permission. */
export const EVENTS_MANIFEST: ModuleManifest = {
  code: 'events',
  label: 'Journal des événements',
  menu: [
    { label: 'Journal des événements', icon: 'pi-bolt', path: '/evenements', perm: '', color: 'var(--hy-ink-2)', order: 150, ownerOnly: true,
      tab: { place: 'reglages', label: 'Journal des événements', order: 6 } },
  ]
};

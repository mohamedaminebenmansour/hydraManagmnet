import { ModuleManifest } from '@app/core/modules/menu';

/** F6 (MOD-01): menu entries of the « Accueil » module. The route guard uses the same permission. */
export const HOME_MANIFEST: ModuleManifest = {
  code: 'home',
  label: 'Accueil',
  menu: [
    { label: 'Accueil', icon: 'pi-home', path: '/', perm: '', color: 'var(--hy-brand)', order: 10,
      tab: { place: 'accueil', label: 'Aujourd\'hui', order: 1 } },
  ]
};

import { ModuleManifest } from '@app/core/modules/menu';

/** T189 (docs/modules/trial/spec.md): « L'essai », for the gérant. « Un souci ? » and « Ma fiche » are in the shell, for everybody. */
export const TRIAL_MANIFEST: ModuleManifest = {
  code: 'essai',
  label: "L'essai",
  menu: [
    { label: "L'essai", icon: 'pi-gauge', path: '/essai', perm: '', color: 'var(--hy-brand)', order: 129.5, ownerOnly: true,
      tab: { place: 'reglages', label: "L'essai", order: 0.7 } },
  ],
};

import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F6 (MOD-01): menu entries of the « Contrôle caisse » module. The route guard uses the same permission. */
export const CONTROLE_MANIFEST: ModuleManifest = {
  code: 'controle',
  label: 'Contrôle caisse',
  menu: [
    { label: 'Contrôle caisse', icon: 'pi-verified', path: '/controle', perm: PERM.CTL_READ, color: 'var(--hy-brand)', order: 40,
      tab: { place: 'argent', group: 'Contrôler', label: 'Contrôle Excel', order: 7, ownTabs: true } },
  ]
};

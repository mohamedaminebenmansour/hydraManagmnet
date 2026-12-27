import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** F8 (D136): « Clôtures » — Direction closes a month, only the gérant re-opens it. */
export const PERIODS_MANIFEST: ModuleManifest = {
  code: 'periods',
  label: 'Clôtures',
  menu: [
    { label: 'Clôtures', icon: 'pi-lock', path: '/clotures', perm: PERM.PERIOD_CLOSE, color: 'var(--hy-ink-2)', order: 135,
      tab: { place: 'argent', group: 'Contrôler', label: 'Fin de mois', order: 6 } },
  ]
};

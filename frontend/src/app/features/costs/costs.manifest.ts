import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** V1.7 (D147): « Coûts par lot » of the chantiers. The route guard uses the same permission. */
export const COSTS_MANIFEST: ModuleManifest = {
  code: 'costs',
  label: 'Coûts',
  menu: [
    { label: 'Coûts par lot', icon: 'pi-chart-bar', path: '/couts', perm: PERM.COST_READ, color: 'var(--hy-bad)', order: 72,
      tab: { place: 'chantiers', group: 'Contrôler', label: 'Coûts', order: 4 } },
  ]
};

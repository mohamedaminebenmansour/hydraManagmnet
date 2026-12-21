import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** T24 (docs/modules/subcontract/spec.md §8): « Sous-traitants », 5th tab of « Achats » (of « Chantiers » for who has no purchase page). */
export const SUBCONTRACT_MANIFEST: ModuleManifest = {
  code: 'subcontract',
  label: 'Sous-traitants',
  menu: [
    { label: 'Sous-traitants', icon: 'pi-users', path: '/sous-traitants', perm: PERM.SUBCONTRACT_READ, color: 'var(--hy-brand)', order: 94,
      group: { label: 'Achats', icon: 'pi-shopping-cart', color: 'var(--hy-brand)' },
      tab: { place: 'achats', label: 'Sous-traitants', order: 5, otherwise: 'chantiers' } },
  ],
};

import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** T27 (D167): « Marchés clients », a tab of the chantiers. The route guard uses the same permission. */
export const MARKET_MANIFEST: ModuleManifest = {
  code: 'market',
  label: 'Marchés clients',
  menu: [
    { label: 'Marchés clients', icon: 'pi-file-check', path: '/marches', perm: PERM.MARKET_READ, color: 'var(--hy-brand)', order: 71,
      tab: { place: 'chantiers', label: 'Marchés clients', order: 5 } },
  ]
};

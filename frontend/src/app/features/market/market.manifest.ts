import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** T27 (D167): « Marchés clients », a tab of the chantiers. The route guard uses the same permission. */
export const MARKET_MANIFEST: ModuleManifest = {
  code: 'market',
  label: 'Marchés clients',
  menu: [
    { label: 'Marchés clients', icon: 'pi-file-check', path: '/marches', perm: PERM.MARKET_READ, color: 'var(--hy-brand)', order: 71,
      tab: { place: 'chantiers', label: 'Marchés clients', order: 5 } },
    { label: 'Arrêts de chantier', icon: 'pi-stop-circle', path: '/arrets', perm: PERM.STOP_DECLARE, color: 'var(--hy-brand)', order: 72,
      tab: { place: 'chantiers', label: 'Arrêts', order: 6 } },
    { label: 'Essais de qualité', icon: 'pi-verified', path: '/essais', perm: PERM.QUALITY_WRITE, color: 'var(--hy-brand)', order: 73,
      tab: { place: 'chantiers', label: 'PV d\'essais', order: 7 } },
    { label: 'Essais du chantier', icon: 'pi-verified', path: '/essais-chantier', perm: PERM.TEST_NOTE, color: 'var(--hy-brand)', order: 73,
      tab: { place: 'chantiers', label: 'Essais du chantier', order: 7 } },
    { label: 'Travaux en plus', icon: 'pi-plus-circle', path: '/travaux-en-plus', perm: PERM.EXTRA_WRITE, color: 'var(--hy-brand)', order: 73,
      tab: { place: 'chantiers', label: 'En plus', order: 7 } },
    { label: 'Argent à réclamer', icon: 'pi-wallet', path: '/a-reclamer', perm: PERM.MARKET_READ, color: 'var(--hy-brand)', order: 74,
      tab: { place: 'chantiers', label: 'À réclamer', order: 8 } },
  ]
};

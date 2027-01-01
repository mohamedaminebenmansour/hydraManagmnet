import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** T27 (D167): « Marchés clients », a tab of the chantiers. The route guard uses the same permission. */
export const MARKET_MANIFEST: ModuleManifest = {
  code: 'market',
  label: 'Marchés clients',
  menu: [
    { label: 'Marchés clients', icon: 'pi-file-check', path: '/marches', perm: PERM.MARKET_READ, color: 'var(--hy-brand)', order: 71,
      tab: { place: 'chantiers', group: 'Client', label: 'Marchés clients', order: 5, also: ['/papiers-du-mois', '/egal'] } },
    { label: 'Arrêts de chantier', icon: 'pi-stop-circle', path: '/arrets', perm: PERM.STOP_DECLARE, color: 'var(--hy-brand)', order: 72,
      tab: { place: 'chantiers', group: 'Contrôler', label: 'Arrêts', order: 4.3 } },
    { label: 'Essais de qualité', icon: 'pi-verified', path: '/essais', perm: PERM.QUALITY_WRITE, color: 'var(--hy-brand)', order: 73,
      tab: { place: 'chantiers', group: 'Contrôler', label: 'PV d\'essais', order: 4.2 } },
    { label: 'Essais du chantier', icon: 'pi-verified', path: '/essais-chantier', perm: PERM.TEST_NOTE, color: 'var(--hy-brand)', order: 73,
      tab: { place: 'chantiers', group: 'Contrôler', label: 'Essais du chantier', order: 4.1 } },
    { label: 'Travaux en plus', icon: 'pi-plus-circle', path: '/travaux-en-plus', perm: PERM.EXTRA_WRITE, color: 'var(--hy-brand)', order: 73,
      tab: { place: 'chantiers', group: 'Client', label: 'Travaux en plus', order: 6 } },
    { label: 'Argent à réclamer', icon: 'pi-wallet', path: '/a-reclamer', perm: PERM.MARKET_READ, color: 'var(--hy-brand)', order: 74,
      tab: { place: 'chantiers', group: 'Client', label: 'À réclamer', order: 8 } },
  ]
};

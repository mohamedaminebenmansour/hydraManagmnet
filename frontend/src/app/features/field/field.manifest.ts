import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** V1.8 (D148): « Saisies de terrain ». Every checker role also has FIELD_CREATE. */
export const FIELD_MANIFEST: ModuleManifest = {
  code: 'field',
  label: 'Terrain',
  menu: [
    { label: 'Saisies de terrain', icon: 'pi-camera', path: '/terrain', perm: PERM.FIELD_CREATE, color: 'var(--hy-wait)', order: 65,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Saisies', order: 2.5, opensOn: { perm: PERM.FIELD_CHECK, params: { status: 'PENDING' } } } },
    { label: 'Fiches du jour', icon: 'pi-calendar', path: '/fiches', perm: PERM.SITE_DAY_READ, color: 'var(--hy-brand)', order: 66,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Fiches du jour', order: 2 } },
    { label: 'Pointage', icon: 'pi-users', path: '/pointage', perm: PERM.SITE_DAY_READ, color: 'var(--hy-brand)', order: 66.5,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Pointage', order: 2.1 } },
    { label: 'Ce soir', icon: 'pi-moon', path: '/ce-soir', perm: PERM.SITE_DAY_READ, color: 'var(--hy-brand)', order: 62.5,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Ce soir', order: 1.2 } },
    { label: 'Avancement', icon: 'pi-map', path: '/avancement', perm: PERM.SITE_DAY_READ, color: 'var(--hy-brand)', order: 62.6,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Avancement', order: 1.3 } },
    { label: 'La semaine', icon: 'pi-list-check', path: '/semaine', perm: PERM.SITE_DAY_READ, color: 'var(--hy-brand)', order: 65.5,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'La semaine', order: 1.9 } },
    { label: 'Réunion', icon: 'pi-users', path: '/reunion', perm: PERM.SITE_DAY_READ, color: 'var(--hy-brand)', order: 65.6,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Réunion', order: 1.95 } },
    { label: 'Heures par métier', icon: 'pi-clock', path: '/heures', perm: PERM.SITE_DAY_READ, color: 'var(--hy-brand)', order: 67,
      tab: { place: 'chantiers', group: 'Contrôler', label: 'Heures par métier', order: 4.05 } },
    { label: 'Engins', icon: 'pi-truck', path: '/engins', perm: PERM.MACHINE_READ, color: 'var(--hy-brand)', order: 68,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Engins', order: 2.7 } },
    { label: 'Demandes', icon: 'pi-inbox', path: '/besoins', perm: PERM.FIELD_CREATE, color: 'var(--hy-brand)', order: 64,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'Demandes', order: 1.5 } },
    { label: 'Messages du chantier', icon: 'pi-microphone', path: '/a-ecouter', perm: PERM.FIELD_CREATE, color: 'var(--hy-brand)', order: 63,
      tab: { place: 'chantiers', group: 'Chaque jour', label: 'À écouter', order: 1.4 } },
    { label: 'Ma caisse', icon: 'pi-wallet', path: '/ma-caisse', perm: PERM.FIELD_CREATE, color: 'var(--hy-brand)', order: 12, boxHolderOnly: true,
      tab: { place: 'accueil', label: 'Ma caisse', order: 1.5 } },
  ]
};

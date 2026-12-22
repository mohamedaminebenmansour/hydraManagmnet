import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** V1.8 (D148): « Saisies de terrain ». Every checker role also has FIELD_CREATE. */
export const FIELD_MANIFEST: ModuleManifest = {
  code: 'field',
  label: 'Terrain',
  menu: [
    { label: 'Saisies de terrain', icon: 'pi-camera', path: '/terrain', perm: PERM.FIELD_CREATE, color: '#ea580c', order: 65,
      tab: { place: 'chantiers', label: 'Saisies de terrain', order: 2, opensOn: { perm: PERM.FIELD_CHECK, params: { status: 'PENDING' } } } },
    { label: 'Ma caisse', icon: 'pi-wallet', path: '/ma-caisse', perm: PERM.FIELD_CREATE, color: 'var(--hy-brand)', order: 12, boxHolderOnly: true,
      tab: { place: 'accueil', label: 'Ma caisse', order: 1.5 } },
  ]
};

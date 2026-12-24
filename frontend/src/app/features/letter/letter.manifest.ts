import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** T95 (D233): « Courriers », a tab of the chantiers. The route guard uses the same permission. */
export const LETTER_MANIFEST: ModuleManifest = {
  code: 'letter',
  label: 'Courriers',
  menu: [
    { label: 'Courriers', icon: 'pi-envelope', path: '/courriers', perm: PERM.LETTER_READ, color: 'var(--hy-brand)', order: 73, tab: { place: 'chantiers', group: 'Client', label: 'Courriers', order: 7 } },
  ]
};

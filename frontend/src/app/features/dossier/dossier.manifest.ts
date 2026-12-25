import { ModuleManifest } from '@app/core/modules/menu';
import { PERM } from '@app/core/permissions';

/** T159 (D292): « À regarder ce mois », a tab of the money for who reads the audit. « Le dossier » has no menu line: each record opens its own. */
export const DOSSIER_MANIFEST: ModuleManifest = {
  code: 'dossier',
  label: 'À regarder ce mois',
  menu: [
    { label: 'À regarder ce mois', icon: 'pi-eye', path: '/a-regarder', perm: PERM.AUDIT_VIEW, color: 'var(--hy-brand)', order: 33.6,
      tab: { place: 'argent', group: 'Contrôler', label: 'À regarder', order: 9.6, otherwise: 'compte' } },
  ]
};

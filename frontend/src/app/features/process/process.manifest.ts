import { ModuleManifest } from '@app/core/modules/menu';

/** F6 (MOD-01): menu entries of the « Processus » module. The route guard uses the same permission. */
export const PROCESS_MANIFEST: ModuleManifest = {
  code: 'process',
  label: 'Processus',
  menu: [
    { label: 'Mes validations', icon: 'pi-check-square', path: '/mes-taches', perm: '', color: '#f59e0b', order: 20, badge: 'count' },
    { label: 'Processus', icon: 'pi-sitemap', path: '/processus', perm: '', color: '#7c3aed', order: 60 },
  ]
};

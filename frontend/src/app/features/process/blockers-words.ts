import { BlockedItem, BlockerGroup } from '@app/core/services/blockers.service';
import { localDay } from '@app/core/models/payable.model';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ACTION_TYPE_LABELS, actionLink, actionQuery } from '@app/core/services/my-actions.service';
import { FilterDef } from '@app/shared/list/filter-bar.component';
import { StatusLook, moneyCell } from '@app/shared/list/grid.component';
import { ICONS } from '@app/shared/ui/icons';

/** T60: the words of « Qui bloque quoi ». Tested in blockers.spec.ts. */
export const BLOCKER_TYPES: Record<string, string> = { ...ACTION_TYPE_LABELS, BOX_LEFT: 'Caisse sans responsable' };

export const BLOCKER_FILTER_KEYS = ['projectId', 'type', 'state'] as const;

export function blockerFilters(projects: { value: string; label: string }[]): FilterDef[] {
  return [
    { key: 'projectId', label: 'Chantier', icon: 'pi-briefcase', kind: 'select', options: projects },
    { key: 'type', label: 'Type', icon: 'pi-tag', kind: 'select',
      options: Object.entries(BLOCKER_TYPES).map(([value, label]) => ({ value, label })) },
    { key: 'state', label: 'État', icon: 'pi-clock', kind: 'select',
      options: [{ value: 'LATE', label: 'En retard' }, { value: 'STUCK', label: 'En retard ou sans personne' }] },
  ];
}

const LOOKS: Record<string, StatusLook> = {
  NOBODY: { label: 'Bloqué', icon: ICONS.refused, color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  LATE: { label: 'En retard', icon: ICONS.late, color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  WAIT: { label: 'En attente', icon: ICONS.waiting, color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
};
export const blockerLook = (s: string): StatusLook => LOOKS[s] ?? LOOKS['WAIT'];

/** « 9 jours »: whole days on the calendar, as on the home page. */
export function days(iso: string | null, today = new Date()): string {
  if (!iso) return '—';
  const at = new Date(iso);
  const midnight = (d: Date) => Date.UTC(d.getFullYear(), d.getMonth(), d.getDate());
  const n = Math.round((midnight(today) - midnight(at)) / 86_400_000);
  return n <= 0 ? 'aujourd\'hui' : n === 1 ? '1 jour' : `${n} jours`;
}

/** An approval that nobody may give opens the team of the chantier, where the gérant adds someone; the rest opens its own page. */
export function blockedLink(i: BlockedItem, nobody: boolean): { link: string[]; params: Record<string, string> } {
  if (nobody && i.instanceId && i.projectId) return { link: ['/projects', i.projectId], params: { onglet: 'equipe' } };
  if (i.subjectType === 'BOX_LEFT') return { link: ['/tresorerie/caisses', i.subjectId], params: {} };
  return { link: actionLink({ ...i, instanceId: i.instanceId ?? '' }), params: actionQuery(i) };
}

export function saveBlockers(file: Blob): void {
  const url = URL.createObjectURL(file);
  triggerBrowserDownload(url, `qui-bloque-quoi-${localDay(new Date())}.xlsx`);
  setTimeout(() => URL.revokeObjectURL(url), 10_000);
}

/** Lines of the message before « et n autres »: it must stay readable on a phone. */
const FIRST = 8;

/** A polite text to paste in WhatsApp. HYDRA sends nothing. */
export function reminder(g: BlockerGroup, items: BlockedItem[], today = new Date()): string {
  const lines = items.slice(0, FIRST).map(i => {
    const amount = i.subjectAmount == null ? '' : `, ${moneyCell(Math.abs(i.subjectAmount))} TND`;
    const since = i.startedAt ? days(i.startedAt, today) : '';
    return `- ${BLOCKER_TYPES[i.subjectType] ?? i.stepName} : ${i.subjectLabel ?? i.stepName} (${i.projectName})${amount}`
      + (since && !since.startsWith('auj') ? `, depuis ${since}` : '');
  });
  const more = g.count - lines.length;
  return [
    g.kind === 'SHARED' ? 'Bonjour à tous,' : `Bonjour ${g.name},`,
    g.count > 1 ? `${g.count} éléments vous attendent dans HYDRA :` : 'Un élément vous attend dans HYDRA :',
    ...lines,
    ...(more > 0 ? [`- et ${more} ${more > 1 ? 'autres' : 'autre'}`] : []),
    'S\'il manque un papier ou une information, dites-le-moi. Merci.',
  ].join('\n');
}

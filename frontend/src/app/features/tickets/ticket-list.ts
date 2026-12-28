import { Params } from '@angular/router';
import { Ticket, TicketCatalogType, TicketSearchParams, TicketSummary } from '@app/core/models/ticket.model';
import { Project } from '@app/core/models/project.model';
import { FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery } from '@app/shared/list/list-query';
import { statusTone, statusVisual } from './signalement-visual';

/** T203: the list « Signalements » in words. `state`: whose turn it is, as buttons. The rest is in the panel « Filtres ». */
export const KEYS = ['state', 'type', 'projectId', 'step'];

const STATES = [{ value: 'mine', label: 'À moi' }, { value: 'overdue', label: 'En retard' }, { value: 'free', label: 'Sans responsable' }, { value: 'verify', label: 'À vérifier' }];
const STEPS = [{ value: 'OPEN', label: 'Ouvert' }, { value: 'IN_PROGRESS', label: 'En cours' }, { value: 'RESOLVED', label: 'Résolu, à vérifier' }, { value: 'CLOSED', label: 'Clos' }, { value: 'CANCELLED', label: 'Annulé' }];

export const COLUMNS: GridColumn[] = [
  { key: 'title', label: 'Signalement', sub: 'kind', card: 'title' },
  { key: 'status', label: 'État', kind: 'status' },
  { key: 'due', label: 'Échéance', sub: 'late', card: 'date' },
  { key: 'place', label: 'Chantier', sub: 'spot', card: 'place' },
  { key: 'person', label: 'Responsable', card: 'amount' },
];

export function filtersOf(catalog: TicketCatalogType[], projects: Project[]): FilterDef[] {
  return [
    { key: 'state', label: 'À qui', icon: 'pi-user', kind: 'select', options: STATES },
    { key: 'type', label: 'Sorte', icon: 'pi-flag', kind: 'select', options: catalog.map(t => ({ value: t.code, label: t.label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: projects.map(p => ({ value: p.id, label: p.name })) },
    { key: 'step', label: 'État', icon: 'pi-check', kind: 'select', options: STEPS },
  ];
}

/** The number of each button, from the same words of the server as its list. */
export const countsOf = (s: TicketSummary | null): Record<string, Record<string, number>> =>
  (s ? { state: { mine: s.mine, overdue: s.overdue, free: s.free, verify: s.toVerify } } : {});

/** « À moi » and « Sans responsable » mean what still waits. A state of the panel is one more condition, and wins over them. */
export function searchOf(q: ListQuery): TicketSearchParams {
  const one = (k: string) => q.f[k]?.[0], state = one('state');
  const word: Record<string, string | undefined> = { mine: 'ACTIVE', free: 'FREE', verify: 'VERIFY' };
  return { projectId: one('projectId'), type: one('type'), status: one('step') ?? (state ? word[state] : undefined), mine: state === 'mine', overdue: state === 'overdue', q: q.q.trim() || undefined, page: q.page, size: q.size };
}

/** Links written before T203 say `?tab=`: they open the same list. */
export function readTab(p: Params): Params {
  const tab = p['tab'] as string | undefined;
  return tab && !p['state'] && tab !== 'all' ? { ...p, state: tab } : p;
}

const day = (iso: string | null) => (iso ? iso.slice(0, 10).split('-').reverse().join('/') : '');

export function rowOf(t: Ticket): Record<string, unknown> {
  const site = t.projectName || 'Bureau', spot = t.ouvrageName || t.locationText || '';
  return {
    id: t.id, status: t.status, title: t.title + (t.isPrivate ? ' (privée)' : ''), kind: [t.typeLabel, t.categoryLabel].filter(Boolean).join(' · '), due: day(t.dueAt), late: t.overdue ? 'En retard' : '',
    place: site, spot, person: t.assignedToName || (t.responsiblePartyName ? `${t.responsiblePartyName} (externe)` : 'Personne'),
  };
}

const COLOUR = { ok: 'ok', wait: 'wait', bad: 'bad', info: 'info', off: 'off' } as const;
export function look(status: string): StatusLook {
  const v = statusVisual(status), tone = statusTone(status);
  return tone === 'off' ? { label: v.label, icon: v.icon, color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' }
    : { label: v.label, icon: v.icon, color: `var(--hy-${COLOUR[tone]})`, soft: `var(--hy-${COLOUR[tone]}-soft)` };
}

import { TreeRow } from '@app/shared/list/tree-grid.component';
import { StatusLook } from '@app/shared/list/grid.component';
import { Tone } from '@app/shared/ui/status.component';
import { FlowLine, FlowNode, Proof, Step, Todo } from './flow.api';

/** Pure functions of « Où va l'argent » (T28): tested in flow.spec.ts. */

/** What is loaded under an open node. total: how many exist, so « Voir plus » knows when to stop. */
export interface Below { nodes: FlowNode[]; lines: FlowLine[]; total: number; busy: boolean; failed: boolean }
export const NOTHING: Below = { nodes: [], lines: [], total: 0, busy: true, failed: false };

const pct = (part: number, whole: number): number | null => whole > 0 && part >= 0 ? Math.min(100, part * 100 / whole) : null;

export const day = (iso: string | null): string => iso ? iso.slice(0, 10).split('-').reverse().join('/') : '';

/** The visible rows: the roots, then what is under each open node. */
export function rowsOf(roots: FlowNode[], below: ReadonlyMap<string, Below>, open: ReadonlySet<string>): TreeRow[] {
  const rows: TreeRow[] = [];
  const add = (n: FlowNode, level: number, parent: number | null): void => {
    const isOpen = open.has(n.key);
    const under = below.get(n.key);
    rows.push({ key: n.key, level, kind: 'node', label: n.label, amount: n.amount, share: parent == null ? null : pct(n.amount, parent), proven: pct(n.proven, n.amount),
      count: n.operations, todo: n.todo, open: isOpen, busy: isOpen && !n.children.length && (!under || under.busy && !under.nodes.length && !under.lines.length) });
    if (!isOpen) return;
    if (n.children.length) { n.children.forEach(c => add(c, level + 1, n.amount)); return; }
    if (!under) return;
    under.nodes.forEach(c => add(c, level + 1, n.amount));
    under.lines.forEach((l, i) => rows.push(lineRow(l, `${n.key}#${i}`, level + 1)));
    const shown = under.nodes.length + under.lines.length;
    if (under.failed) rows.push({ key: `${n.key}!`, level: level + 1, kind: 'failed', label: 'Impossible de charger. Réessayer' });
    else if (shown && shown < under.total) rows.push({ key: `${n.key}+`, level: level + 1, kind: 'more', label: `Voir plus (${under.total - shown} restants)`, busy: under.busy });
  };
  roots.forEach(r => add(r, 1, null));
  return rows;
}

function lineRow(l: FlowLine, key: string, level: number): TreeRow {
  return { key, level, kind: 'line', label: l.label || l.partyName || l.number || 'Opération', sub: [day(l.date), l.number, accountText(l)].filter(Boolean).join(' · '),
    amount: l.amount, todo: l.todo.length, look: PROOFS[l.proof] };
}

export const accountText = (l: FlowLine): string =>
  l.branch === 'TRANSFER' ? `${l.fromName ?? '—'} → ${l.toName ?? '—'}` : (l.branch === 'IN' ? l.toName : l.fromName) ?? '';

const PROOFS: Record<Proof, { label: string; tone: Tone }> = {
  BANK: { label: 'Vu en banque', tone: 'ok' }, PAPER: { label: 'Pièce ou reçu', tone: 'ok' }, ROAD: { label: 'En route', tone: 'wait' },
  CANCELLED: { label: 'Contre-passé', tone: 'off' }, NONE: { label: 'Sans preuve', tone: 'wait' },
};
const ICON: Record<string, string> = { ok: 'pi-check-circle', wait: 'pi-clock', off: 'pi-history' };

/** The same words in the grid « Comme Excel ». */
export function proofLook(code: string): StatusLook {
  const p = PROOFS[code as Proof] ?? PROOFS.NONE;
  return { label: p.label, icon: ICON[p.tone], color: p.tone === 'off' ? 'var(--hy-ink-2)' : `var(--hy-${p.tone})`, soft: p.tone === 'off' ? 'var(--hy-ground)' : `var(--hy-${p.tone}-soft)` };
}

const TODO: Record<Todo, string> = { PROOF: 'la preuve', NATURE: 'la nature', PARTY: 'le tiers', PROJECT: 'le chantier' };
/** « Il manque la preuve et la nature. » */
export function todoText(todo: Todo[]): string {
  const words = todo.map(t => TODO[t]);
  return words.length ? `Il manque ${words.length > 1 ? words.slice(0, -1).join(', ') + ' et ' + words.at(-1) : words[0]}.` : '';
}

/** The words of one step of « Suivre ce paiement ». */
export function stepWords(s: Step, branch: FlowLine['branch']): { what: string; state: { label: string; tone: Tone } | null } {
  const on = s.date ? ` le ${day(s.date)}` : '';
  const gives = (s.amount ?? 0) < 0;
  const ok = (label: string) => ({ label, tone: 'ok' as Tone });
  const wait = (label: string) => ({ label, tone: 'wait' as Tone });
  switch (s.kind) {
    case 'ORDER': return { what: 'Commande', state: null };
    case 'INVOICE': return { what: 'Facture', state: null };
    case 'VOUCHER': return { what: 'Bon pour paiement', state: s.state === 'OK' ? ok('Signé') : s.state === 'NONE' ? wait('Signature à joindre') : null };
    case 'BANK': return { what: gives ? 'Sort de la banque' : 'Arrive à la banque', state: s.state === 'OK' ? ok(`Vu en banque${on}`) : s.state === 'WAIT' ? wait('Pas encore vu en banque') : null };
    case 'BOX': return { what: gives ? 'Sort de la caisse' : 'Arrive dans la caisse', state: s.state === 'OK' ? ok('Réception confirmée') : s.state === 'WAIT' ? wait('Pas encore reçu') : null };
    case 'REVERSAL': return { what: 'Contre-passation liée', state: null };
    default: return { what: branch === 'IN' ? 'Payé par' : 'Payé à', state: s.state === 'OK' ? ok('Pièce jointe') : s.state === 'NONE' ? wait('Sans pièce') : null };
  }
}

export type Period = 'MONTH' | 'LAST_MONTH' | 'YEAR' | 'LAST_YEAR' | 'ALL' | 'DATES';
export const PERIODS: { value: Period; label: string }[] = [
  { value: 'MONTH', label: 'Ce mois' }, { value: 'LAST_MONTH', label: 'Mois dernier' }, { value: 'YEAR', label: 'Cette année' },
  { value: 'LAST_YEAR', label: 'Année dernière' }, { value: 'ALL', label: 'Depuis le début' }, { value: 'DATES', label: 'Dates au choix' },
];

const iso = (y: number, m: number, d: number): string => new Date(Date.UTC(y, m, d)).toISOString().slice(0, 10);

/** A period → its first and last day. Nothing chosen = this year. */
export function range(period: string | undefined, from: string | undefined, to: string | undefined, now = new Date()): { from?: string; to?: string } {
  const y = now.getFullYear(), m = now.getMonth();
  switch (period) {
    case 'MONTH': return { from: iso(y, m, 1), to: iso(y, m + 1, 0) };
    case 'LAST_MONTH': return { from: iso(y, m - 1, 1), to: iso(y, m, 0) };
    case 'LAST_YEAR': return { from: iso(y - 1, 0, 1), to: iso(y - 1, 11, 31) };
    case 'ALL': return {};
    case 'DATES': return { ...(from ? { from } : {}), ...(to ? { to } : {}) };
    default: return { from: iso(y, 0, 1), to: iso(y, 11, 31) };
  }
}

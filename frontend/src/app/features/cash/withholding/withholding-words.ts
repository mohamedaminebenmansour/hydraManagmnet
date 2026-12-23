import { StatusLook } from '@app/shared/list/grid.component';
import { ListQuery } from '@app/shared/list/list-query';
import { ICONS } from '@app/shared/ui/icons';
import { ClientState, WithheldLine, WrongPaper } from './withholding.api';

const MONTHS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];
/** « 2026-12 » → « décembre 2026 ». */
export const monthText = (m: string): string => `${MONTHS[Number(m.slice(5, 7)) - 1]} ${m.slice(0, 4)}`;
export const dayText = (iso: string | null): string => (iso ? iso.slice(0, 10).split('-').reverse().join('/') : '');

export type GivenState = 'TO_GIVE' | 'LATE' | 'DONE' | 'WAITING' | 'WRONG';
/** What one certificate covers: the payments of one supplier in one month (RS11). */
export interface GivenGroup {
  key: string; partyId: string; party: string; taxId: string | null; month: string; payments: number; base: number; amount: number; state: GivenState;
  certificateId: string | null; certificate: string; certificateOn: string | null; by: string; lines: WithheldLine[];
  /** On the paper, when it differs from the payments. */
  written?: number;
}

const add = (a: number, b: number) => Math.round((a + b) * 1000) / 1000;

export function givenGroups(lines: WithheldLine[], wrong: WrongPaper[] = []): GivenGroup[] {
  const groups = new Map<string, GivenGroup>();
  for (const l of lines.filter(x => x.amount > 0)) {
    const state: GivenState = wrong.some(w => w.id === l.certificateId) ? 'WRONG' : l.state === 'IN_PROGRESS' ? 'WAITING' : l.certificateId ? 'DONE' : l.late ? 'LATE' : 'TO_GIVE';
    const month = l.date.slice(0, 7), key = [l.partyId, month, l.certificateId ?? state].join('|');
    const g = groups.get(key) ?? { key, partyId: l.partyId, party: l.party, taxId: l.taxId, month, payments: 0, base: 0, amount: 0, state, certificateId: l.certificateId,
      certificate: l.certificate ?? '', certificateOn: l.certificateOn, by: l.certificateBy, lines: [] };
    groups.set(key, { ...g, payments: g.payments + 1, base: add(g.base, l.base), amount: add(g.amount, l.amount), lines: [...g.lines, l] });
  }
  const all = [...groups.values()];
  // A certificate whose payments are all cancelled has no line left: it is shown all the same.
  const papers = wrong.map((w): GivenGroup => {
    const g = all.find(x => x.certificateId === w.id);
    return { ...(g ?? { key: w.id, partyId: w.partyId, party: w.party, taxId: w.taxId, month: w.month, payments: 0, base: 0, amount: 0, certificateId: w.id, certificate: w.number, certificateOn: w.issuedOn, by: '', lines: [] }),
      state: 'WRONG', written: w.written };
  });
  return [...papers, ...all.filter(g => g.state !== 'WRONG')];
}

const look = (label: string, icon: keyof typeof ICONS, tone: string): StatusLook => ({ label, icon: ICONS[icon], color: `var(--hy-${tone})`, soft: `var(--hy-${tone}-soft)` });
const GIVEN: Record<GivenState, StatusLook> = {
  TO_GIVE: look('À faire', 'waiting', 'wait'), LATE: look('En retard', 'late', 'bad'), DONE: look('Faite', 'ok', 'ok'), WRONG: look('À refaire', 'late', 'bad'), WAITING: look('Paiement en validation', 'info', 'info'),
};
const CLIENT: Record<ClientState, StatusLook> = {
  NOT_PAID: look('Pas encore payé', 'info', 'info'), TO_CLAIM: look('À réclamer', 'late', 'wait'), GAP: look('Montant différent', 'late', 'bad'), RECEIVED: look('Reçue', 'ok', 'ok'),
};
export const givenLook = (code: string): StatusLook => GIVEN[code as GivenState];
export const clientLook = (code: string): StatusLook => CLIENT[code as ClientState];

const plain = (s: string) => s.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();

/** The lists are short (a few hundred a year) and arrive whole: filtered and cut in pages here, the export repeats the filters on the server. */
export function pageOf<T>(all: T[], q: ListQuery, words: (x: T) => string, value: (x: T, key: string) => string): { found: T[]; page: T[] } {
  const text = plain(q.q.trim());
  const found = all.filter(x => plain(words(x)).includes(text) && Object.entries(q.f).every(([k, v]) => !v.length || v.includes(value(x, k))));
  return { found, page: found.slice(q.page * q.size, (q.page + 1) * q.size) };
}
export const total = <T>(rows: T[], of: (x: T) => number): number => rows.reduce((s, x) => add(s, of(x)), 0);

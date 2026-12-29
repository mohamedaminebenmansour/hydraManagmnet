import { StretchBody } from '@app/shared/forms/stretch-words';
import { Crew, DayKind, DayLine, DaySheet, IDLES, Idle, NewDay } from './site-day.api';

/** One row being typed. fuel: litres of today. team: the subcontract, '' = ours, LENT + the subcontract = ours, working for him. article: '' = the article of the day. more: the person asked to say a stop or another article. */
export interface DraftRow { name: string; quantity: string; hours: string; idle: Idle | ''; article: string; fuel?: string; team?: string; more?: boolean }
/** T168: « à nous, pour lui » in the one choice of a line. */
export const LENT = 'LENT:';
/** where: T360, undefined while it is being written. */
export interface DraftWork { id: string; article: string; quantity: string; where?: StretchBody | null }

const NUM = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 3 });

export function qty(v: number | null | undefined): string { return v == null ? '—' : NUM.format(v); }

/** « 7,5 » → 7.5; empty → null; not a number → NaN. */
export function num(text: string): number | null {
  const t = text.trim().replace(/\s/g, '').replace(',', '.');
  return !t ? null : /^\d+(\.\d+)?$/.test(t) ? Number(t) : NaN;
}

export function newRow(): DraftRow { return { name: '', quantity: '1', hours: '8', idle: '', article: '', fuel: '', team: '' }; }

/** FJ3: the people and the machines of another day, never its quantities nor its photos. An article no longer offered goes back to the article of the day. */
export function rowsOf(sheet: DaySheet, kind: DayKind, main: string, offered: ReadonlySet<string>, teams: ReadonlySet<string> = new Set()): DraftRow[] {
  return sheet.lines.filter(l => l.kind === kind && !l.named).map(l => ({ name: l.name, quantity: qty(l.quantity), hours: qty(l.hours), idle: l.idleReason ?? '',
    article: l.articleId && l.articleId !== main && offered.has(l.articleId) ? l.articleId : l.articleId ? '' : main ? 'NONE' : '',
    fuel: l.fuel == null ? '' : qty(l.fuel), team: l.contractId && teams.has(l.contractId) ? l.contractId : l.lentId && teams.has(l.lentId) ? LENT + l.lentId : '' }));
}

/** T162: the team fills the sheet; the person changes only who is missing or extra today. */
export function crewRows(crew: Crew): DraftRow[] { return crew.trades.map(t => ({ ...newRow(), name: t.name, quantity: qty(t.quantity) })); }

/** The article most hours went to: it is proposed as the article of the day. */
export function mainArticle(sheet: DaySheet | null, offered: ReadonlySet<string>): string {
  const hours = new Map<string, number>();
  for (const l of sheet?.lines ?? []) if (l.articleId && offered.has(l.articleId)) hours.set(l.articleId, (hours.get(l.articleId) ?? 0) + l.quantity * l.hours);
  return [...hours].sort((a, b) => b[1] - a[1])[0]?.[0] ?? '';
}

/** What is wrong with the first bad row, in one sentence; '' when all is well. An empty row is left out. */
export function rowsProblem(rows: readonly DraftRow[], machine: boolean): string {
  for (const r of rows) {
    if (!r.name.trim()) { if (rows.length > 1 && r.quantity === '1' && r.hours === '8') continue; return machine ? 'Écrivez le nom de l\'engin, ou retirez la ligne.' : 'Écrivez le métier, ou retirez la ligne.'; }
    const q = num(r.quantity), h = num(r.hours);
    if (q == null || Number.isNaN(q) || q <= 0 || q > 500) return `« ${r.name} » : indiquez combien (1 à 500).`;
    if (h == null || Number.isNaN(h) || h > 24) return `« ${r.name} » : indiquez les heures (0 à 24).`;
    if (h === 0 && !r.idle) return `« ${r.name} » n'a pas travaillé : choisissez pourquoi.`;
    const l = num(r.fuel ?? '');
    if (l != null && (Number.isNaN(l) || l <= 0 || l > 5000)) return `« ${r.name} » : indiquez les litres de gasoil (5 000 au plus), ou laissez vide.`;
  }
  return '';
}

export function linesOf(rows: readonly DraftRow[], kind: DayKind, main: string): NewDay['lines'] {
  return rows.filter(r => r.name.trim()).map(r => ({ kind, name: r.name.trim(), quantity: num(r.quantity)!, hours: num(r.hours)!, idleReason: r.idle || null,
    articleId: r.article === 'NONE' ? null : r.article || main || null,
    fuel: kind === 'MACHINE' ? num(r.fuel ?? '') : null, ...whose(r.team ?? '') }));
}

function whose(team: string): { contractId: string | null; lentTo: string | null } {
  return team.startsWith(LENT) ? { contractId: null, lentTo: team.slice(LENT.length) } : { contractId: team || null, lentTo: null };
}

/** A loan is money: it is said again each day, never copied from another one (FJ17). */
export function notLent(rows: readonly DraftRow[]): DraftRow[] { return rows.map(r => r.team?.startsWith(LENT) ? { ...r, team: '' } : r); }

/** T364: what the last sheet has and this one does not: never typed twice. With a team of the company, its own trades are already there: only the people of a subcontractor and the machines are missing. */
export function missingRows(now: readonly DraftRow[], last: readonly DraftRow[], onlyTeams = false): DraftRow[] {
  const key = (r: DraftRow) => r.name.trim().toLowerCase() + '|' + (r.team ?? ''), here = new Set(now.map(key));
  return last.filter(r => !here.has(key(r)) && (!onlyTeams || !!r.team));
}

export function hoursOf(rows: readonly DraftRow[]): number {
  return rows.reduce((sum, r) => sum + (num(r.quantity) || 0) * (num(r.hours) || 0), 0);
}

/** « Reprendre »: the ground and the depth of yesterday are usually those of today; its weather is not. */
export function copiedConditions(sheet: DaySheet, offered: ReadonlySet<string>): string[] {
  return (sheet.conditions ?? []).filter(c => c.family !== 'WEATHER' && offered.has(c.id)).map(c => c.id);
}

export function idleText(i: Idle | null): string { return IDLES.find(x => x.value === i)?.label ?? ''; }

/** « 4 Maçon × 8 h · Pose PEHD ». */
export function lineText(l: DayLine): string { return `${qty(l.quantity)} × ${qty(l.hours)} h = ${qty(l.quantity * l.hours)} h`; }

export function addDays(iso: string, n: number): string {
  const d = new Date(iso + 'T12:00:00Z');
  d.setUTCDate(d.getUTCDate() + n);
  return d.toISOString().slice(0, 10);
}

/** « mercredi 23 décembre 2026 ». */
export function longDay(iso: string): string {
  return new Intl.DateTimeFormat('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric', timeZone: 'UTC' }).format(new Date(iso + 'T12:00:00Z'));
}

export function todayInTunis(): string { return new Intl.DateTimeFormat('fr-CA', { timeZone: 'Africa/Tunis' }).format(new Date()); }

import { StatusLook } from '@app/shared/list/grid.component';
import { ICONS } from '@app/shared/ui/icons';
import { moneyText } from '@app/shared/ui/money.component';
import { ForecastLine, ForecastLow, ForecastPlan, LowState, Move, Source } from './forecast.api';

/** T31: the words of « Prévision ». Pure; tested in forecast.spec.ts. */
export const SOURCES: Record<Source, string> = {
  FACTURE: 'Facture', SUBCONTRACT: "Travail d'un sous-traitant", ORDER: 'Commande sans facture', CIRCUIT: 'Paiement en circuit', DATED: 'Déjà saisi, daté plus tard', CLIENT: 'Décompte client', GUARANTEE: 'Retenue ou caution', TAX: 'Impôts et CNSS', TYPED: 'Prévu à la main',
};

/** Short names that stay distinct (juin ≠ juil.). */
export const SHORT_MONTHS = ['janv.', 'févr.', 'mars', 'avr.', 'mai', 'juin', 'juil.', 'août', 'sept.', 'oct.', 'nov.', 'déc.'];

export const MONTHS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];

/** 2026-01-05 → 05/01 (short) or 05/01/2026. */
export const day = (iso: string, short = false) => { const [y, m, d] = iso.split('-'); return short ? `${d}/${m}` : `${d}/${m}/${y}`; };

export const weekText = (from: string, to: string) => `du ${day(from, true)} au ${day(to, true)}`;

/** PV7: icon and word always beside the colour. */
export const LOW_LOOK: Record<LowState, StatusLook> = {
  BELOW: { label: 'Sous le minimum', icon: ICONS.late, color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  NEAR: { label: 'Proche du minimum', icon: ICONS.waiting, color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  OK: { label: 'Au-dessus du minimum', icon: ICONS.ok, color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
};

const ZERO: Record<LowState, string> = { BELOW: 'Sous zéro', NEAR: 'Proche de zéro', OK: 'Au-dessus de zéro' };

/** Without any minimum the point bas is compared with zero, and the word says so (never « minimum » when there is none). */
export function lowLook(state: LowState, minimum: number): StatusLook {
  return minimum ? LOW_LOOK[state] : { ...LOW_LOOK[state], label: ZERO[state] };
}

export function lowNote(l: ForecastLow): string {
  const min = l.minimum ? `minimum des comptes ${moneyText(l.minimum)} TND` : 'aucun minimum fixé';
  return `Semaine du ${day(l.from, true)} · ${min}`;
}

/** T149: the same total as « À payer », and what of it these weeks do not show. */
export function toPayText(p: ForecastPlan): string {
  if (!p.toPay) return '';
  return `À payer en tout : ${moneyText(p.toPay)} TND` + (p.toPayLater ? `, dont ${moneyText(p.toPayLater)} TND après ces 13 semaines` : '') + '.';
}

/** The note of a line (PV3, PV4, PV5), the same words as the Excel file. */
export function lineNote(l: ForecastLine): string {
  const n: string[] = [];
  if (l.late) n.push(l.source === 'TYPED' ? 'date passée : à mettre à jour' : l.source === 'CIRCUIT' ? 'en attente du visa' : 'en retard');
  if (l.assumed) n.push('échéance supposée');
  if (l.noAmount) n.push('montant à saisir');
  if (l.rule) n.push(l.rule);
  if (l.movedFrom) n.push(`essai : date réelle ${day(l.movedFrom)}`);
  return n.join(', ');
}

/** Where a line opens; null for a tax date (the calendar opens from its button). A typed line opens its form on the page. */
export function lineLink(l: ForecastLine): { link: string; params?: Record<string, string> } | null {
  if (!l.refId) return null;
  if (l.source === 'FACTURE') return { link: '/stock/factures/' + l.refId };
  if (l.source === 'ORDER') return { link: '/stock/commandes/' + l.refId };
  if (l.source === 'SUBCONTRACT') return { link: '/sous-traitants/' + l.refId };
  if (l.source === 'CLIENT' || l.source === 'GUARANTEE') return { link: '/marches/' + l.refId };
  if (l.source === 'CIRCUIT' || l.source === 'DATED') return { link: '/tresorerie/operations/' + l.refId };
  return null;
}

/** « tous les mois », « janvier, avril, juillet, octobre ». */
export function monthsText(months: number[]): string {
  return months.length === 12 ? 'tous les mois' : months.map(m => MONTHS[m - 1]).join(', ');
}

/** PV7 applied to each week, so the table shows where it gets close; null without a start. */
export function weekState(end: number | null, low: ForecastLow | null): LowState | null {
  if (end == null || !low) return null;
  const above = end - low.minimum;
  return above < 0 ? 'BELOW' : above < low.weekOut ? 'NEAR' : 'OK';
}

/** Lines matching the filters of the page: week, source, direction and the words searched. */
export function matches(l: ForecastLine, week: string | undefined, sources: readonly string[], direction: string | undefined, q: string, plain: (s: string) => string): boolean {
  return (!week || l.week === +week) && (!sources.length || sources.includes(l.source))
    && (!direction || (direction === 'IN' ? l.in != null : l.out != null))
    && (!q || plain(`${l.label} ${l.who ?? ''} ${SOURCES[l.source]}`).includes(q));
}

/** 130 950 → « 131 k »: for the chart only; every exact amount is in the tables. */
const SHORT = new Intl.NumberFormat('fr-FR', { notation: 'compact', maximumFractionDigits: 1 });
export const shortMoney = (n: number) => SHORT.format(n);

/** Clean steps of the axis that hold every value, zero included: 0, 50 000, 100 000… */
export function axis(values: readonly number[], steps = 4): number[] {
  const lo = Math.min(0, ...values), hi = Math.max(0, ...values), raw = (hi - lo) / steps || 1;
  const p = 10 ** Math.floor(Math.log10(raw)), step = [1, 2, 2.5, 5, 10].map(m => m * p).find(s => s >= raw)!;
  const first = Math.floor(lo / step), last = Math.max(first + 1, Math.ceil(hi / step));
  return Array.from({ length: last - first + 1 }, (_, i) => (first + i) * step);
}

/** PV11: the moves of the trial after one more; back in its real week = no move. */
export function withMove(moves: readonly Move[], real: ForecastPlan, key: string, week: number): Move[] {
  const others = moves.filter(m => m.key !== key), line = real.lines.find(l => l.key === key);
  if (!line?.movable || week < 1 || week > real.weeks.length) return [...moves];
  return line.week === week ? others : [...others, { key, week }];
}

/** « Point bas : 45 000,000 → 60 000,000 TND, semaine du 05/01 ». */
export function trialText(real: ForecastPlan, tried: ForecastPlan): string {
  if (!real.low || !tried.low) return "Le point bas s'affichera après le comptage de la caisse.";
  const week = `semaine du ${day(tried.low.from, true)}`;
  return real.low.amount === tried.low.amount ? `Point bas inchangé : ${moneyText(tried.low.amount)} TND, ${week}`
    : `Point bas : ${moneyText(real.low.amount)} → ${moneyText(tried.low.amount)} TND, ${week}`;
}

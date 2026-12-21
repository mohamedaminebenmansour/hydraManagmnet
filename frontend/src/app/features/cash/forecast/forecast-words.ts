import { StatusLook } from '@app/shared/list/grid.component';
import { ICONS } from '@app/shared/ui/icons';
import { moneyText } from '@app/shared/ui/money.component';
import { ForecastLine, ForecastLow, LowState, Source } from './forecast.api';

/** T31: the words of « Prévision ». Pure; tested in forecast.spec.ts. */
export const SOURCES: Record<Source, string> = {
  FACTURE: 'Facture', CIRCUIT: 'Paiement en circuit', DATED: 'Déjà saisi, daté plus tard', TAX: 'Impôts et CNSS', TYPED: 'Prévu à la main',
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

/** The note of a line (PV3, PV4, PV5), the same words as the Excel file. */
export function lineNote(l: ForecastLine): string {
  const n: string[] = [];
  if (l.late) n.push(l.source === 'TYPED' ? 'date passée : à mettre à jour' : l.source === 'CIRCUIT' ? 'en attente du visa' : 'en retard');
  if (l.assumed) n.push('échéance supposée');
  if (l.noAmount) n.push('montant à saisir');
  return n.join(', ');
}

/** Where a line opens; null for a tax date (the calendar opens from its button). A typed line opens its form on the page. */
export function lineLink(l: ForecastLine): { link: string; params?: Record<string, string> } | null {
  if (!l.refId) return null;
  if (l.source === 'FACTURE') return { link: '/stock/factures/' + l.refId };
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

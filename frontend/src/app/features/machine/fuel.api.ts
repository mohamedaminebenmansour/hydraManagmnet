import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { qty } from '@app/features/field/site-day-words';
import { StatusLook } from '@app/shared/list/grid.component';

/** T41 (docs/modules/stock/donne-et-pose.md GL5 to GL9): the litres of a month against the hours. The figures are the server's. */
export type FuelState = 'LEFT' | 'NO_HOURS' | 'LESS' | 'NO_LITRES' | 'NO_REF' | 'TOLD' | 'OK';
/** machineId null: the litres that left the store of the chantier; then « expected » is what the sheets say. */
export interface FuelRow {
  machineId: string | null; machine: string; projectId: string; project: string; hours: number | null; litres: number; perHour: number | null; from: 'SAID' | 'MONTHS' | null; expected: number | null;
  gap: number | null; state: FuelState; wordId: string | null; reason: string | null; by: string | null; at: string | null; mayTell: boolean;
}
export interface FuelPage {
  items: FuelRow[]; total: number; page: number; size: number; month: string; tolerance: number; open: number; toExplain: number; hours: number; litres: number; sites: { id: string; name: string }[];
}
export interface FuelWord { id: string; projectId: string; machineId: string | null; month: string; litres: number; after: string | null; reason: string }

/** Orange, never red: a gap is a question, never an accusation. */
export const FUEL_LOOK: Record<FuelState, StatusLook> = {
  LEFT: { label: 'À expliquer', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  NO_HOURS: { label: 'Litres sans heures', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  LESS: { label: 'Moins que prévu', icon: 'pi-info-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  NO_LITRES: { label: 'Litres pas notés', icon: 'pi-pencil', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  NO_REF: { label: 'Pas encore de comparaison', icon: 'pi-clock', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  TOLD: { label: 'Expliqué', icon: 'pi-check', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  OK: { label: 'Juste', icon: 'pi-check', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
};

/** The question of one line, in the words of the site. */
export function fuelSentence(r: FuelRow): string {
  const left = r.gap !== null && r.gap > 0 && r.state !== 'OK' ? ` ${qty(r.gap)} L à expliquer.` : '';
  if (r.machineId === null) {
    return `${qty(r.litres)} L sortis du dépôt, ${qty(r.expected ?? 0)} L écrits sur les fiches du jour de ce chantier.` + (left || ((r.gap ?? 0) < 0 ? ' Le reste vient d\'ailleurs, par exemple d\'une station.' : ' C\'est d\'accord.'));
  }
  if (!r.hours) return `${qty(r.litres)} L mis, et aucune heure écrite ce mois.${left}`;
  if (!r.litres) return `${qty(r.hours)} h de travail, et aucun litre écrit : rien à comparer.`;
  if (r.expected === null) return `${qty(r.litres)} L pour ${qty(r.hours)} h, soit ${qty(Math.round(r.litres / r.hours * 10) / 10)} L par heure. C'est son premier mois avec des litres : rien à comparer encore.`;
  return `${qty(r.litres)} L pour ${qty(r.hours)} h. À ${qty(r.perHour!)} L par heure, on attend ${qty(r.expected)} L.` + (left || (r.state === 'LESS' ? ` ${qty(-r.gap!)} L de moins : un plein n'est peut-être pas écrit.` : ' C\'est d\'accord.'));
}

/** Where the litres per hour come from. */
export function fuelSource(r: FuelRow): string {
  return r.from === 'SAID' ? `${qty(r.perHour!)} L par heure : le chiffre écrit pour cet engin.` : r.from === 'MONTHS' ? `${qty(r.perHour!)} L par heure : ce que cet engin a pris pendant ses mois d'avant (6 au plus).` : '';
}

const MONTH = new Intl.DateTimeFormat('fr-FR', { month: 'long', year: 'numeric', timeZone: 'UTC' });
/** « 2026-12 » → « décembre 2026 ». */
export function monthText(month: string): string { return MONTH.format(new Date(month + '-15T12:00:00Z')); }
/** « 2026-12 », -1 → « 2026-11 ». */
export function monthStep(month: string, by: number): string {
  const [y, m] = month.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1 + by, 15)).toISOString().slice(0, 7);
}

@Injectable({ providedIn: 'root' })
export class FuelApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/machines';

  page(month: string, params: Record<string, string | string[]>): Observable<FuelPage> { return this.http.get<FuelPage>(`${this.base}/fuel`, { params: { ...params, month: month + '-01' } }); }
  export(month: string, params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`${this.base}/fuel/export`, { params: { ...params, month: month + '-01' }, responseType: 'blob' }); }
  tell(word: FuelWord): Observable<void> { return this.http.post<void>(`${this.base}/fuel/words`, word); }
  burns(machine: string, litresPerHour: number | null): Observable<void> { return this.http.put<void>(`${this.base}/${machine}/burns`, { litresPerHour }); }
}

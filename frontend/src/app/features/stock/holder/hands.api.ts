import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { qty } from '@app/features/field/site-day-words';
import { dateText } from '@app/shared/forms/date-text';
import { StatusLook } from '@app/shared/list/grid.component';

/** T144 (docs/modules/stock/entre-ses-mains.md): what each subcontractor has in his hands. The figures are the server's. */
export type HandsState = 'LEFT' | 'SMALL' | 'OVER' | 'UNKNOWN' | 'OK';
/** LENT, BORROWED (T445): given by one subcontractor to another, written once for both. */
export type ActKind = 'RETURN' | 'OFFCUT' | 'LOSS' | 'OWED' | 'LENT' | 'BORROWED';
/** laid and toExplain: null when nobody wrote how much one unit of the work needs. */
export interface HandsRow {
  holderId: string; partyId: string; party: string; projectId: string; project: string; itemId: string; item: string; unit: string;
  received: number; returned: number; explained: number; laid: number | null; laidUntil: string | null; toExplain: number | null; state: HandsState;
  /** In % of what he received; ownTolerance: written for the family, otherwise the company's. */
  tolerance?: number; ownTolerance?: boolean;
}
/** T41: one line of his contract, quantity validated × perUnit = laid. */
export interface HandsWork { contractId: string; contract: string; article: string; unit: string; contracted: number; quantity: number; perUnit: number; laid: number; until: string | null }
/** toLay: what the rest of his contract needs. tooMuch: what he holds above it. lends: who has the opposite gap on this chantier. */
export interface HandsDetail { itemId: string; works: HandsWork[]; toLay: number | null; tooMuch: number | null; lends: { holderId: string; party: string; quantity: number }[] }
export interface HandsPage { items: HandsRow[]; total: number; page: number; size: number }
export interface HandsAct {
  moveId: string; day: string; kind: ActKind | 'GIVEN'; itemId: string; item: string; quantity: number; unit: string; place: string | null; reason: string | null; author: string; typedAt: string;
  cancelled: boolean; paper: string | null; own: boolean;
}
export interface Hands {
  id: string; partyId: string; party: string; projectId: string; project: string; rows: HandsRow[]; acts: HandsAct[]; stores: { id: string; name: string }[]; toConfirm: number;
  canReturn: boolean; canExplain: boolean; canWriteNeed: boolean; details?: HandsDetail[];
  /** The other subcontractors of this chantier, for « Donné à un autre ». */
  others?: { id: string; name: string }[];
}
export interface HandsSummary { holderId: string | null; open: HandsRow[]; unknown: number; materials: number }
export interface NewAct { id: string; itemId: string; kind: ActKind; quantity: number; day: string; toLocationId: string | null; reason: string | null; toPartyId?: string }

/** Never red: what is not explained is a question, not a fault. */
export const HANDS_LOOK: Record<HandsState, StatusLook> = {
  LEFT: { label: 'À expliquer', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  OVER: { label: 'Posé plus que reçu', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  UNKNOWN: { label: 'Besoin pas écrit', icon: 'pi-pencil', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  SMALL: { label: 'Petit écart', icon: 'pi-check', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  OK: { label: 'Juste', icon: 'pi-check', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
};

export const ACT_WORDS: Record<HandsAct['kind'], string> = { GIVEN: 'Reçu', RETURN: 'Rendu', OFFCUT: 'Chutes', LOSS: 'Perdu ou cassé', OWED: 'À sa charge', LENT: 'Donné à un autre', BORROWED: 'Reçu d\'un autre' };

/** The one sentence of a material, in the words of the site. */
export function handsSentence(r: HandsRow): string {
  const u = r.unit;
  if (r.toExplain == null) return `On ne peut pas encore comparer. Il faut écrire combien de ${u} demande une unité de l'article, et relier la ligne de son contrat à cet article.`;
  const until = r.laidUntil ? ` Travail compté jusqu'au ${dateText(r.laidUntil)}.` : ' Aucun travail validé pour l\'instant.';
  if (r.toExplain > 0) return `${qty(r.toExplain)} ${u} ni posés, ni rendus : encore chez lui, en chutes, ou perdus.${until}`;
  if (r.toExplain < 0) return `Il a posé ${qty(-r.toExplain)} ${u} de plus que ce qu'il a reçu ici : une livraison manque, ou le besoin écrit est trop grand.${until}`;
  return `Tout est posé, rendu ou expliqué.${until}`;
}

/** T41 (GL3): what he holds, read against what is left to lay. Empty when it cannot be compared. */
export function toLaySentence(r: HandsRow, d: HandsDetail): string {
  if (d.toLay == null) return '';
  const u = r.unit, held = Math.max(r.toExplain ?? 0, 0);
  if (!d.toLay) return held ? `Il n'a plus rien à poser ici : ces ${qty(held)} ${u} sont à reprendre ou à expliquer.` : '';
  const rest = `Il lui reste ${qty(d.toLay)} ${u} à poser sur son contrat.`;
  if (d.tooMuch) return `${rest} Il a donc ${qty(d.tooMuch)} ${u} de trop, à reprendre.`;
  return held ? `${rest} Ce qu'il a peut encore servir${d.toLay > held ? `, et il lui en faudra ${qty(d.toLay - held)} de plus` : ''}.` : `${rest} Il n'a plus rien d'avance.`;
}

/** T41 (GL4): a question on both accounts, never a statement. */
export function lendSentence(r: HandsRow, l: { party: string; quantity: number }): string {
  return (r.toExplain ?? 0) > 0 ? `${l.party} a posé ${qty(l.quantity)} ${r.unit} de plus que reçu, sur ce chantier. Un prêt entre eux ?` : `${l.party} a ${qty(l.quantity)} ${r.unit} à expliquer, sur ce chantier. Un prêt entre eux ?`;
}

@Injectable({ providedIn: 'root' })
export class HandsApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/stock/holders';

  list(params: Record<string, string | string[]>): Observable<HandsPage> { return this.http.get<HandsPage>(this.base, { params }); }
  export(params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  one(id: string): Observable<Hands> { return this.http.get<Hands>(`${this.base}/${id}`); }
  paper(id: string, document: string): string { return `${this.base}/${id}/papers/${document}`; }
  /** On his account: also for who pays and never opens the stock. */
  ofContract(contract: string): Observable<HandsSummary> { return this.http.get<HandsSummary>(`/api/subcontracts/${contract}/hands`); }
  cancel(id: string, move: string, reason: string): Observable<void> { return this.http.post<void>(`${this.base}/${id}/acts/${move}/cancel`, { reason }); }

  act(id: string, act: NewAct, paper: File | undefined): Observable<void> {
    const form = new FormData();
    form.append('act', new Blob([JSON.stringify(act)], { type: 'application/json' }));
    if (paper) form.append('paper', paper, paper.name);
    return this.http.post<void>(`${this.base}/${id}/acts`, form);
  }
}

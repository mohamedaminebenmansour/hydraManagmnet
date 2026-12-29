import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T285 to T288 (docs/modules/proof/README.md): the accepted entries of the site behind an attachement (ATTACHMENT) or a décompte (BILL). */
export type ProofPaper = 'ATTACHMENT' | 'BILL';
export interface ProofProblem { id: string; text: string; open: boolean }
/** back: the quantity of a corrected entry, taken back. changed: what a correction said after this paper. opens: this person may open the entry. */
export interface Proof {
  entryId: string; day: string; quantity: number; who: string; accepted: string | null; place: string | null; back: boolean; changed: string | null; photos: string[]; opens: boolean; problems: ProofProblem[];
}
/** without: asked since the first paper that has a list, and proved by no entry. null: all is proved. */
export interface ProofLine { label: string; unit: string; quantity: number; proved: number; without: number | null; proofs: Proof[] }
export interface ProofSheet { state: 'FIXED' | 'NOT_YET' | 'BEFORE' | 'OPENING'; lines: ProofLine[]; changed: number; more: number }
/** The paper that holds an entry. before: it holds the entry that this one corrects. */
export interface HeldBy { kind: ProofPaper; id: string; number: number; party: string | null; before: boolean }
/** T366 (docs/modules/subcontract/attachement-papier.md AP5): an attachement that a payment pays. after: the cumul of the line on this paper. */
export interface PaidPaper { id: string; number: number; end: string; contractId: string; reference: string; lines: { designation: string; unit: string; quantity: number; after: number }[] }

@Injectable({ providedIn: 'root' })
export class ProofApi {
  private readonly http = inject(HttpClient);
  sheet(kind: ProofPaper, id: string): Observable<ProofSheet> { return this.http.get<ProofSheet>(`/api/dossiers/${kind}/${id}/proofs`); }
  paid(movement: string): Observable<PaidPaper[]> { return this.http.get<PaidPaper[]>(`/api/cash/movements/${movement}/work`); }
  heldBy(entry: string): Observable<HeldBy[]> { return this.http.get<HeldBy[]>(`/api/field-entries/${entry}/papers`); }
}

const NUMBER = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 4 });
export const amountOf = (n: number, unit: string): string => `${n < 0 ? '−' : ''}${NUMBER.format(Math.abs(n))} ${unit}`.trim();

/** « 3 saisies du chantier : 130 ml », under a line of the form. Empty when the site said nothing. */
export function proofText(l: { proofs?: number; proved?: number; unit: string }): string {
  return l.proofs ? `${l.proofs === 1 ? '1 saisie du chantier' : l.proofs + ' saisies du chantier'} pour ce papier : ${amountOf(l.proved ?? 0, l.unit)}.` : '';
}

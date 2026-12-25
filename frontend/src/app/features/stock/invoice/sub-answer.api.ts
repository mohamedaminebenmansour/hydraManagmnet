import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ControlPoint } from '@app/core/services/control.service';

/** T155: mirrors tn.hydra.subcontract.SubInvoices. */
export interface SubPaper { id: string; reference: string | null; status: string; amount: number | null }
export interface SubSituation { id: string; number: number; periodEnd: string; opening: boolean; amount: number; invoice: SubPaper | null; proposed: boolean }

/** Not other and no situation: the work is not validated yet. */
export interface SubAnswer { situations: string[]; other: boolean }

/** contractId null: this person has no contract on this chantier, nothing is asked. */
export interface SubQuestion {
  contractId: string | null; contract: string | null; situations: SubSituation[]; answer: 'SITUATION' | 'WAITING' | 'OTHER' | null; chosen: string[];
  chosenAmount: number | null; gap: number | null; points: ControlPoint[];
}

@Injectable({ providedIn: 'root' })
export class SubAnswerApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/subcontracts';

  /** Before the invoice exists. */
  ask(projectId: string, partyId: string, amount: number | null): Observable<SubQuestion> {
    return this.http.get<SubQuestion>(`${this.base}/invoice-question`, { params: { projectId, partyId, ...(amount ? { amount } : {}) } });
  }
  of(factureId: string): Observable<SubQuestion> { return this.http.get<SubQuestion>(`${this.base}/invoices/${factureId}`); }
  answer(factureId: string, a: SubAnswer): Observable<SubQuestion> { return this.http.put<SubQuestion>(`${this.base}/invoices/${factureId}`, a); }
}

/** What HYDRA proposes: the situations of the same amount, else the oldest without invoice, else « pas encore validée ». A person confirms. */
export function firstAnswer(q: SubQuestion): SubAnswer {
  if (q.answer === 'OTHER') return { situations: [], other: true };
  return { situations: q.answer === 'SITUATION' ? q.chosen : q.situations.filter(s => s.proposed).map(s => s.id), other: false };
}

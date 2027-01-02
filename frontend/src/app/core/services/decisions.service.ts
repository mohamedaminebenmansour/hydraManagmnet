import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** What to check before saying yes (tn.hydra.cash.decision.PaymentLooks and DecisionQuery). */
export type LookCode = 'PROOF' | 'SOURCE' | 'INVOICE_GAP' | 'TWICE' | 'RIB' | 'DELIVERY' | 'ADVANCE' | 'BOX' | 'OWN' | 'VISAS' | 'LIMIT';

/** The paper to show; absent when there is none, or when the person may not open its folder (`hasPaper` then says that it exists). */
export interface DecisionPaper { documentId: string; revisionId: string; fileName: string; image: boolean }

/** One payment or order that waits for me, with what is needed to decide. `bulk`: the server accepts it with others. */
export interface Decision {
  stepInstanceId: string;
  instanceId: string;
  subjectType: 'CASH_MOVEMENT' | 'PURCHASE_ORDER' | 'SITE_REQUEST';
  subjectId: string;
  who: string | null;
  amount: number | null;
  what: string | null;
  invoice: string | null;
  source: string | null;
  projectName: string;
  askedBy: string | null;
  since: string | null;
  late: boolean;
  stepName: string;
  act: 'APPROVE' | 'SEND' | 'EXECUTE' | 'SERVICE';
  paper: DecisionPaper | null;
  hasPaper: boolean;
  looks: LookCode[];
  canApprove: boolean;
  bulk: boolean;
  /** The gérant sees every step: this one belongs to this person (a name) or this role (a code). Null: mine. */
  insteadOf?: string | null;
  /** Why it reached this person: above a limit, a doubt, nobody at the level below, no answer (T163). */
  note?: string | null;
  /** The metres that a payment to a subcontractor pays: « Attachement n°2 : 140 ml Pose » (T366). */
  work?: string | null;
}

export interface DecisionPage { items: Decision[]; total: number; late: number; others?: number; page: number; size: number }

/** done false: nothing was approved for this line, `message` says why. */
export interface BulkResult { done: number; amount: number; items: { stepInstanceId: string; done: boolean; message: string | null }[] }

/** T69 — the approvals of « Mes actions ». One approval uses the address of the approval page; errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class DecisionsService {
  private readonly http = inject(HttpClient);

  list(size: number, type = ''): Observable<DecisionPage> {
    return this.http.get<DecisionPage>('/api/my-actions/decisions', { params: { size, ...(type ? { type } : {}) } });
  }

  /** comment: the word the company asks for some decisions (T431). */
  approve(d: Decision, comment?: string): Observable<{ newStatus: string }> { return this.http.post<{ newStatus: string }>(this.step(d, 'complete'), comment ? { comment } : {}); }

  refuse(d: Decision, comment: string): Observable<unknown> { return this.http.post(this.step(d, 'reject'), { comment }); }

  approveMany(steps: string[]): Observable<BulkResult> { return this.http.post<BulkResult>('/api/my-actions/decisions/approve', { steps }); }

  private step(d: Decision, verb: string): string { return `/api/processes/${d.instanceId}/steps/${d.stepInstanceId}/${verb}`; }
}

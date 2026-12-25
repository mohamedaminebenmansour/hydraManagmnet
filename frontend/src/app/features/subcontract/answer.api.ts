import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T169 (docs/modules/subcontract/releve.md): what the subcontractor says of his statement. The amounts and the state are the server's. */
export type LineKind = 'ATTACHMENT' | 'CHARGE' | 'PAYMENT' | 'OTHER';
export interface LineChoice { kind: LineKind; refId: string; code: string; text: string; amount: number | null }
export interface Dispute {
  id: string; kind: LineKind; text: string; amount: number | null; reason: string; documentId: string | null; status: 'OPEN' | 'KEPT' | 'CORRECTED'; answer: string | null; by: string; at: string;
  decidedBy: string | null; decidedAt: string | null;
}
export interface StatementAnswer {
  state: 'AGREED' | 'CONTESTED' | 'CHANGED' | 'NONE'; due: number; yes: { on: string; due: number; documentId: string; by: string } | null; disputes: Dispute[]; choices: LineChoice[]; canWrite: boolean; canDecide: boolean;
}

@Injectable({ providedIn: 'root' })
export class AnswerApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/subcontracts';

  read(contract: string): Observable<StatementAnswer> { return this.http.get<StatementAnswer>(`${this.base}/${contract}/answer`); }
  yes(contract: string, body: { id: string; day: string }, paper: File): Observable<void> { return this.http.post<void>(`${this.base}/${contract}/answer/yes`, this.form('yes', body, paper)); }
  no(contract: string, body: { id: string; kind: LineKind; refId: string | null; reason: string }, paper: File | undefined): Observable<void> {
    return this.http.post<void>(`${this.base}/${contract}/answer/no`, this.form('no', body, paper));
  }
  decide(dispute: string, decision: 'KEPT' | 'CORRECTED', answer: string): Observable<void> { return this.http.post<void>(`${this.base}/disputes/${dispute}/decide`, { decision, answer }); }

  private form(part: string, body: unknown, paper: File | undefined): FormData {
    const form = new FormData();
    form.append(part, new Blob([JSON.stringify(body)], { type: 'application/json' }));
    if (paper) form.append('paper', paper, paper.name);
    return form;
  }
}

import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { FACT_KINDS, StartKind } from './starting-balance-words';

/** T118 (docs/modules/platform/soldes-de-depart.md): a balance copied from before HYDRA. target: the contract, the market or the pot. facts[0] is the balance itself. */
export interface StartingBalance {
  kind: StartKind; refId: string; version: number; target: string; name: string; project: string | null; asOf: string | null; facts: { label: string; amount: number }[]; typedBy: string | null; typedAt: string;
  checked: boolean; proof: string | null; checkedBy: string | null; checkedAt: string | null; mayCheck: boolean; mayUndo: boolean;
}
export interface StartingPage { items: StartingBalance[]; total: number; page: number; size: number; all: number; unchecked: number }

/** Where the balance is read and corrected. */
export const pageOf = (b: StartingBalance): string => `${FACT_KINDS[b.kind].path}/${b.target}`;

@Injectable({ providedIn: 'root' })
export class StartingBalanceApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/starting-balances';

  list(params: Record<string, string | string[]>): Observable<StartingPage> { return this.http.get<StartingPage>(this.base, { params }); }
  export(params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  check(b: StartingBalance, proof: string): Observable<void> { return this.http.post<void>(`${this.base}/${b.kind}/${b.refId}/check`, { version: b.version, proof }); }
  undo(b: StartingBalance, reason: string): Observable<void> { return this.http.post<void>(`${this.base}/${b.kind}/${b.refId}/undo`, { reason }); }
}

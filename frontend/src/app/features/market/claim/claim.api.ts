import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** R-54-12 (docs/modules/market/argent-a-reclamer.md). Mirrors tn.hydra.market.claim: every amount, date and state is calculated by the server. */
export type ClaimKind = 'ADVANCE' | 'PRICE_UPDATE' | 'LATE_INTEREST' | 'INDEMNITY' | 'EXTRA_WORK';
export type ClaimState = 'FOUND' | 'TO_ASK' | 'WAITING' | 'ACCEPTED' | 'REFUSED' | 'DROPPED';

export interface BillLine { number: number; due: string; paidOn: string | null; days: number; amount: number | null }
/** id null: HYDRA proposes it, nothing is saved yet. */
export interface Claim {
  id: string | null; marketId: string; market: string; projectId: string; projectName: string; client: string; kind: ClaimKind; stopId: string | null; reason: string | null; amount: number | null; missing: string | null;
  bills: BillLine[]; askedOn: string | null; askRef: string | null; answeredOn: string | null; acceptedAmount: number | null; detail: string | null; note: string | null; answerNote: string | null; dropReason: string | null;
  letter: string | null; letterId: string | null; state: ClaimState; due: string | null; late: boolean; by: string | null; version: number; canWrite: boolean;
}
export interface ClaimRequest { id: string; marketId: string; kind: ClaimKind; stopId: string | null; amount: number | null; note: string | null; dropReason: string | null; version: number }
export interface ClaimPage { rows: { items: Claim[]; total: number; page: number; size: number }; amount: number; accepted: number }
export interface ClaimRules { updateDays: number; yearDays: number; minAmount: number; answerDays: number; version: number }
export interface Rate { id: string; startsOn: string; rate: number }
export interface ClaimOptions { projects: string[]; settings: ClaimRules; rates: Rate[] }

type Params = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class ClaimApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/claims';

  list(params: Params): Observable<ClaimPage> { return this.http.get<ClaimPage>(this.base, { params }); }
  export(params: Params): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  options(): Observable<ClaimOptions> { return this.http.get<ClaimOptions>(`${this.base}/options`); }
  claim(id: string): Observable<Claim> { return this.http.get<Claim>(`${this.base}/${id}`); }
  create(r: ClaimRequest): Observable<Claim> { return this.http.post<Claim>(this.base, r); }
  change(r: ClaimRequest): Observable<Claim> { return this.http.put<Claim>(`${this.base}/${r.id}`, r); }
  asked(id: string, on: string, ref: string | null, version: number): Observable<Claim> { return this.http.post<Claim>(`${this.base}/${id}/asked`, { on, ref, version }); }
  answer(id: string, on: string, amount: number | null, note: string | null, version: number): Observable<Claim> { return this.http.post<Claim>(`${this.base}/${id}/answer`, { on, amount, note, version }); }
  undo(id: string, version: number): Observable<Claim> { return this.http.post<Claim>(`${this.base}/${id}/undo`, null, { params: { version } }); }
  cancel(id: string, reason: string, version: number): Observable<void> { return this.http.post<void>(`${this.base}/${id}/cancel`, { reason, version }); }
  saveRules(r: ClaimRules): Observable<void> { return this.http.put<void>(`${this.base}/settings`, r); }
  addRate(startsOn: string, rate: number): Observable<void> { return this.http.post<void>(`${this.base}/rates`, { startsOn, rate }); }
  removeRate(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/rates/${id}`); }
}

import { HttpClient, HttpResponse } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T101, T102 (docs/modules/cash/retenue-a-la-source.md): mirrors tn.hydra.withholding and tn.hydra.market.ClientCertificates. Dates are ISO days (Tunis); amounts in TND. */
export interface WithheldLine {
  id: string; movementId: string; number: string | null; date: string; partyId: string; party: string; taxId: string | null; project: string | null; factureId: string | null; invoice: string | null;
  rule: string; rate: number; settled: number; base: number; amount: number; reason: string | null; state: 'PAID' | 'IN_PROGRESS';
  certificateId: string | null; certificate: string | null; certificateOn: string | null; certificateBy: string; late: boolean;
}
export interface Settlement { id: string; movementId: string; number: string | null; date: string; label: string | null; amount: number; waiting: boolean }
export interface DebtMonth { month: string; dueOn: string; payments: number; withheld: number; waiting: number; paid: number; left: number; state: 'WAITING' | 'DUE' | 'LATE' | 'DONE'; settlements: Settlement[] }
/** A certificate given, then one of its payments was cancelled: the paper says too much. */
export interface WrongPaper { id: string; partyId: string; party: string; taxId: string | null; month: string; number: string; issuedOn: string; written: number; now: number }
export interface Register { dueDay: number; left: number; toCertify: number; months: DebtMonth[]; lines: WithheldLine[]; wrong: WrongPaper[] }
export interface Candidate { movementId: string; number: string | null; date: string; party: string | null; label: string | null; amount: number; free: number; waiting: boolean }

export interface ReceivedPaper { id: string; number: string; issuedOn: string; amount: number; vatAmount: number; note: string | null; by: string | null }
export type ClientState = 'NOT_PAID' | 'TO_CLAIM' | 'GAP' | 'RECEIVED';
export interface ClientRow {
  billId: string; marketId: string; market: string | null; partyId: string; client: string; project: string; number: number; paidOn: string | null; tax: number; vat: number;
  receivedTax: number; receivedVat: number; state: ClientState; certificates: ReceivedPaper[];
}
export interface ClientBoard { missing: number; mayWrite: boolean; rows: ClientRow[] }

export interface OnPayment { rule: string; rate: number; settled: number; base: number; amount: number; expected: number; reason: string | null; net: number; certificate: string | null; certificateOn: string | null }

const OURS = '/api/withholdings', CLIENTS = '/api/market-certificates';
type Filters = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class WithholdingApi {
  private readonly http = inject(HttpClient);

  register(): Observable<Register> { return this.http.get<Register>(OURS); }
  export(params: Filters): Observable<HttpResponse<Blob>> { return this.http.get(`${OURS}/export`, { params, responseType: 'blob', observe: 'response' }); }
  onPayment(movementId: string): Observable<OnPayment | null> { return this.http.get<OnPayment | null>(`${OURS}/payments/${movementId}`); }
  candidates(month: string): Observable<Candidate[]> { return this.http.get<Candidate[]>(`${OURS}/${month}/candidates`); }
  settle(month: string, movementId: string, amount: number | null): Observable<unknown> { return this.http.post(`${OURS}/${month}/settlements`, { movementId, amount }); }
  unsettle(id: string): Observable<unknown> { return this.http.delete(`${OURS}/settlements/${id}`); }
  certify(lines: string[], number: string, issuedOn: string): Observable<unknown> { return this.http.post(`${OURS}/certificates`, { lines, number, issuedOn, note: null }); }
  cancelGiven(id: string, reason: string): Observable<unknown> { return this.http.post(`${OURS}/certificates/${id}/cancel`, { reason }); }

  clients(): Observable<ClientBoard> { return this.http.get<ClientBoard>(CLIENTS); }
  exportClients(params: Filters): Observable<HttpResponse<Blob>> { return this.http.get(`${CLIENTS}/export`, { params, responseType: 'blob', observe: 'response' }); }
  receive(body: { billId: string; number: string; issuedOn: string; amount: number; vatAmount: number; note: string | null }): Observable<unknown> { return this.http.post(CLIENTS, body); }
  cancelReceived(id: string, reason: string): Observable<unknown> { return this.http.post(`${CLIENTS}/${id}/cancel`, { reason }); }
}

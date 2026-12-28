import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T94 (docs/modules/market/delai-et-arrets.md). Mirrors tn.hydra.market.delay: every date, day and amount is calculated by the server. */
export type ClockState = 'NO_DELAY' | 'NOT_STARTED' | 'RUNNING' | 'SOON' | 'URGENT' | 'STOPPED' | 'LATE' | 'CAPPED' | 'FINISHED';
export type OrderKind = 'START' | 'STOP' | 'RESTART' | 'EXTENSION' | 'OTHER';
export type StopState = 'TO_REQUEST' | 'WAITING' | 'ACCEPTED' | 'REFUSED' | 'OURS';
export type StopFileKind = 'PROOF' | 'REQUEST' | 'ANSWER';
export type StartRule = 'SAME_DAY' | 'DAY_AFTER';

export interface Card {
  saved: boolean; delayValue: number | null; delayUnit: 'DAY' | 'MONTH'; startRule: StartRule; penaltyRate: number; penaltyCap: number; penaltyAmount: number | null;
  requestDays: number; answerDays: number; reserveDays: number; rainMm: number | null; windKmh: number | null; journalRequired: boolean; subApproval: boolean;
  guaranteePercent: number | null; guaranteeDays: number | null; notifiedOn: string | null; finishedOn: string | null; billPapers: string | null; note: string | null; version: number;
  offerOn: string | null; advancePercent: number | null;
}
export interface Clock {
  state: ClockState; start: string | null; firstEnd: string | null; end: string | null; stoppedDays: number; addedDays: number; stoppedSince: string | null; daysLeft: number | null; lateDays: number;
  penalty: number | null; penaltyPerDay: number | null; penaltyMax: number | null; capOn: string | null; hoped: string | null;
}
export interface OrderRow {
  id: string; kind: OrderKind; paper: 'OS' | 'AVENANT'; number: string | null; datedOn: string; receivedOn: string; effectiveOn: string; days: number | null; stopId: string | null; stop: string | null;
  subject: string | null; file: boolean; reservedOn: string | null; reserveDue: string | null; by: string | null; cancelReason: string | null; noReserve?: boolean;
}
export interface OrderRequest {
  kind: OrderKind; paper: 'OS' | 'AVENANT'; number: string | null; datedOn: string; receivedOn: string; effectiveOn: string | null; days: number | null; stopId: string | null; subject: string | null;
}
export interface StopFile { id: string; kind: StopFileKind; name: string; image: boolean }
export interface Stop {
  id: string; projectId: string; projectName: string; causeId: string; cause: string; weather: boolean; byClient: boolean; startedOn: string; endedOn: string | null; days: number; place: string | null;
  note: string | null; rainMm: number | null; windKmh: number | null; requestedOn: string | null; requestRef: string | null; refusedOn: string | null; refuseNote: string | null; state: StopState;
  open: boolean; due: string | null; late: boolean; proof: string | null; askedLate: boolean; answer: string | null; files: StopFile[]; by: string | null; version: number;
  canDeclare: boolean; canWrite: boolean; marketId: string | null; overlap: string | null;
}
export interface StopRequest {
  id: string; projectId: string; causeId: string; startedOn: string; endedOn: string | null; place: string | null; note: string | null; rainMm: number | null; windKmh: number | null; version: number;
}
export interface AnswerRequest { on: string; text: string | null; version: number }
export interface Delay { card: Card; clock: Clock; amount: number | null; marketHt: number; orders: OrderRow[]; stops: Stop[]; canWrite: boolean }
export interface Cause { id: string; label: string; claimable: boolean; weather: boolean; byClient: boolean; active: boolean }
export type CauseRequest = Omit<Cause, 'id'>;
export interface Rules {
  requestDays: number; answerDays: number; reserveDays: number; warnDays: number; urgentDays: number; proofMode: 'WARN' | 'BLOCK'; penaltyRate: number; penaltyCap: number; startRule: StartRule; version: number;
}
export interface StopOptions { projects: { id: string; label: string }[]; causes: Cause[]; settings: Rules }
export interface StopPage { items: Stop[]; total: number; page: number; size: number }

type Params = Record<string, string | string[]>;

function form(name: string, body: unknown, fileName: string, files: File[]): FormData {
  const f = new FormData();
  f.append(name, new Blob([JSON.stringify(body)], { type: 'application/json' }));
  for (const x of files) f.append(fileName, x, x.name);
  return f;
}

@Injectable({ providedIn: 'root' })
export class DelayApi {
  private readonly http = inject(HttpClient);
  private readonly markets = '/api/markets';
  private readonly stops = '/api/stops';

  read(market: string): Observable<Delay> { return this.http.get<Delay>(`${this.markets}/${market}/delay`); }
  saveCard(market: string, c: Card): Observable<void> { return this.http.put<void>(`${this.markets}/${market}/card`, c); }
  addOrder(market: string, r: OrderRequest, file: File | null): Observable<unknown> {
    return this.http.post(`${this.markets}/${market}/orders`, form('order', r, 'file', file ? [file] : []));
  }
  cancelOrder(market: string, id: string, reason: string): Observable<void> { return this.http.post<void>(`${this.markets}/${market}/orders/${id}/cancel`, { reason, version: null }); }
  /** on null: the order was read, and there are no reserves. */
  reserves(market: string, id: string, on: string | null): Observable<void> { return this.http.put<void>(`${this.markets}/${market}/orders/${id}/reserves`, { on, none: on === null }); }
  orderFile(market: string, id: string): string { return `${this.markets}/${market}/orders/${id}/file`; }

  list(params: Params): Observable<StopPage> { return this.http.get<StopPage>(this.stops, { params }); }
  export(params: Params): Observable<Blob> { return this.http.get(`${this.stops}/export`, { params, responseType: 'blob' }); }
  options(): Observable<StopOptions> { return this.http.get<StopOptions>(`${this.stops}/options`); }
  stop(id: string): Observable<Stop> { return this.http.get<Stop>(`${this.stops}/${id}`); }
  declare(r: StopRequest, files: File[]): Observable<Stop> { return this.http.post<Stop>(this.stops, form('stop', r, 'files', files)); }
  change(r: StopRequest): Observable<Stop> { return this.http.put<Stop>(`${this.stops}/${r.id}`, r); }
  addFile(id: string, kind: StopFileKind, file: File): Observable<Stop> {
    const f = new FormData();
    f.append('file', file, file.name);
    return this.http.post<Stop>(`${this.stops}/${id}/files`, f, { params: { kind } });
  }
  removeFile(id: string, file: string): Observable<Stop> { return this.http.delete<Stop>(`${this.stops}/${id}/files/${file}`); }
  fileUrl(id: string, file: string): string { return `${this.stops}/${id}/files/${file}`; }
  request(id: string, r: AnswerRequest, file: File | null): Observable<Stop> { return this.http.post<Stop>(`${this.stops}/${id}/request`, form('answer', r, 'file', file ? [file] : [])); }
  refuse(id: string, r: AnswerRequest, file: File | null): Observable<Stop> { return this.http.post<Stop>(`${this.stops}/${id}/refuse`, form('answer', r, 'file', file ? [file] : [])); }
  undo(id: string, version: number): Observable<Stop> { return this.http.post<Stop>(`${this.stops}/${id}/undo`, null, { params: { version } }); }
  cancel(id: string, reason: string, version: number): Observable<void> { return this.http.post<void>(`${this.stops}/${id}/cancel`, { reason, version }); }

  saveRules(r: Rules): Observable<void> { return this.http.put<void>(`${this.stops}/settings`, r); }
  saveCause(id: string | null, r: CauseRequest): Observable<unknown> {
    return id ? this.http.put(`${this.stops}/causes/${id}`, r) : this.http.post(`${this.stops}/causes`, r);
  }
}

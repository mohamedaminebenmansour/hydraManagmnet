import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type NeedKind = 'MATERIAL' | 'MACHINE' | 'PEOPLE' | 'MONEY' | 'OTHER';
/** T185: something this person asked before. */
export interface NeedBefore { kind: NeedKind; what: string; itemId: string | null; resourceId: string | null; quantity: number | null; unit: string | null }
export type NeedState = 'DECIDE' | 'SERVE' | 'DONE' | 'REFUSED' | 'CANCELLED';
/** T335: accepted and ordered, it waits for the visa of the order or for the delivery. */
export type NeedStage = 'ORDER_VISA' | 'ORDERED';

export interface NeedChoice { id: string; label: string; unit: string | null }
/** boxes: the boxes this person holds; only they can ask for money. */
export interface NeedStart { items: NeedChoice[]; machines: NeedChoice[]; trades: NeedChoice[]; articles: NeedChoice[]; teams: NeedChoice[]; boxes: NeedChoice[] }
/** tone good: it helps; look: to read before sending or before saying yes. */
export interface NeedAnswer { code: string; tone: 'good' | 'look'; text: string }
/** where: the line that says where it is and who has it, written by the server. amount: money only, and only for who asked. */
export interface NeedRow {
  id: string; kind: NeedKind; what: string; quantity: number | null; unit: string | null; projectId: string; projectName: string; neededOn: string | null; urgent: boolean; askedBy: string; askedAt: string;
  forWhom: string | null; state: NeedState; stage?: NeedStage | null; where: string; since: string | null; late: boolean; explain: boolean; amount: number | null;
  /** T178: made for a subcontractor, until when we may bring it by his contract. */
  clock?: { text: string; tone: 'ok' | 'wait' | 'bad' | 'off'; due: string | null } | null;
  /** T371: said on the phone, already taken from the store; its exit is still to write. */
  taken?: boolean;
}
export interface NeedPage { items: NeedRow[]; total: number; page: number; size: number; open: number; late: number }
export interface NeedAct { kind: 'EXIT' | 'TRANSFER' | 'ORDER' | 'DAY' | 'WORD'; quantity: number | null; text: string | null; day: string | null; orderId: string | null; by: string; at: string; live: boolean }
export interface NeedStore { id: string; name: string; projectId: string | null; quantity: number }
export interface NeedMay { give: boolean; move: boolean; order: boolean; toBuy: boolean; plan: boolean; say: boolean; refuse: boolean; cancel: boolean; explain: boolean; decide: boolean }
export interface NeedDetail {
  row: NeedRow; note: string | null; article: string | null; itemId: string | null; item: string | null; left: number | null; draftId: string | null; endReason: string | null; explanation: string | null;
  explainBefore: string | null; photos: { id: string; proof: string }[]; voice: boolean; voiceErased?: boolean; acts: NeedAct[]; answers: NeedAnswer[]; stores: NeedStore[]; may: NeedMay; /** instead: the gérant may, in the place of the person asked. */
  visa: { instanceId: string; stepInstanceId: string; instead: boolean } | null;
}
export interface NewNeed {
  id: string; projectId: string; kind: NeedKind; what?: string | null; itemId?: string | null; resourceId?: string | null; quantity?: number | null; unit?: string | null; neededOn?: string | null;
  urgent?: boolean; articleId?: string | null; partyId?: string | null; note?: string | null; capturedAt: string; boxId?: string | null; amount?: number | null; voice?: string | null;
}
export interface NeedPromise { id: string; kind: NeedKind; what: string; quantity: number | null; words: string | null }

/** T164 (docs/modules/field/besoin.md): « J'ai besoin de… », /api/site-requests. The decision is a visa like any other, /api/processes. */
@Injectable({ providedIn: 'root' })
export class NeedApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/site-requests';

  list(params: Record<string, string | string[]>): Observable<NeedPage> { return this.http.get<NeedPage>(this.base, { params }); }
  export(params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  start(projectId: string): Observable<NeedStart> { return this.http.get<NeedStart>(`${this.base}/start`, { params: { projectId } }); }
  answers(ask: { projectId: string; itemId: string | null; quantity: number | null; partyId: string | null; kind?: NeedKind }): Observable<NeedAnswer[]> { return this.http.post<NeedAnswer[]>(`${this.base}/answers`, ask); }
  one(id: string): Observable<NeedDetail> { return this.http.get<NeedDetail>(`${this.base}/${id}`); }
  promised(projectId: string, day: string): Observable<NeedPromise[]> { return this.http.get<NeedPromise[]>(`${this.base}/promised`, { params: { projectId, day } }); }

  send(need: NewNeed, files: File[]): Observable<unknown> {
    const form = new FormData();
    form.append('request', new Blob([JSON.stringify(need)], { type: 'application/json' }));
    files.forEach(f => form.append('files', f, f.name));
    return this.http.post(this.base, form);
  }

  act(id: string, act: 'cancel' | 'explain' | 'give' | 'move' | 'to-buy' | 'plan' | 'say' | 'refuse', body: object = {}): Observable<unknown> { return this.http.post(`${this.base}/${id}/${act}`, body); }
  order(id: string, body: object): Observable<{ orderId: string }> { return this.http.post<{ orderId: string }>(`${this.base}/${id}/order`, body); }
  decide(visa: { instanceId: string; stepInstanceId: string }, yes: boolean, comment = ''): Observable<unknown> {
    return this.http.post(`/api/processes/${visa.instanceId}/steps/${visa.stepInstanceId}/${yes ? 'complete' : 'reject'}`, yes ? {} : { comment });
  }
}

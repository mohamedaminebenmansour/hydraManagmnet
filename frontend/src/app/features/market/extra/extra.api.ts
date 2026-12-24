import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T122 (docs/modules/market/travaux-en-plus.md). Mirrors tn.hydra.market.extra: every state, date and amount comes from the server. */
export type ExtraState = 'TO_PRICE' | 'TO_ASK' | 'LETTER' | 'WAITING' | 'ACCEPTED' | 'REFUSED' | 'DROPPED' | 'CANCELLED';
export interface ExtraChoice { id: string; label: string }
export interface ExtraArticle extends ExtraChoice { unit: string | null }
export interface ExtraStart { articles: ExtraArticle[]; teams: ExtraChoice[]; causes: ExtraChoice[]; askers: string[] }
export interface ExtraSettings { askDays: number; needPhoto: boolean }
export interface ExtraOptions { projects: ExtraChoice[]; causes: string[]; settings: ExtraSettings }

/** price and amount null: no price yet, or this person may not see it. ownPrice false: the price is the one of the article. */
export interface Extra {
  id: string; projectId: string; projectName: string; marketId: string | null; day: string; notedOn: string; causeId: string; cause: string; what: string; place: string | null; articleId: string | null;
  article: string | null; quantity: number; unit: string; askedBy: string | null; orderRef: string | null; partyId: string | null; party: string | null; note: string | null; price: number | null; ownPrice: boolean;
  amount: number | null; state: ExtraState; due: string; late: boolean; claimId: string | null; reason: string | null; author: string; files: string[]; version: number; canWrite: boolean; canFollow: boolean;
}
export interface NewExtra {
  id: string; projectId: string; day: string; causeId: string; what: string; place: string | null; articleId: string | null; quantity: number; unit: string; askedBy: string | null; orderRef: string | null;
  partyId: string | null; note: string | null; sure: boolean; version: number;
}
/** amount null: this person sees no price. */
export interface ExtraPage { rows: { items: Extra[]; total: number; page: number; size: number }; amount: number | null; withoutPrice: number }

type Params = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class ExtraApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/extra-works';

  list(params: Params): Observable<ExtraPage> { return this.http.get<ExtraPage>(this.base, { params }); }
  export(params: Params): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  options(): Observable<ExtraOptions> { return this.http.get<ExtraOptions>(`${this.base}/options`); }
  start(projectId: string): Observable<ExtraStart> { return this.http.get<ExtraStart>(`${this.base}/start`, { params: { projectId } }); }
  one(id: string): Observable<Extra> { return this.http.get<Extra>(`${this.base}/${id}`); }
  file(id: string, documentId: string): string { return `${this.base}/${id}/files/${documentId}`; }

  create(extra: NewExtra, files: readonly File[]): Observable<Extra> {
    const form = new FormData();
    form.append('extra', new Blob([JSON.stringify(extra)], { type: 'application/json' }));
    files.forEach(f => form.append('files', f, f.name));
    return this.http.post<Extra>(this.base, form);
  }
  change(extra: NewExtra): Observable<Extra> { return this.http.put<Extra>(`${this.base}/${extra.id}`, extra); }
  addFile(id: string, file: File, orderRef: string | null): Observable<Extra> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<Extra>(`${this.base}/${id}/files`, form, { params: orderRef ? { orderRef } : {} });
  }
  price(id: string, price: number | null, version: number): Observable<Extra> { return this.http.put<Extra>(`${this.base}/${id}/price`, { price, version }); }
  drop(id: string, reason: string, version: number): Observable<Extra> { return this.http.post<Extra>(`${this.base}/${id}/drop`, { reason, version }); }
  takeBack(id: string, version: number): Observable<Extra> { return this.http.post<Extra>(`${this.base}/${id}/take-back`, { version }); }
  cancel(id: string, reason: string, version: number): Observable<Extra> { return this.http.post<Extra>(`${this.base}/${id}/cancel`, { reason, version }); }
  saveSettings(s: ExtraSettings): Observable<void> { return this.http.put<void>(`${this.base}/settings`, s); }
}

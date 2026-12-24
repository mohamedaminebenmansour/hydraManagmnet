import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';

/** T135: mirrors tn.hydra.purchase.quote (docs/modules/purchase/devis.md). */
export type QuoteState = 'DRAFT' | 'CHECKED' | 'REPLACED' | 'CANCELLED';
export type Transport = 'INCLUDED' | 'EXTRA' | 'UNKNOWN';

export interface QuoteRow {
  id: string; number: string | null; quotedOn: string | null; validUntil: string | null; expired: boolean; supplierName: string; projectName: string; requestObject: string | null;
  state: QuoteState; transport: Transport; totalHt: number | null; lines: number; toLink: number; paper: boolean;
}
export interface QuotePage { items: QuoteRow[]; total: number; page: number; size: number; totalHt: number }

export interface QuoteLine {
  id: string; reference: string | null; words: string | null; itemId: string | null; itemName: string | null; itemUnit: string | null; factor: number | null; quantity: number | null;
  unit: string | null; unitPrice: number | null; discountPct: number | null; vatRate: number | null; printedTotal: number | null; totalHt: number | null;
}
/** line: its place on the paper, from 1; null = the total of the paper. */
export interface Gap { line: number | null; printed: number; calculated: number }

export interface Quote {
  id: string; projectId: string; projectName: string; supplierId: string; supplierName: string; supplierBlocked: string | null; requestId: string | null; requestObject: string | null;
  number: string | null; quotedOn: string | null; validUntil: string | null; expired: boolean; discountPct: number | null; transport: Transport; transportAmount: number | null;
  deliveryDays: number | null; paymentDays: number | null; printedTotal: number | null; totalHt: number | null; note: string | null; documentId: string | null; state: QuoteState;
  gapReason: string | null; cancelReason: string | null; replacesId: string | null; correctedBy: string | null; twin: string | null; checkedBy: string | null; version: number;
  mayWrite: boolean; lines: QuoteLine[]; gaps: Gap[];
}

export interface NamedItem { id: string; name: string; unit: string }
/** taught: a person linked this name before. Otherwise proposals, never applied alone. */
export interface NameMatch { taught: NamedItem | null; factor: number | null; proposals: NamedItem[] }
export interface Words { reference: string | null; words: string | null; unit: string | null }

export interface NeedRow { id: string; object: string; projectName: string; neededOn: string | null; state: 'OPEN' | 'CANCELLED'; items: number; quotes: number; drafts: number }
export interface NeedPage { items: NeedRow[]; total: number; page: number; size: number }
export interface NeedLine { id: string; itemId: string; item: string; unit: string; quantity: number }
export interface Need { id: string; object: string; projectId: string; projectName: string; neededOn: string | null; cancelled: boolean; version: number; lines: NeedLine[] }
export interface Cell { needId: string; price: number | null; cost: number | null; shortOf: number | null; cheapest: boolean }
export interface Offer {
  quoteId: string; supplier: string; number: string | null; validUntil: string | null; expired: boolean; deliveryDays: number | null; arrives: string | null; late: boolean;
  paymentDays: number | null; cells: Cell[]; goods: number; transport: number | null; total: number | null; missing: number; toLink: number; best: boolean;
}
export interface Split { parts: { quoteId: string; supplier: string; items: string[]; goods: number; transport: number }[]; total: number; saves: number }
export interface Compared { request: Need; columns: Offer[]; split: Split | null; drafts: { id: string; supplier: string; number: string | null }[] }

const LOOKS: Record<string, StatusLook> = {
  DRAFT: { label: 'Brouillon', icon: 'pi-pencil', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  CHECKED: { label: 'Vérifié', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  EXPIRED: { label: 'Expiré', icon: 'pi-clock', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  REPLACED: { label: 'Remplacé', icon: 'pi-history', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  CANCELLED: { label: 'Annulé', icon: 'pi-times-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  OPEN: { label: 'En cours', icon: 'pi-clock', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
};
export const quoteLook = (code: string): StatusLook => LOOKS[code] ?? LOOKS['CANCELLED'];

type Params = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class QuoteApi {
  private readonly http = inject(HttpClient);

  list(params: Params): Observable<QuotePage> { return this.http.get<QuotePage>('/api/quotes', { params }); }
  export(params: Params): Observable<Blob> { return this.http.get('/api/quotes/export', { params, responseType: 'blob' }); }
  one(id: string): Observable<Quote> { return this.http.get<Quote>(`/api/quotes/${id}`); }
  save(id: string | null, draft: unknown): Observable<Quote> { return id ? this.http.put<Quote>(`/api/quotes/${id}`, draft) : this.http.post<Quote>('/api/quotes', draft); }
  check(id: string, version: number, reason: string | null): Observable<Quote> { return this.http.post<Quote>(`/api/quotes/${id}/check`, { version, reason }); }
  correct(id: string): Observable<Quote> { return this.http.post<Quote>(`/api/quotes/${id}/correct`, {}); }
  cancel(id: string, version: number, reason: string): Observable<Quote> { return this.http.post<Quote>(`/api/quotes/${id}/cancel`, { version, reason }); }
  link(id: string, lineId: string, itemId: string, factor: number | null): Observable<Quote> { return this.http.put<Quote>(`/api/quotes/${id}/lines/${lineId}/item`, { itemId, factor }); }
  names(supplierId: string, lines: Words[]): Observable<NameMatch[]> { return this.http.post<NameMatch[]>('/api/quotes/names', { supplierId, lines }); }
  paper(id: string): Observable<Blob> { return this.http.get(`/api/quotes/${id}/paper`, { responseType: 'blob' }); }
  addPaper(id: string, file: File): Observable<Quote> {
    const body = new FormData();
    body.append('file', file);
    return this.http.post<Quote>(`/api/quotes/${id}/paper`, body);
  }

  needs(params: Params): Observable<NeedPage> { return this.http.get<NeedPage>('/api/price-requests', { params }); }
  exportNeeds(params: Params): Observable<Blob> { return this.http.get('/api/price-requests/export', { params, responseType: 'blob' }); }
  compare(id: string): Observable<Compared> { return this.http.get<Compared>(`/api/price-requests/${id}`); }
  exportCompare(id: string): Observable<Blob> { return this.http.get(`/api/price-requests/${id}/export`, { responseType: 'blob' }); }
  saveNeed(id: string | null, need: unknown): Observable<Compared> { return id ? this.http.put<Compared>(`/api/price-requests/${id}`, need) : this.http.post<Compared>('/api/price-requests', need); }
  cancelNeed(id: string, version: number): Observable<Compared> { return this.http.post<Compared>(`/api/price-requests/${id}/cancel`, { version }); }
}

import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { BoxState, CountBody, CountPage, CountResult, GapDecision, GapPage, SmallGaps } from '@app/core/models/cash-count.model';

type Params = Record<string, string | string[]>;

/** V1.4 — the cash box: /api/cash/pots/{id}/box, /counts, /gaps. Errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class CashCountService {
  private http = inject(HttpClient);

  box(potId: string): Observable<BoxState> {
    return this.http.get<BoxState>(`/api/cash/pots/${potId}/box`);
  }

  configure(potId: string, body: { floatAmount: number | null; countEveryDays: number | null }): Observable<BoxState> {
    return this.http.put<BoxState>(`/api/cash/pots/${potId}/box`, body);
  }

  count(potId: string, body: CountBody): Observable<CountResult> {
    return this.http.post<CountResult>(`/api/cash/pots/${potId}/counts`, body);
  }

  /** T99 (D224): the holder counts his own box, without the right to read the cash pages. */
  countMine(potId: string, body: CountBody): Observable<CountResult> {
    return this.http.post<CountResult>(`/api/my-cash-boxes/${potId}/counts`, body);
  }

  askSurprise(potId: string, userId: string | null, note: string | null): Observable<{ id: string }> {
    return this.http.post<{ id: string }>(`/api/cash/pots/${potId}/count-requests`, { userId, note });
  }

  counts(params: Params): Observable<CountPage> {
    return this.http.get<CountPage>('/api/cash/counts', { params });
  }

  exportCounts(params: Params): Observable<Blob> {
    return this.http.get('/api/cash/counts/export', { params, responseType: 'blob' });
  }

  sign(countId: string, agreed: boolean, note: string | null): Observable<void> {
    return this.http.post<void>(`/api/cash/counts/${countId}/sign`, { agreed, note });
  }

  cancel(countId: string): Observable<void> {
    return this.http.post<void>(`/api/cash/counts/${countId}/cancel`, {});
  }

  gaps(params: Params): Observable<GapPage> {
    return this.http.get<GapPage>('/api/cash/gaps', { params });
  }

  smallGaps(params: Params): Observable<SmallGaps> {
    return this.http.get<SmallGaps>('/api/cash/gaps/small', { params });
  }

  exportGaps(params: Params): Observable<Blob> {
    return this.http.get('/api/cash/gaps/export', { params, responseType: 'blob' });
  }

  explain(gapId: string, explanation: string): Observable<void> {
    return this.http.post<void>(`/api/cash/gaps/${gapId}/explain`, { explanation });
  }

  decide(gapId: string, body: { decision: GapDecision; note: string | null; chargedTo: string | null }): Observable<unknown> {
    return this.http.post(`/api/cash/gaps/${gapId}/decide`, body);
  }
}

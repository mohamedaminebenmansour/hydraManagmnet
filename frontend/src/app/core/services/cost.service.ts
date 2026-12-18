import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { CostKeyState, CostKind, CostOptions, CostPartPage, CostSummary, toRequest } from '@app/core/models/cost.model';

type Params = Record<string, string | string[]>;

/** V1.7 — /api/costs. Errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class CostService {
  private http = inject(HttpClient);

  summary(params: Params): Observable<CostSummary> {
    return this.http.get<CostSummary>('/api/costs/summary', { params });
  }

  exportSummary(params: Params): Observable<Blob> {
    return this.http.get('/api/costs/summary/export', { params, responseType: 'blob' });
  }

  parts(params: Params): Observable<CostPartPage> {
    return this.http.get<CostPartPage>('/api/costs/parts', { params });
  }

  exportParts(params: Params): Observable<Blob> {
    return this.http.get('/api/costs/parts/export', { params, responseType: 'blob' });
  }

  options(projectId: string): Observable<CostOptions> {
    return this.http.get<CostOptions>(`/api/costs/options/${projectId}`);
  }

  key(kind: CostKind, id: string): Observable<CostKeyState> {
    return this.http.get<CostKeyState>(`/api/costs/key/${kind}/${id}`);
  }

  saveKey(kind: CostKind, id: string, shares: ReturnType<typeof toRequest>): Observable<CostKeyState> {
    return this.http.put<CostKeyState>(`/api/costs/key/${kind}/${id}`, { shares });
  }
}

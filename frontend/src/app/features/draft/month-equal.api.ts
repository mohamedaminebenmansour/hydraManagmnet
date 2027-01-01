import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T412 (docs/modules/market/egal.md). Mirrors tn.hydra.draft.SiteEqual and Scales. */
export type EqualState = 'DIFFERENT' | 'UNKNOWN' | 'WAITS' | 'EQUAL';
export interface EqualRow {
  part: 'WORK' | 'MONEY' | 'RETENTION'; state: EqualState; contract: string | null; client: boolean; name: string; label: string; unit: string | null;
  /** Of the chantier, or asked by the papers; then on the papers, or paid. null: HYDRA does not know it, never 0. */
  left: number | null; right: number | null; gap: number | null; amount: number | null; why: string;
}
export interface EqualPage {
  sites: { id: string; name: string }[]; projectId: string | null; end: string; today: string; client: boolean; subs: boolean; toVerify: number;
  verdict: 'EQUAL' | 'DIFFERENT' | 'PARTLY' | 'NOTHING'; rows: EqualRow[];
}

@Injectable({ providedIn: 'root' })
export class MonthEqualApi {
  private readonly http = inject(HttpClient);
  page(projectId: string, end: string): Observable<EqualPage> { return this.http.get<EqualPage>('/api/month-equal', { params: { ...(projectId ? { projectId } : {}), ...(end ? { end } : {}) } }); }
  excel(projectId: string, end: string): Observable<Blob> { return this.http.get('/api/month-equal/export', { params: { projectId, end }, responseType: 'blob' }); }
}

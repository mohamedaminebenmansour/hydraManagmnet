import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T228: « La semaine », /api/site-week (docs/modules/field/semaine.md). Work, days and quantities; never an amount. */
export type WeekResult = 'DONE' | 'PART' | 'NOT';
export interface WeekChoice { id: string; name: string }
export interface WeekTask {
  id: string; what: string; articleId: string | null; teamId: string | null; contractId: string | null; who: string | null;
  /** One bit per day, Monday = 1. */
  days: number; quantity: number | null; uom: string | null;
  /** What the entries of the site say for this article, in the same unit. */
  written: number | null; missing: string | null; missingBy: string | null; missingByName: string | null; result: WeekResult | null; cause: string | null; resultBy: string | null;
  version: number; mayAnswer: boolean;
}
export interface WeekBlock { kind: 'MACHINE' | 'STOP' | 'REQUEST' | 'DELIVERY'; id: string; what: string; since: string | null; late: boolean }
export interface WeekPage {
  sites: WeekChoice[]; projectId: string | null; week: string; to: string; tasks: WeekTask[]; sees: WeekBlock[]; left: number; kept: { week: string; promised: number; kept: number }[];
  causes: { label: string; times: number }[]; mayWrite: boolean; teams: WeekChoice[]; contracts: WeekChoice[]; people: WeekChoice[]; articles: { id: string; label: string; unit: string | null }[]; causeList: string[];
}
export interface WeekWrite {
  id: string; projectId: string; week: string; what: string | null; articleId: string | null; teamId: string | null; contractId: string | null; days: number; quantity: number | null; uom: string | null;
  missing: string | null; missingBy: string | null; version: number | null;
}
export interface WeekToday { day: string; tasks: { projectId: string; site: string; week: string; what: string; who: string | null; missing: string | null }[]; empty: WeekChoice[] }

@Injectable({ providedIn: 'root' })
export class WeekApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/site-week';

  page(params: Record<string, string>): Observable<WeekPage> { return this.http.get<WeekPage>(this.base, { params }); }
  export(params: Record<string, string>): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  today(): Observable<WeekToday> { return this.http.get<WeekToday>(`${this.base}/today`); }
  save(body: WeekWrite): Observable<void> { return this.http.put<void>(`${this.base}/tasks`, body); }
  answer(t: WeekTask, result: WeekResult | null, cause: string | null): Observable<void> { return this.http.post<void>(`${this.base}/tasks/${t.id}/answer`, { result, cause, version: t.version }); }
  remove(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/tasks/${id}`); }
  copy(projectId: string, week: string): Observable<{ tasks: number }> { return this.http.post<{ tasks: number }>(`${this.base}/copy`, { projectId, week }); }
}

import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

/** F8: one month of the « Clôtures » page. */
export interface MonthState {
  month: string;          // 2026-03
  label: string;          // mars 2026
  closed: boolean;
  scope: 'COMPANY' | 'PROJECT' | null;
  closedAt: string | null;
  closedBy: string | null;
  reopenedAt: string | null;
  reopenedBy: string | null;
  reopenReason: string | null;
}

@Injectable({ providedIn: 'root' })
export class PeriodService {
  private http = inject(HttpClient);

  year(year: number, projectId: string | null): Observable<MonthState[]> {
    let params = new HttpParams().set('year', String(year));
    if (projectId) params = params.set('projectId', projectId);
    return this.http.get<MonthState[]>('/api/periods', { params });
  }

  /** forceReason: only the gérant may close with money in transit or unexplained bank lines (logged). */
  close(month: string, projectId: string | null, forceReason: string | null = null): Observable<MonthState> {
    return this.http.post<MonthState>('/api/periods/close', forceReason ? { month, projectId, forceReason } : { month, projectId });
  }

  reopen(month: string, projectId: string | null, reason: string): Observable<MonthState> {
    return this.http.post<MonthState>('/api/periods/reopen', { month, projectId, reason });
  }
}

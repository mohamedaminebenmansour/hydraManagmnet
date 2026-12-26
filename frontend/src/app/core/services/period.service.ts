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
  /** D220: not closed itself, but frozen by the close of this later month (label). */
  closedWith?: string | null;
}

/** V1.6: one control of the month. */
export interface MonthCheck { code: string; level: 'BLOCK' | 'REASON' | 'WARN'; message: string; count: number; target?: string | null }

/** T38 S3: one control of « Deux preuves » the day the month was closed. */
export interface MonthProof { code: string; question: string; lines: number; open: number; accepted: number; gap: number }

/** T207: at null = no file yet. */
export interface AccountantKnown { at: string | null; by: string | null; provisional: boolean; changed: number; toAsk: number }

export interface MonthReview {
  state: MonthState;
  canForce: boolean;
  blocks: MonthCheck[];
  warnings: MonthCheck[];
  pots: { id: string; name: string; type: string; opening: number; in: number; out: number; closing: number }[];
  overrides: { at: string; person: string | null; kind: string; subject: string | null; amount: number | null; reason: string | null }[];
  overrideCount: number;
  proofs?: MonthProof[];
  /** T42: the list of the day the month was closed, and why it was closed anyway. */
  missing?: { lines: string[]; reason: string | null } | null;
}

@Injectable({ providedIn: 'root' })
export class PeriodService {
  private http = inject(HttpClient);

  year(year: number, projectId: string | null): Observable<MonthState[]> {
    let params = new HttpParams().set('year', String(year));
    if (projectId) params = params.set('projectId', projectId);
    return this.http.get<MonthState[]>('/api/periods', { params });
  }

  /** V1.6: « Valider le mois » (PERIOD_CLOSE and CASH_READ). */
  review(month: string, projectId: string | null): Observable<MonthReview> {
    return this.http.get<MonthReview>('/api/periods/review', { params: projectId ? { month, projectId } : { month } });
  }

  exportReview(month: string, projectId: string | null): Observable<Blob> {
    return this.http.get('/api/periods/review/export', { params: projectId ? { month, projectId } : { month }, responseType: 'blob' });
  }

  /** T207: the last file of the accountant for this month, and what changed or is missing. */
  accountant(month: string): Observable<AccountantKnown> { return this.http.get<AccountantKnown>('/api/periods/accountant', { params: { month } }); }

  accountantFile(month: string): string { return `/api/periods/accountant/file?month=${encodeURIComponent(month)}`; }

  /** forceReason: only the gérant may close with money in transit or unexplained bank lines (logged); a control of the company may ask one too (T42). */
  close(month: string, projectId: string | null, forceReason: string | null = null): Observable<MonthState> {
    return this.http.post<MonthState>('/api/periods/close', forceReason ? { month, projectId, forceReason } : { month, projectId });
  }

  reopen(month: string, projectId: string | null, reason: string): Observable<MonthState> {
    return this.http.post<MonthState>('/api/periods/reopen', { month, projectId, reason });
  }
}

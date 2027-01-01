import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T380 (docs/modules/market/papiers-du-mois.md). Mirrors tn.hydra.draft.MonthPapers and tn.hydra.common.DraftPaper. */
export interface DraftLine { label: string; unit: string; before: number; take: number; after: number; price: number; amount: number }
export interface PaperRef { id: string; number: number; end: string }
export interface DraftPaper {
  id: string; client: boolean; name: string; reference: string; basis: 'HT' | 'TTC'; state: 'READY' | 'DRAFT' | 'NOTHING' | 'LATER';
  last: PaperRef | null; draft: PaperRef | null; lines: DraftLine[]; amount: number; missing: { text: string; stops: boolean }[];
  /** T431: what is left due to him today, TTC, without this draft; null for the client. */
  left?: number | null;
}
export interface MonthPapersPage {
  sites: { id: string; name: string }[]; projectId: string | null; end: string; today: string;
  /** The work said by the chantier until this day, that nobody accepted or refused. */
  toVerify: number; papers: DraftPaper[]; refused: { id: string; why: string }[];
}

@Injectable({ providedIn: 'root' })
export class MonthPapersApi {
  private readonly http = inject(HttpClient);
  page(projectId: string, end: string): Observable<MonthPapersPage> { return this.http.get<MonthPapersPage>('/api/month-papers', { params: { ...(projectId ? { projectId } : {}), ...(end ? { end } : {}) } }); }
  prepare(projectId: string, end: string, ids: string[]): Observable<MonthPapersPage> { return this.http.post<MonthPapersPage>('/api/month-papers', { projectId, end, ids }); }
}

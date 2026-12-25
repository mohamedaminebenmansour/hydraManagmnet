import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T117 (docs/modules/stock/sortie.md): the exits of the stores. */
export type ExitKind = 'WORK' | 'LOSS';
export interface ExitChoice { id: string; label: string }
/** projectId null: the central store, the form asks for which chantier. */
export interface ExitPlace { id: string; label: string; projectId: string | null }
export interface ExitItem { id: string; name: string; unit: string; inStock: number; followed?: boolean }
export interface ExitStart { items: ExitItem[]; articles: ExitChoice[]; teams: ExitChoice[]; causes: ExitChoice[]; receivers: string[] }
export interface NewExit {
  id: string; kind: ExitKind; locationId: string; projectId: string | null; day: string; lines: { itemId: string; quantity: number }[];
  articleId: string | null; wholeSite: boolean; partyId: string | null; receiver: string | null; causeId: string | null; note: string | null;
}
/** One line of an exit. cancelled: taken back since. */
export interface ExitRow {
  moveId: string; exitId: string; day: string; kind: ExitKind; projectId: string; projectName: string; location: string; item: string; quantity: number; unit: string;
  receiver: string | null; article: string | null; cause: string | null; note: string | null; author: string; cancelled: boolean; photos: string[];
}
export interface ExitPage { items: ExitRow[]; total: number; page: number; size: number; losses: number }

export interface ExitSaid { itemId: string; who: 'HE' | 'FREE' | 'DEDUCT' | 'ASK'; text: string }

@Injectable({ providedIn: 'root' })
export class StockExitApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/stock/exits';

  list(params: Record<string, string | string[]>): Observable<ExitPage> { return this.http.get<ExitPage>(this.base, { params }); }
  export(params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  places(): Observable<{ places: ExitPlace[]; projects: ExitChoice[] }> { return this.http.get<{ places: ExitPlace[]; projects: ExitChoice[] }>(`${this.base}/places`); }
  start(locationId: string, projectId: string | null): Observable<ExitStart> {
    return this.http.get<ExitStart>(`${this.base}/start`, { params: projectId ? { locationId, projectId } : { locationId } });
  }
  /** T165: what the contract of this subcontractor says of these articles; no amount. Empty without a table. */
  said(projectId: string, partyId: string, items: string[]): Observable<ExitSaid[]> { return this.http.get<ExitSaid[]>('/api/subcontracts/supply/said', { params: { projectId, partyId, items } }); }
  photo(documentId: string): string { return `${this.base}/photos/${documentId}`; }
  cancel(moveId: string, reason: string): Observable<unknown> { return this.http.post(`/api/stock/moves/${moveId}/reverse`, { reason }); }

  save(exit: NewExit, files: readonly File[]): Observable<void> {
    const form = new FormData();
    form.append('exit', new Blob([JSON.stringify(exit)], { type: 'application/json' }));
    files.forEach(f => form.append('files', f, f.name));
    return this.http.post<void>(this.base, form);
  }
}

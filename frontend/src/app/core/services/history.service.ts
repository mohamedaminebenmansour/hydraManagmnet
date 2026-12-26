import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T83 (`docs/modules/platform/historique.md`): the same names as RecordKind of the server. */
export type RecordKind = 'PROJECT' | 'TICKET' | 'DOCUMENT' | 'ORDER' | 'RECEIPT' | 'INVOICE' | 'OPERATION' | 'PARTY' | 'BOX' | 'BATCH' | 'CONTRACT' | 'MARKET'
  | 'STOP' | 'EXTRA' | 'SITE_TEST' | 'LETTER' | 'DATED_PAPER' | 'SITE_ENTRY' | 'SITE_DAY' | 'SITE_TEAM' | 'MACHINE' | 'SITE_REQUEST' | 'SITE_MESSAGE' | 'ITEM' | 'ITEM_FAMILY' | 'USER' | 'ROLE' | 'COMPANY' | 'CERTIFICATE';

/** Everything arrives ready to read: French words, names, dates and amounts written by the server. */
export interface HistoryChange { field: string; before: string | null; after: string | null }
export interface HistoryItem { action: string; target: string; changes: HistoryChange[] }
/** more: how many lines of this save are not listed. */
export interface HistorySave { at: string; userName: string; origin: string; reason: string | null; items: HistoryItem[]; more: number }
export interface HistoryPage { saves: HistorySave[]; hasMore: boolean }

@Injectable({ providedIn: 'root' })
export class HistoryService {
  private readonly http = inject(HttpClient);

  /** id: none for the company. */
  read(kind: RecordKind, id: string | null, page: number): Observable<HistoryPage> {
    return this.http.get<HistoryPage>(`/api/history/${kind}`, { params: id ? { id, page } : { page } });
  }
}

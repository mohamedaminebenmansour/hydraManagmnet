import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** NOBODY: no active person may act. YOU: the gérant. SHARED: several people may act, the item is counted once. */
export type BlockerKind = 'NOBODY' | 'YOU' | 'PERSON' | 'SHARED';

/** T60 (D196): one line of « Qui bloque quoi ». `key` names it in the address of its items. */
export interface BlockerGroup {
  key: string;
  kind: BlockerKind;
  name: string;
  /** Role of the approvals, or the absence. */
  note: string | null;
  count: number;
  late: number;
  oldest: string | null;
  amount: number | null;
}

export interface BlockerPage {
  items: BlockerGroup[];
  total: number;
  page: number;
  size: number;
  waiting: number;
  late: number;
  nobody: number;
  amount: number | null;
}

export interface BlockedItem {
  who: string;
  stepInstanceId: string;
  instanceId: string | null;
  projectId: string | null;
  projectName: string;
  subjectType: string;
  subjectId: string;
  subjectLabel: string | null;
  subjectAmount: number | null;
  stepName: string;
  startedAt: string | null;
  late: boolean;
  /** For an item that nobody may do: the reason. */
  why: string | null;
}

export interface BlockedItemPage {
  group: BlockerGroup | null;
  items: BlockedItem[];
  total: number;
  page: number;
  size: number;
}

type Params = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class BlockersService {
  private readonly http = inject(HttpClient);

  people(params: Params): Observable<BlockerPage> { return this.http.get<BlockerPage>('/api/blockers', { params }); }

  items(who: string, params: Params): Observable<BlockedItemPage> {
    return this.http.get<BlockedItemPage>('/api/blockers/items', { params: { ...params, who } });
  }

  export(params: Params): Observable<Blob> { return this.http.get('/api/blockers/export', { params, responseType: 'blob' }); }
}

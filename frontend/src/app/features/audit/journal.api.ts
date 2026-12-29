import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ListPage, ListParams } from '@app/shared/list/list-state';

export interface JournalLine { id: number; createdAt: string; userId: string | null; userFullName: string | null; action: string; entityType: string; details: string | null; changes?: string[]; closed?: boolean }

@Injectable({ providedIn: 'root' })
export class JournalApi {
  private readonly http = inject(HttpClient);

  read(params: ListParams): Observable<ListPage<JournalLine>> { return this.http.get<ListPage<JournalLine>>('/api/audit/journal', { params }); }
  excel(params: ListParams): Observable<Blob> { return this.http.get('/api/audit/journal/export', { params, responseType: 'blob' }); }
  choices(): Observable<{ actions: string[]; entityTypes: string[] }> { return this.http.get<{ actions: string[]; entityTypes: string[] }>('/api/audit/filters'); }
}

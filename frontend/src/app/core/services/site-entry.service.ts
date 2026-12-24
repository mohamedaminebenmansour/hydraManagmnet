import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { ControlPoint } from './control.service';
import { Observable } from 'rxjs';
import { AcceptBody, Choice, EntryOptions, NewEntry, SiteEntryDetail, SiteEntryPage } from '@app/core/models/site-entry.model';
import type { Refusal } from '@app/shared/refusal.component';

type Params = Record<string, string | string[]>;
const API = '/api/field-entries';

/** V1.8 — /api/field-entries. Errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class SiteEntryService {
  private http = inject(HttpClient);

  list(params: Params): Observable<SiteEntryPage> {
    return this.http.get<SiteEntryPage>(API, { params });
  }

  export(params: Params): Observable<Blob> {
    return this.http.get(`${API}/export`, { params, responseType: 'blob' });
  }

  projects(): Observable<Choice[]> {
    return this.http.get<Choice[]>(`${API}/projects`);
  }

  create(entry: NewEntry, files: File[]): Observable<SiteEntryDetail> {
    const form = new FormData();
    form.append('entry', new Blob([JSON.stringify(entry)], { type: 'application/json' }));
    files.forEach(f => form.append('files', f, f.name));
    return this.http.post<SiteEntryDetail>(API, form);
  }

  detail(id: string): Observable<SiteEntryDetail> {
    return this.http.get<SiteEntryDetail>(`${API}/${id}`);
  }

  options(id: string): Observable<EntryOptions> {
    return this.http.get<EntryOptions>(`${API}/${id}/options`);
  }

  /** What the company's checks say of this decision; writes nothing. */
  check(id: string, body: AcceptBody): Observable<ControlPoint[]> {
    return this.http.post<ControlPoint[]>(`${API}/${id}/check`, body);
  }

  accept(id: string, body: AcceptBody): Observable<SiteEntryDetail> {
    return this.http.post<SiteEntryDetail>(`${API}/${id}/accept`, body);
  }

  refuse(id: string, answer: Refusal): Observable<SiteEntryDetail> {
    return this.http.post<SiteEntryDetail>(`${API}/${id}/refuse`, answer);
  }
}

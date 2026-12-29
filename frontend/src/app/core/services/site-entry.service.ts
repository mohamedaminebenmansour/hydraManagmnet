import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { ControlPoint } from './control.service';
import { Observable, map } from 'rxjs';
import { AcceptBody, Choice, EntryOptions, NewEntry, PaperKind, PaperOrigin, SiteEntryDetail, SiteEntryPage } from '@app/core/models/site-entry.model';
import type { Refusal } from '@app/shared/refusal.component';

type Params = Record<string, string | string[]>;
const API = '/api/field-entries';

/** The tax the office form would keep on the same payment. why: nothing is kept, and here is why. */
export interface SiteTax { name: string; why: string | null; settled: number; amount: number; net: number; }

/** V1.8 — /api/field-entries. Errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class SiteEntryService {
  private http = inject(HttpClient);

  list(params: Params): Observable<SiteEntryPage> {
    return this.http.get<SiteEntryPage>(API, { params });
  }

  tax(payment: Params): Observable<SiteTax | null> {
    return this.http.get<{ withholding: SiteTax | null }>('/api/cash/operations/check', { params: payment }).pipe(map(p => p.withholding));
  }

  export(params: Params): Observable<Blob> {
    return this.http.get(`${API}/export`, { params, responseType: 'blob' });
  }

  /** paper: the chantiers where this person may hand in a paper; being on the chantier is enough. */
  projects(paper = false): Observable<Choice[]> {
    return this.http.get<Choice[]>(`${API}/projects`, paper ? { params: { paper: 'true' } } : {});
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
  /** T338: « Vouliez-vous dire 20 TND ? », while the amount is typed. */
  amount(projectId: string, amount: number): Observable<ControlPoint[]> { return this.http.get<ControlPoint[]>(`${API}/amount`, { params: { projectId, amount } }); }

  check(id: string, body: AcceptBody): Observable<ControlPoint[]> {
    return this.http.post<ControlPoint[]>(`${API}/${id}/check`, body);
  }

  accept(id: string, body: AcceptBody): Observable<SiteEntryDetail> {
    return this.http.post<SiteEntryDetail>(`${API}/${id}/accept`, body);
  }

  /** T148: « Ce n'est pas le bon type ». The paper then goes to who can use it. */
  paperKind(id: string, kind: PaperKind): Observable<void> {
    return this.http.post<void>(`${API}/${id}/paper-kind`, { kind });
  }

  /** The papers an invoice comes from. */
  ofInvoice(id: string): Observable<PaperOrigin[]> {
    return this.http.get<PaperOrigin[]>(`${API}/of-invoice/${id}`);
  }

  /** T292: the accepted quantity counts no more. Answers the cancellation. */
  cancel(id: string, reason: string): Observable<SiteEntryDetail> { return this.http.post<SiteEntryDetail>(`${API}/${id}/cancel`, { reason }); }

  refuse(id: string, answer: Refusal): Observable<SiteEntryDetail> {
    return this.http.post<SiteEntryDetail>(`${API}/${id}/refuse`, answer);
  }
}

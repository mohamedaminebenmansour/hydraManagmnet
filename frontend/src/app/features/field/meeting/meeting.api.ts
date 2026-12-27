import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T229: « Réunion de chantier », /api/site-meetings (docs/modules/field/reunion.md). */
export interface Choice { id: string; name: string }
export interface Decision { id: string; heldOn: string; what: string; who: string; dueOn: string | null; state: string; done: boolean; late: boolean; ticketId: string | null; mayClose: boolean }
export interface MeetingPage {
  sites: Choice[]; projectId: string | null; day: string; today: string; meeting: { id: string; heldOn: string; present: string | null; notes: string | null; version: number } | null;
  decisions: Decision[]; before: Decision[];
  /** null: this person does not read the tasks. */
  problems: { id: string; type: string; title: string; who: string | null; dueOn: string | null; late: boolean }[] | null;
  problemCount: number; past: { id: string; heldOn: string; decisions: number }[]; people: Choice[]; mayWrite: boolean;
}
export interface NewDecision { id: string; projectId: string; heldOn: string; what: string; userId: string | null; outside: string | null; dueOn: string | null }

@Injectable({ providedIn: 'root' })
export class MeetingApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/site-meetings';

  page(params: Record<string, string>): Observable<MeetingPage> { return this.http.get<MeetingPage>(this.base, { params }); }
  export(projectId: string): Observable<Blob> { return this.http.get(`${this.base}/export`, { params: { projectId }, responseType: 'blob' }); }
  save(projectId: string, heldOn: string, present: string, notes: string, version: number | null): Observable<void> { return this.http.put<void>(this.base, { projectId, heldOn, present, notes, version }); }
  decide(body: NewDecision): Observable<void> { return this.http.post<void>(`${this.base}/decisions`, body); }
  done(id: string, done: boolean): Observable<void> { return this.http.post<void>(`${this.base}/decisions/${id}/done`, { done }); }
}

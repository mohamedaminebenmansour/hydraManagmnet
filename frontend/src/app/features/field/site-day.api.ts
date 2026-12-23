import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { Choice, EntryArticle } from '@app/core/models/site-entry.model';

/** T59: « Fiches du jour », /api/site-days. Hours and quantities; an amount only in the list of trades and machines, for who sees the costs. */
export type DayKind = 'PEOPLE' | 'MACHINE';
export type Idle = 'BREAKDOWN' | 'WAITING' | 'RAIN';

export interface DayLine { kind: DayKind; resourceId: string; name: string; quantity: number; hours: number; idleReason: Idle | null; articleId: string | null; article: string | null }
export interface DayWork { entryId: string; article: string | null; quantity: number | null; uom: string | null; status: 'PENDING' | 'ACCEPTED' | 'REFUSED' }
export interface DayRow {
  id: string; projectId: string; projectName: string; day: string; authorName: string; note: string | null; version: number; people: number; peopleHours: number;
  machines: number; machineHours: number; idle: number; articles: string | null; canChange: boolean;
}
export interface DayPage { items: DayRow[]; total: number; page: number; size: number; peopleHours: number; machineHours: number }
export interface DaySheet { day: DayRow; lines: DayLine[]; works: DayWork[] }
export interface DayStart { today: DaySheet | null; before: DaySheet | null; resources: { id: string; kind: DayKind; name: string }[]; articles: EntryArticle[] }
export interface DayStory {
  projectId: string; projectName: string; day: string; sheet: DaySheet | null; works: DayWork[]; photos: { url: string; title: string }[];
  /** null: this person does not see the stock. */
  deliveries: { id: string; reference: string | null; supplier: string | null; items: string | null }[] | null;
  stops: { id: string; cause: string; from: string; to: string | null; place: string | null }[];
}
export interface NewDay {
  id: string; projectId: string; day: string; note: string | null; version: number | null;
  lines: { kind: DayKind; name: string; quantity: number; hours: number; idleReason: Idle | null; articleId: string | null }[];
  works: { id: string; articleId: string | null; quantity: number; uom: string | null }[];
}
export interface SiteResource { id: string; kind: DayKind; name: string; hourCost: number | null; sheets: number }

/** A sheet written without network, kept on this phone until it is sent. */
export interface Kept { projectName: string; sheet: NewDay }

export const IDLES: { value: Idle; label: string }[] = [{ value: 'BREAKDOWN', label: 'En panne' }, { value: 'WAITING', label: 'En attente' }, { value: 'RAIN', label: 'Pluie' }];

@Injectable({ providedIn: 'root' })
export class SiteDayApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly base = '/api/site-days';

  /** The sheet not sent yet, of the person signed in. */
  readonly kept = signal<Kept | null>(null);

  list(params: Record<string, string | string[]>): Observable<DayPage> { return this.http.get<DayPage>(this.base, { params }); }
  export(params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  projects(): Observable<Choice[]> { return this.http.get<Choice[]>('/api/field-entries/projects'); }
  start(projectId: string, day: string): Observable<DayStart> { return this.http.get<DayStart>(`${this.base}/start`, { params: { projectId, day } }); }
  story(projectId: string, day: string): Observable<DayStory> { return this.http.get<DayStory>(`${this.base}/day`, { params: { projectId, day } }); }
  resources(): Observable<SiteResource[]> { return this.http.get<SiteResource[]>(`${this.base}/resources`); }
  changeResource(id: string, body: { name: string; hourCost: number | null; from: string; archived: boolean }): Observable<void> { return this.http.put<void>(`${this.base}/resources/${id}`, body); }

  save(sheet: NewDay, files: File[]): Observable<{ sheet: DaySheet; said: string[] }> {
    const form = new FormData();
    form.append('sheet', new Blob([JSON.stringify(sheet)], { type: 'application/json' }));
    files.forEach(f => form.append('files', f, f.name));
    return this.http.post<{ sheet: DaySheet; said: string[] }>(this.base, form);
  }

  readKept(): void {
    try { this.kept.set(JSON.parse(localStorage.getItem(this.key()) ?? 'null') as Kept | null); } catch { this.kept.set(null); }
  }

  keep(k: Kept | null): void {
    try {
      if (k) localStorage.setItem(this.key(), JSON.stringify(k)); else localStorage.removeItem(this.key());
    } catch { /* no room on this phone: the form stays open with what is typed */ }
    this.kept.set(k);
  }

  private key(): string { return `hydra.fiche.${this.auth.me()?.id ?? ''}`; }
}

import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type MeasureCode = 'DAYS' | 'HEARD' | 'ANSWERED' | 'DECIDED' | 'REFUSED' | 'TROUBLE';
/** limit: a part of a hundred. atMost: not to be passed. more: days without an entry, or reasons. */
export interface Measure { code: MeasureCode; done: number; total: number; limit: number; atMost: boolean; state: 'OK' | 'WATCH' | 'NONE'; more: string[] }
export interface TrialMonth { month: string; payments: number; hydra: number; excel: number; same: boolean }
export interface TrialLimits { daysMin: number; heardMin: number; answeredMin: number; decidedMin: number; refusedMax: number }
/** T197: messages of the chantier by door. A count, never a mark. */
export interface TrialDoors { said: number; whatsapp: number; calls: number }
export interface TrialPage { from: string; to: string; measures: Measure[]; doors: TrialDoors; twice: TrialMonth[]; limits: TrialLimits }
export interface ArabicRead { read: boolean; by: string | null; at: string | null }

export type TroubleKind = 'STOPS' | 'WRONG' | 'SLOW' | 'UNCLEAR' | 'IDEA';
export interface Trouble {
  id: string; page: string; pageName: string | null; width: number | null; front: string | null; server: string; words: string | null; voice: boolean; voiceErased?: boolean; by: string; at: string;
  kind: TroubleKind | null; answer: string | null; doneAt: string | null;
}
export interface TroublePage { items: Trouble[]; total: number; page: number; size: number; open: number }
/** voice: base64, without its header. */
export interface NewTrouble { id: string; page: string; pageName: string | null; width: number; front: string | null; words: string | null; voice: string | null }

@Injectable({ providedIn: 'root' })
export class TrialApi {
  private readonly http = inject(HttpClient);

  page(projectId: string, from: string, to: string): Observable<TrialPage> { return this.http.get<TrialPage>('/api/trial', { params: { projectId, from, to } }); }
  limits(l: TrialLimits): Observable<void> { return this.http.put<void>('/api/trial/limits', l); }
  arabic(): Observable<ArabicRead> { return this.http.get<ArabicRead>('/api/trial/arabic'); }
  arabicRead(read: boolean): Observable<void> { return this.http.put<void>('/api/trial/arabic', { read }); }

  say(t: NewTrouble): Observable<void> { return this.http.post<void>('/api/troubles', t); }
  mine(): Observable<Trouble[]> { return this.http.get<Trouble[]>('/api/troubles/mine'); }
  troubles(state: 'OPEN' | 'DONE', page: number): Observable<TroublePage> { return this.http.get<TroublePage>('/api/troubles', { params: { state, page } }); }
  answer(id: string, kind: TroubleKind | null, answer: string | null, done: boolean): Observable<void> { return this.http.put<void>(`/api/troubles/${id}`, { kind, answer, done }); }
  support(): Observable<{ count: number; text: string }> { return this.http.get<{ count: number; text: string }>('/api/troubles/support'); }
}

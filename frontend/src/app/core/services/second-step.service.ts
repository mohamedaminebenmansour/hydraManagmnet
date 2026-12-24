import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T121: the sign-in in two steps (`docs/modules/user/connexion-deux-etapes.md`). */
export interface SecondStepState { on: boolean; since: string | null; codesLeft: number; required: boolean; deviceDays: number }
/** rows: the squares of the QR image, « 0110… » per line. address opens the application on the phone itself. */
export interface SecondStepStart { secret: string; address: string; rows: string[] }
export type Who = 'NOBODY' | 'SENSITIVE' | 'ALL';
export interface SecondStepPerson { id: string; name: string; on: boolean; required: boolean; canReset: boolean }
export interface SecondStepRule { who: Who; deviceDays: number; people: SecondStepPerson[] }

@Injectable({ providedIn: 'root' })
export class SecondStepService {
  private readonly http = inject(HttpClient);
  private readonly mine = '/api/me/second-step';

  state(): Observable<SecondStepState> { return this.http.get<SecondStepState>(this.mine); }
  start(password: string): Observable<SecondStepStart> { return this.http.post<SecondStepStart>(`${this.mine}/start`, { password }); }
  confirm(code: string): Observable<{ codes: string[] }> { return this.http.post<{ codes: string[] }>(`${this.mine}/confirm`, { code }); }
  newCodes(code: string): Observable<{ codes: string[] }> { return this.http.post<{ codes: string[] }>(`${this.mine}/codes`, { code }); }
  stop(code: string): Observable<void> { return this.http.post<void>(`${this.mine}/stop`, { code }); }
  rule(): Observable<SecondStepRule> { return this.http.get<SecondStepRule>('/api/second-step/rule'); }
  change(who: Who, deviceDays: number): Observable<SecondStepRule> { return this.http.put<SecondStepRule>('/api/second-step/rule', { who, deviceDays }); }
  reset(person: string): Observable<void> { return this.http.post<void>(`/api/second-step/people/${person}/reset`, {}); }
}

/** The dark squares as one drawing: « M x y h1v1h-1z » each. */
export const squares = (rows: string[]): string =>
  rows.map((r, y) => [...r].map((c, x) => (c === '1' ? `M${x} ${y}h1v1h-1z` : '')).join('')).join('');

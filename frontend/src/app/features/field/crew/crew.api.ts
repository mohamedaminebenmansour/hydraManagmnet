import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import type { Idle } from '../site-day.api';

/** « Pointage » (docs/modules/field/pointage.md), /api/crew: the sheets of the day read by month. */
export interface CrewDay { day: string; sheets: number; people: number; missing: boolean }
export interface CrewCell { day: string; people: number; hours: number; idle: number }
export interface CrewRow { name: string; team: string | null; cells: CrewCell[]; personDays: number; hours: number }
export interface CrewMonth {
  sites: { id: string; name: string }[]; projectId: string | null; month: string; days: CrewDay[]; rows: CrewRow[]; personDays: number; hours: number; missing: number;
}

export type CrewMark = 'PRESENT' | 'HALF' | 'ABSENT';
/** One of our own employees on a sheet: a name, a trade, never more (D313). */
export interface CrewWorker { id?: string; name: string; trade: string; mark: CrewMark; hours: number; articleId?: string | null; idleReason?: Idle | null }
export interface CrewPerson { id: string; name: string; trade: string; archived: boolean; lastDay: string | null; lastSite: string | null; version: number }
export interface CrewPeople { on: boolean; canSwitch: boolean; canWrite: boolean; items: CrewPerson[]; total: number; page: number; size: number }

/** came: there, and no work that day (rain, breakdown, waiting). */
export interface CrewMarkDay { day: string; days: number; hours: number; came?: boolean }
export interface CrewPersonRow { id: string; name: string; trade: string; marks: CrewMarkDay[]; days: number; halves: number; absences: number; hours: number; came?: number }
export interface CrewPersons { on: boolean; items: CrewPersonRow[]; total: number; page: number; size: number; days: number; absences: number; hours: number }
export interface CrewWeek { from: string; to: string; sheets: number; missing: number; checkedBy: string | null; checkedAt: string | null; changed: string[]; mayCheck: boolean }

export interface CrewImport { added: number; known: number; wrong: { line: number; name: string; why: string }[] }
/** T353: a subcontractor on one day. unseen: planned that day, a sheet exists, nobody of his is written. */
export interface OtherTeam { name: string; people: number; hours: number; machines: number; unseen: boolean }
export interface CrewYesterdaySite { projectId: string; name: string; written: boolean; people: number; hours: number; article: string | null; quantity: number | null; uom: string | null; others: number; teams?: OtherTeam[] }
export interface CrewYesterday { day: string; total: number; missing: number; sites: CrewYesterdaySite[] }

@Injectable({ providedIn: 'root' })
export class CrewApi {
  private readonly http = inject(HttpClient);
  month(params: Record<string, string>): Observable<CrewMonth> { return this.http.get<CrewMonth>('/api/crew/month', { params }); }
  export(params: Record<string, string>): Observable<Blob> { return this.http.get('/api/crew/month/export', { params, responseType: 'blob' }); }
  persons(params: Record<string, string>): Observable<CrewPersons> { return this.http.get<CrewPersons>('/api/crew/month/people', { params }); }
  exportPersons(params: Record<string, string>): Observable<Blob> { return this.http.get('/api/crew/month/people/export', { params, responseType: 'blob' }); }
  yesterday(): Observable<CrewYesterday> { return this.http.get<CrewYesterday>('/api/crew/yesterday'); }
  weeks(params: Record<string, string>): Observable<CrewWeek[]> { return this.http.get<CrewWeek[]>('/api/crew/weeks', { params }); }
  checkWeek(projectId: string, week: string): Observable<void> { return this.http.post<void>('/api/crew/weeks', { projectId, week }); }
  people(params: Record<string, string>): Observable<CrewPeople> { return this.http.get<CrewPeople>('/api/crew/people', { params }); }
  switchNames(on: boolean, told: boolean): Observable<void> { return this.http.put<void>('/api/crew/names', { on, told }); }
  savePerson(id: string | null, body: { name: string; trade: string; archived: boolean; version: number | null }): Observable<void> {
    return id ? this.http.put<void>(`/api/crew/people/${id}`, body) : this.http.post<void>('/api/crew/people', body);
  }
  /** T226: save false = only say what would happen. */
  many(lines: { name: string; trade: string }[], save: boolean): Observable<CrewImport> { return this.http.post<CrewImport>('/api/crew/people/many', { lines, save }); }
  erase(id: string): Observable<void> { return this.http.post<void>(`/api/crew/people/${id}/erase`, {}); }
}

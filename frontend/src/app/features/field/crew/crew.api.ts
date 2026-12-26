import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** « Pointage » (docs/modules/field/pointage.md), /api/crew: the sheets of the day read by month. */
export interface CrewDay { day: string; sheets: number; people: number; missing: boolean }
export interface CrewCell { day: string; people: number; hours: number; idle: number }
export interface CrewRow { name: string; team: string | null; cells: CrewCell[]; personDays: number; hours: number }
export interface CrewMonth {
  sites: { id: string; name: string }[]; projectId: string | null; month: string; days: CrewDay[]; rows: CrewRow[]; personDays: number; hours: number; missing: number;
}

@Injectable({ providedIn: 'root' })
export class CrewApi {
  private readonly http = inject(HttpClient);
  month(params: Record<string, string>): Observable<CrewMonth> { return this.http.get<CrewMonth>('/api/crew/month', { params }); }
  export(params: Record<string, string>): Observable<Blob> { return this.http.get('/api/crew/month/export', { params, responseType: 'blob' }); }
}

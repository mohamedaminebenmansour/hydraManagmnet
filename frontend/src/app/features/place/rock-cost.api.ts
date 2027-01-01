import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import type { Idle } from '../field/site-day.api';

export type RockDayKind = 'ROCK' | 'EARTH' | 'MIXED' | 'UNSAID' | 'NO_METRES';
/** null = nobody said it, never 0. hoursDays, fuelDays: on how many days it was said, the fuel for every machine. */
export interface RockSide { kind: RockDayKind; days: number; metres: number; perDay: number | null; hours: number | null; hoursDays: number; hoursPerMetre: number | null; fuel: number | null; fuelDays: number; litresPerMetre: number | null }
export interface RockMachine { name: string; count: number; hours: number; fuel: number | null; idle: Idle | null; article: string | null; counted: boolean }
export interface RockDug { line: string; where: string; kind: 'ROCK' | 'EARTH' | null; metres: number }
export interface RockDay { day: string; kind: RockDayKind; rock: number; earth: number; unsaid: number; hours: number | null; fuel: number | null; noFuel: number; sheet: boolean; dug: RockDug[]; machines: RockMachine[] }
export interface RockCostPage { months: string[]; month: string | null; sides: RockSide[]; days: RockDay[]; noDay: { rock: number; earth: number; unsaid: number } | null }

/** T402 (docs/modules/line/cout-du-rocher.md). month: 2026-12, or empty for all the chantier. */
@Injectable({ providedIn: 'root' })
export class RockCostApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/places/rocks/cost';
  read(projectId: string, month: string): Observable<RockCostPage> { return this.http.get<RockCostPage>(this.base, { params: asked(projectId, month) }); }
  excel(projectId: string, month: string): Observable<Blob> { return this.http.get(`${this.base}/export`, { params: asked(projectId, month), responseType: 'blob' }); }
}

function asked(projectId: string, month: string): Record<string, string> { return month ? { projectId, month } : { projectId }; }

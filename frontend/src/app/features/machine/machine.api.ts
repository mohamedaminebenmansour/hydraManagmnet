import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { dateText } from '@app/shared/forms/date-text';
import { qty } from '@app/features/field/site-day-words';

export interface Site { id: string; name: string }
export interface Breakdown {
  id: string; projectId: string | null; site: string | null; from: string; what: string | null; photo: boolean; by: string | null; missing: string | null;
  repairedOn: string | null; repair: string | null; repairedBy: string | null; days: number; seen: boolean; mayRepair: boolean;
}
export interface MachineRow {
  id: string; name: string; origin: 'OWN' | 'HIRED' | null; supplier: string | null; site: string | null; lastDay: string | null; hours: number; down: Breakdown | null;
  noted: string | null; notedSite: string | null; litresPerHour?: number | null;
}
export interface MachinePage { machines: MachineRow[]; sites: Site[]; mayRepair: boolean }
export interface MachineDay { day: string; projectId: string; site: string; hours: number | null; idle: string | null; litres: number | null; drivers: string | null; lentTo: string | null }
export type PaperKind = 'FACTURE' | 'MOVEMENT';
export type PaperWhat = 'RENT' | 'REPAIR' | 'FUEL' | 'OTHER';
export interface MachineExpense { kind: PaperKind; id: string; reference: string | null; day: string; supplier: string | null; what: PaperWhat; hours: number | null; amount: number }
export interface MachineMoney {
  cost: number; rent: number; repair: number; fuel: number; other: number; calculated: number | null; unpriced: number; papers: MachineExpense[]; hidden: number;
}
export interface MachineYear {
  machine: MachineRow; year: number; litres: number; lent: number; daysWorked: number; daysDown: number; breakdowns: Breakdown[]; days: MachineDay[]; money: MachineMoney | null; sites: Site[];
}
export interface PaperLine { machineId: string; what: PaperWhat; hours: number | null; from: string | null; to: string | null; amount: number | null }
export interface NamedMachine extends PaperLine { name: string; sheets: number | null; gap: number | null }
export interface PaperCard { lines: NamedMachine[]; machines: { id: string; name: string; hiredHere: boolean }[]; canWrite: boolean; frozen: boolean }

export const WHAT: Record<PaperWhat, string> = { RENT: 'Location', REPAIR: 'Réparation, pièces', FUEL: 'Carburant', OTHER: 'Autre' };

export function days(n: number): string { return n === 0 ? 'depuis aujourd\'hui' : `depuis ${n} jour${n > 1 ? 's' : ''}`; }

/** « À nous », « Loué à FRN-A ». */
export function owner(m: MachineRow): string { return m.origin === 'HIRED' ? 'Loué' + (m.supplier ? ' à ' + m.supplier : '') : m.origin === 'OWN' ? 'À nous' : 'À nous ou loué : pas dit'; }

/** « Réparé le 05/12, arrêté 3 jours ». */
export function ended(b: Breakdown): string {
  return `Réparé le ${dateText(b.repairedOn!)}` + (b.days ? `, arrêté ${b.days} jour${b.days > 1 ? 's' : ''}` : ', le jour même');
}

/** The hours of the renter against ours, in one sentence. Nothing when no hour is written. */
export function hoursLine(l: NamedMachine): string {
  if (l.hours === null) return '';
  const base = `${qty(l.hours)} h du ${dateText(l.from!)} au ${dateText(l.to!)}`;
  return l.gap === null ? base : `${base}. Sur les fiches : ${qty(l.sheets ?? 0)} h. ` + (l.gap > 0 ? `${qty(l.gap)} h à expliquer.` : 'C\'est d\'accord.');
}

@Injectable({ providedIn: 'root' })
export class MachineApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/machines';

  page(): Observable<MachinePage> { return this.http.get<MachinePage>(this.base); }
  one(id: string, year: number | null): Observable<MachineYear> { return this.http.get<MachineYear>(`${this.base}/${id}`, { params: year ? { year } : {} }); }
  report(body: { id: string; machineId: string; projectId: string; day: string; what: string }, photo: File | undefined): Observable<void> {
    const form = new FormData();
    form.append('breakdown', new Blob([JSON.stringify(body)], { type: 'application/json' }));
    if (photo) form.append('photo', photo, photo.name);
    return this.http.post<void>(`${this.base}/breakdowns`, form);
  }
  missing(id: string, missing: string): Observable<void> { return this.http.post<void>(`${this.base}/breakdowns/${id}/missing`, { missing }); }
  repaired(id: string, day: string, repair: string): Observable<void> { return this.http.post<void>(`${this.base}/breakdowns/${id}/repaired`, { day, repair }); }
  photo(id: string): string { return `${this.base}/breakdowns/${id}/photo`; }
  paper(kind: PaperKind, id: string): Observable<PaperCard> { return this.http.get<PaperCard>(`${this.base}/papers/${kind}/${id}`); }
  name(kind: PaperKind, id: string, lines: PaperLine[]): Observable<PaperCard> { return this.http.put<PaperCard>(`${this.base}/papers/${kind}/${id}`, lines); }
}

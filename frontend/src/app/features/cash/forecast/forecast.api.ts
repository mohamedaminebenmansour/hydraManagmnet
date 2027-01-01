import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** T31 (docs/modules/cash/prevision-13-semaines.md): mirrors tn.hydra.cash.forecast. Dates are ISO days (Tunis). */
export type Source = 'FACTURE' | 'SUBCONTRACT' | 'ORDER' | 'CIRCUIT' | 'DATED' | 'CLIENT' | 'GUARANTEE' | 'TAX' | 'TYPED';
export type LowState = 'OK' | 'NEAR' | 'BELOW';

export interface ForecastLine {
  date: string; week: number; source: Source; label: string; who: string | null; in: number | null; out: number | null;
  late: boolean; assumed: boolean; noAmount: boolean; refId: string | null;
  /** PV11: names the line in a trial; movable: another date may be tried; movedFrom: its real date, in a trial only. */
  key: string; movable: boolean; movedFrom: string | null;
  /** T65: how the date of client money was found. */
  rule?: string | null;
}

/** T65 (AA4): client money still to come without a date, and why. In no week. */
export interface Undated { marketId: string; label: string; who: string; amount: number; why: string }

/** end: null without a start (a box to count first). */
export interface ForecastWeek { n: number; from: string; to: string; in: number; out: number; end: number | null }

export interface ForecastLow { amount: number; week: number; from: string; state: LowState; minimum: number; weekOut: number }

export interface ForecastPlan {
  today: string; start: number | null; countFirst: boolean; oldestBank: string | null; oldestStatement: string | null; minimum: number;
  weeks: ForecastWeek[]; lines: ForecastLine[]; low: ForecastLow | null; taxesWithoutAmount: number; assumed: number; late: number; pastTyped: number; anyIn: boolean;
  undated?: Undated[]; twice?: number; noMarkets?: boolean;
  /** T149: the total of « À payer », and the part of it that falls after the 13 weeks. */
  toPay?: number; toPayLater?: number;
}

export interface ForecastItem {
  id: string; direction: 'IN' | 'OUT'; label: string; amount: number; dueDate: string; repeatUntil: string | null;
  projectId: string | null; projectName: string | null; note: string | null; version: number; createdBy: string;
}

export interface ItemRequest {
  direction: 'IN' | 'OUT'; label: string; amount: number | null; dueDate: string; repeatUntil: string | null; projectId: string | null; note: string | null; version: number | null;
}

export interface Forecast {
  today: string; sentence: string[]; part: boolean; plan: ForecastPlan; canEdit: boolean; canTaxes: boolean; defaultTaxes: boolean; items: ForecastItem[];
}

/** PV11: a line tried in another week, and the forecast it gives. Nothing is stored. */
export interface Move { key: string; week: number }
export interface Trial { sentence: string[]; plan: ForecastPlan }

/** One échéance of the tax calendar. amount null: « montant à saisir ». */
export interface Tax { label: string; months: number[]; day: number; amount: number | null; active: boolean }
export interface TaxCalendar { items: Tax[]; defaults: boolean }

const API = '/api/cash/insight/forecast';

@Injectable({ providedIn: 'root' })
export class ForecastApi {
  private readonly http = inject(HttpClient);

  read(): Observable<Forecast> { return this.http.get<Forecast>(API); }

  export(): Observable<Blob> { return this.http.get(`${API}/export`, { responseType: 'blob' }); }

  try(moves: Move[]): Observable<Trial> { return this.http.post<Trial>(`${API}/try`, moves); }

  add(body: ItemRequest): Observable<ForecastItem> { return this.http.post<ForecastItem>(`${API}/items`, body); }

  change(id: string, body: ItemRequest): Observable<ForecastItem> { return this.http.put<ForecastItem>(`${API}/items/${id}`, body); }

  remove(id: string, version: number): Observable<void> { return this.http.delete<void>(`${API}/items/${id}`, { params: { version } }); }

  taxes(): Observable<TaxCalendar> { return this.http.get<TaxCalendar>(`${API}/taxes`); }

  saveTaxes(items: Tax[]): Observable<TaxCalendar> { return this.http.put<TaxCalendar>(`${API}/taxes`, items); }
}

import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T85 (docs/modules/platform/taux-dates.md): the legal rates and their first day. Mirrors tn.hydra.tax. */
export type RateKind = 'VAT' | 'CLIENT_RS' | 'CLIENT_VAT';

/** From this day, this rate. */
export interface RateChange { kind: RateKind; rate: number; from: string }
export interface RateNow { kind: RateKind; label: string; rate: number }
/** used: a paper took it, so it is no longer cancelled. */
export interface RateRow { id: string; kind: RateKind; rate: number; from: string; general: boolean; reason: string; by: string | null; records: number; used: boolean }
/** from: the first day for this one; after: the paper that makes it later; usual: it has the general rate, so it is ticked. */
export interface RateTarget { id: string; market: boolean; label: string; project: string; now: number; from: string; after: string | null; usual: boolean }
export interface RateRequest { kind: RateKind; rate: number; from: string; general: boolean; reason: string; records: string[] }

export const RATE_LABELS: Record<RateKind, { label: string; help: string; max: number }> = {
  VAT: { label: 'TVA', help: 'Sur les décomptes, les contrats de sous-traitance à prix HT, et proposée sur les factures d\'achat.', max: 30 },
  CLIENT_RS: { label: 'Retenue à la source', help: 'Gardée par le client sur le TTC de chaque décompte.', max: 15 },
  CLIENT_VAT: { label: 'Retenue de TVA', help: 'Part de la TVA gardée par le client public.', max: 100 },
};

/** The rate in force on a day. start: the rate of the record. */
export function rateOn(changes: readonly RateChange[] | undefined, kind: RateKind, day: string, start: number): number {
  return (changes ?? []).filter(c => c.kind === kind && c.from <= day).at(-1)?.rate ?? start;
}

@Injectable({ providedIn: 'root' })
export class TaxRateService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/tax-rates';

  page(): Observable<{ now: RateNow[]; rows: RateRow[] }> { return this.http.get<{ now: RateNow[]; rows: RateRow[] }>(this.base); }
  current(): Observable<RateNow[]> { return this.http.get<RateNow[]>(`${this.base}/current`); }
  targets(kind: RateKind, from: string, rate: number): Observable<RateTarget[]> { return this.http.get<RateTarget[]>(`${this.base}/targets`, { params: { kind, from, rate } }); }
  save(r: RateRequest): Observable<{ id: string }> { return this.http.post<{ id: string }>(this.base, r); }
  cancel(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/${id}`); }
}

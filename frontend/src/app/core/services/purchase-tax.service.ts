import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T93 (docs/modules/purchase/taxes-achat.md): the taxes of a purchase, a list of the company. Mirrors tn.hydra.purchase.tax. */
export type TaxFamily = 'VAT' | 'OTHER';
export type TaxMode = 'PERCENT' | 'AMOUNT';

/** A tax and its value on one day. */
export interface TaxInForce { id: string; name: string; family: TaxFamily; mode: TaxMode; value: number; inVatBase: boolean }
/** by null: proposed by HYDRA on the first day. */
export interface TaxValue { id: string; value: number; from: string; reason: string; by: string | null }
/** now null: no value today, or stopped. followsVat: the general TVA of the company, changed there. */
export interface PurchaseTax {
  id: string; name: string; family: TaxFamily; mode: TaxMode; inVatBase: boolean; followsVat: boolean; stoppedFrom: string | null; now: number | null; values: TaxValue[];
}
export interface TaxChange { value: number; from: string; reason: string }
export interface TaxAdded extends TaxChange { name: string; family: TaxFamily; mode: TaxMode; inVatBase: boolean }

/** One tax of one invoice. expected: the calculation, null when there is none. */
export interface InvoiceTax { taxId: string | null; name: string; family: TaxFamily; mode: TaxMode; value: number | null; base: number | null; amount: number; expected: number | null }

/** « 19 % », « 1,000 TND ». */
export const taxValueText = (mode: TaxMode, value: number): string =>
  mode === 'PERCENT' ? String(value).replace('.', ',') + '\u00a0%' : value.toFixed(3).replace('.', ',') + '\u00a0TND';

@Injectable({ providedIn: 'root' })
export class PurchaseTaxService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/purchase-taxes';

  on(day: string): Observable<TaxInForce[]> { return this.http.get<TaxInForce[]>(this.base, { params: day ? { on: day } : {} }); }
  all(): Observable<PurchaseTax[]> { return this.http.get<PurchaseTax[]>(`${this.base}/all`); }
  add(t: TaxAdded): Observable<{ id: string }> { return this.http.post<{ id: string }>(this.base, t); }
  change(id: string, c: TaxChange): Observable<{ id: string }> { return this.http.post<{ id: string }>(`${this.base}/${id}/values`, c); }
  cancel(id: string, valueId: string): Observable<void> { return this.http.delete<void>(`${this.base}/${id}/values/${valueId}`); }
  stop(id: string): Observable<void> { return this.http.post<void>(`${this.base}/${id}/stop`, {}); }
  resume(id: string): Observable<void> { return this.http.post<void>(`${this.base}/${id}/resume`, {}); }
}

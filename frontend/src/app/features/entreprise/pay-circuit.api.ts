import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type CircuitCode = 'SOUPLE' | 'EQUILIBREE' | 'STRICTE';
export interface CircuitStep { key: string; name: string; role: string }
/** upTo null: every bigger amount. */
export interface CircuitRow { upTo: number | null; steps: CircuitStep[] }
export interface CircuitModel { code: CircuitCode; label: string; help: string; financeUpTo: number; ownerAbove: number; rows: CircuitRow[] }
export interface CircuitPage { chosen: CircuitCode | null; financeUpTo: number | null; ownerAbove: number | null; models: CircuitModel[]; own: string[] }
export interface CircuitChoice { model: CircuitCode | null; financeUpTo?: number | null; ownerAbove?: number | null }
export interface CircuitEffect { payments: number; finance: number; siteAndFinance: number; owner: number; ownerNow: number; nobody: number; rows: CircuitRow[] }

/** T156: « Qui valide un paiement ». The server knows the models, the steps and the effect; the screen only shows them. */
@Injectable({ providedIn: 'root' })
export class PayCircuitApi {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/cash/pay-circuit';

  page(): Observable<CircuitPage> { return this.http.get<CircuitPage>(this.url); }
  effect(choice: CircuitChoice): Observable<CircuitEffect> { return this.http.post<CircuitEffect>(`${this.url}/effect`, choice); }
  choose(choice: CircuitChoice): Observable<CircuitPage> { return this.http.put<CircuitPage>(this.url, choice); }
}

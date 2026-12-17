import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  BankAccountSummary, BankImportResult, BankLinePage, BankPreview, BankProfile, BankProposal,
} from '@app/core/models/bank.model';

/** V1.2 — /api/bank (BANK_RECONCILE). Errors are left to the caller, which shows the server's French message. */
@Injectable({ providedIn: 'root' })
export class BankService {
  private http = inject(HttpClient);

  preview(potId: string, file: File): Observable<BankPreview> {
    const body = new FormData();
    body.append('file', file);
    return this.http.post<BankPreview>(`/api/bank/accounts/${potId}/preview`, body);
  }

  importFile(potId: string, file: File, profile: BankProfile | null, openingBalance: number | null,
             forceReason: string | null): Observable<BankImportResult> {
    const body = new FormData();
    body.append('file', file);
    if (profile) {
      body.append('headerRow', String(profile.headerRow));
      const cols: [string, number | null][] = [
        ['colDate', profile.date], ['colValueDate', profile.valueDate], ['colLabel', profile.label],
        ['colDebit', profile.debit], ['colCredit', profile.credit], ['colAmount', profile.amount],
        ['colBalance', profile.balance]];
      for (const [k, v] of cols) if (v != null) body.append(k, String(v));
    }
    if (openingBalance != null) body.append('openingBalance', String(openingBalance));
    if (forceReason) body.append('forceReason', forceReason);
    return this.http.post<BankImportResult>(`/api/bank/accounts/${potId}/import`, body);
  }

  accounts(): Observable<BankAccountSummary[]> {
    return this.http.get<BankAccountSummary[]>('/api/bank/accounts');
  }

  lines(params: Record<string, string | string[]>): Observable<BankLinePage> {
    return this.http.get<BankLinePage>('/api/bank/lines', { params });
  }

  exportLines(params: Record<string, string | string[]>): Observable<Blob> {
    return this.http.get('/api/bank/lines/export', { params, responseType: 'blob' });
  }

  proposals(lineId: string): Observable<BankProposal[]> {
    return this.http.get<BankProposal[]>(`/api/bank/lines/${lineId}/proposals`);
  }

  match(lineId: string, movementId: string): Observable<unknown> {
    return this.http.post(`/api/bank/lines/${lineId}/match`, { movementId });
  }

  unmatch(lineId: string): Observable<unknown> {
    return this.http.post(`/api/bank/lines/${lineId}/unmatch`, {});
  }

  createMovement(lineId: string, body: { nature?: string | null; label?: string | null }): Observable<{ movementId: string }> {
    return this.http.post<{ movementId: string }>(`/api/bank/lines/${lineId}/create-movement`, body);
  }
}

/** The French message the server sent (or a fallback). */
export function serverMessage(err: any, fallback: string): string {
  return err?.error?.message ?? err?.error?.detail ?? fallback;
}

/** The error code the server sent (e.g. BANK_OPENING_GAP). */
export function serverCode(err: any): string | null {
  return err?.error?.code ?? null;
}

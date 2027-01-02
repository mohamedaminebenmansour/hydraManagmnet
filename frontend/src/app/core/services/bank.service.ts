import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  BankAccountSummary, BankImportResult, BankLinePage, BankPreview, BankProfile, BankProposal, BankSeen,
  BankTwin, BankUnseenPage, CashSettings,
} from '@app/core/models/bank.model';

export interface BankCreateBody { nature?: string | null; label?: string | null; partyId?: string | null; deliveryRefs?: string | null; notEntered?: boolean }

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

  /** T454: the balance the bank shows today, before any statement. */
  typeBalance(potId: string, balance: number): Observable<unknown> { return this.http.post(`/api/bank/accounts/${potId}/balance`, { balance }); }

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

  /** D154: operations already entered that make the amount of this line, alone or together. */
  alreadyEntered(lineId: string): Observable<BankProposal[]> {
    return this.http.get<BankProposal[]>(`/api/bank/lines/${lineId}/already-entered`);
  }

  /** T133: operations that may be this line, on another date, another account or with another amount. */
  twins(lineId: string): Observable<BankTwin[]> {
    return this.http.get<BankTwin[]>(`/api/bank/lines/${lineId}/twins`);
  }

  matchGroup(lineId: string, movementIds: string[]): Observable<unknown> {
    return this.http.post(`/api/bank/lines/${lineId}/match-group`, { movementIds });
  }

  unseen(params: Record<string, string | string[]>): Observable<BankUnseenPage> {
    return this.http.get<BankUnseenPage>('/api/bank/unseen', { params });
  }

  exportUnseen(params: Record<string, string | string[]>): Observable<Blob> {
    return this.http.get('/api/bank/unseen/export', { params, responseType: 'blob' });
  }

  /** « Vu en banque le … » (CASH_READ); empty when the operation touches no bank account. */
  seen(movementId: string): Observable<BankSeen[]> {
    return this.http.get<BankSeen[]>(`/api/bank/seen/${movementId}`);
  }

  unmatch(lineId: string): Observable<unknown> {
    return this.http.post(`/api/bank/lines/${lineId}/unmatch`, {});
  }

  /** D141: « Vu » on a movement created from the bank (PERIOD_CLOSE). */
  reviewed(lineId: string): Observable<unknown> {
    return this.http.post(`/api/bank/lines/${lineId}/reviewed`, {});
  }

  dropProposal(lineId: string): Observable<unknown> {
    return this.http.post(`/api/bank/lines/${lineId}/drop-proposal`, {});
  }

  settings(): Observable<CashSettings> {
    return this.http.get<CashSettings>('/api/cash/settings');
  }

  saveSettings(s: CashSettings): Observable<CashSettings> {
    return this.http.put<CashSettings>('/api/cash/settings', s);
  }

  /** BL9: another payment or invoice of the same delivery note. */
  deliveries(partyId: string, refs: string): Observable<string[]> {
    return this.http.get<string[]>('/api/bank/deliveries', { params: { partyId, refs } });
  }

  createMovement(lineId: string, body: BankCreateBody):
      Observable<{ status: string; movementId: string | null }> {
    return this.http.post<{ status: string; movementId: string | null }>(`/api/bank/lines/${lineId}/create-movement`, body);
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

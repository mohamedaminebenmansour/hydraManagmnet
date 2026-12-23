import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T65 (docs/modules/market/argent-attendu.md): the client money still to come. Mirrors tn.hydra.market.MarketComing. */
export interface When { date: string | null; why: string; passed: string | null; said: boolean }
/** refId null: the advance. */
export interface Expected { kind: 'ADVANCE' | 'BILL'; refId: string | null; label: string; amount: number; when: When }
export interface Retention { kept: number; back: number; left: number; finalAcceptance: string | null; expectedOn: string | null; when: When }
export type CautionKind = 'BID' | 'FINAL' | 'ADVANCE' | 'RETENTION' | 'OTHER';
export interface CautionRequest {
  kind: CautionKind; bank: string | null; reference: string | null; amount: number; blocked: number; issuedOn: string | null; expectedOn: string | null; releasedOn: string | null; note: string | null;
  version: number;
}
export interface Caution extends CautionRequest { id: string; when: When }
export interface Coming { bills: Expected[]; retention: Retention; cautions: Caution[]; canSay: boolean; canMark: boolean }

/** The same words as MarketWords.caution. */
export const CAUTIONS: Record<CautionKind, string> = {
  BID: 'Caution provisoire', FINAL: 'Caution définitive', ADVANCE: "Caution d'avance", RETENTION: 'Caution de retenue de garantie', OTHER: 'Autre caution',
};

@Injectable({ providedIn: 'root' })
export class ComingApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/markets';

  read(market: string): Observable<Coming> { return this.http.get<Coming>(`${this.base}/${market}/coming`); }
  expect(market: string, billId: string | null, day: string | null, note: string | null): Observable<void> { return this.http.put<void>(`${this.base}/${market}/expected`, { billId, day, note }); }
  retention(market: string, finalAcceptance: string | null, expectedOn: string | null): Observable<void> {
    return this.http.put<void>(`${this.base}/${market}/retention`, { finalAcceptance, expectedOn });
  }
  mark(market: string, movement: string, yes: boolean): Observable<void> { return this.http.put<void>(`${this.base}/${market}/receipts/${movement}/retention`, { yes }); }
  addCaution(market: string, r: CautionRequest): Observable<unknown> { return this.http.post(`${this.base}/${market}/cautions`, r); }
  changeCaution(id: string, r: CautionRequest): Observable<unknown> { return this.http.put(`${this.base}/cautions/${id}`, r); }
  removeCaution(id: string, version: number): Observable<unknown> { return this.http.delete(`${this.base}/cautions/${id}`, { params: { version } }); }
}

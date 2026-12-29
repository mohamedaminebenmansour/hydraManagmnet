import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { CircuitRow } from '@app/features/entreprise/pay-circuit.api';
import { Level, SizeCode } from '@app/features/entreprise/size-circuit.api';

export type StartLineCode = 'COMPANY' | 'PEOPLE' | 'MONEY' | 'SITE' | 'CONTRACTS' | 'SUPPLIERS';
export type NeedCode = 'PROFILE' | 'RATES' | 'SIZE' | 'ROLE' | 'BANK_NONE' | 'BANK_BALANCE' | 'BANK_OPENING' | 'BOX_COUNT' | 'SITE_NONE' | 'SITE_BORDEREAU' | 'CONTRACT_NONE' | 'MARKET_OPENING' | 'SUB_OPENING' | 'SUPPLIER_NONE';
/** names: which ones; for ROLE, its word then its code; for BANK_OPENING, the account, its balance and the day. target: the record to open when there is only one. */
export interface StartNeed { code: NeedCode; names: string[]; target: string | null }
export interface StartMark { reason: string; by: string; on: string }
export interface CompanyStartLine { code: StartLineCode; state: 'TODO' | 'DONE' | 'SKIPPED'; needs: StartNeed[]; ready: number; maySkip: boolean; mark: StartMark | null }
export interface StartSize { code: SizeCode; label: string; help: string; roles: { code: string; label: string; people: string[] }[]; orders: Level[]; requests: Level[]; pay: CircuitRow[]; reasons: string[] }
export interface StartPage { lines: CompanyStartLine[]; done: number; chosen: SizeCode | null; sizes: StartSize[]; kept: string[]; replaced: string[]; rates: StartMark | null; onHome: boolean; simpleMenu: boolean; morning?: 'ASK' | 'ON' | 'OFF' }

/** T157: the server reads the state of each line from the records; the screen has the words and the links. */
@Injectable({ providedIn: 'root' })
export class StartApi {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/company-start';

  page(): Observable<StartPage> { return this.http.get<StartPage>(this.url); }
  size(size: SizeCode): Observable<StartPage> { return this.http.put<StartPage>(`${this.url}/size`, { size }); }
  mark(item: string, reason: string): Observable<StartPage> { return this.http.put<StartPage>(`${this.url}/marks/${item}`, { reason }); }
  /** T346: the morning e-mail on, for the company. */
  morning(): Observable<StartPage> { return this.http.put<StartPage>(`${this.url}/morning`, {}); }
  /** The balance before the first statement of this account enters HYDRA, once. */
  opening(potId: string): Observable<unknown> { return this.http.post(`/api/bank/accounts/${potId}/opening`, {}); }
  unmark(item: string): Observable<StartPage> { return this.http.delete<StartPage>(`${this.url}/marks/${item}`); }
}

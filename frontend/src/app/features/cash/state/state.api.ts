import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** T29 (docs/modules/cash/etat-comptes-alertes.md): mirrors tn.hydra.cash.alert. */
export type AlertCode = 'GAP' | 'NEGATIVE' | 'LOW' | 'FORECAST_LOW' | 'STATEMENT' | 'UNSEEN' | 'NOT_COUNTED' | 'NO_PAPER' | 'ADVANCE' | 'SUB_ADVANCE' | 'SITE_CASH' | 'TAX_DUE' | 'CASH_LIMIT';

/** total = hydra − statement = unseen + lines + rest, on the day of the statement. */
export interface Gap { hydra: number; total: number; unseen: number; lines: number; rest: number }

export interface Account {
  id: string; name: string; type: 'BANK' | 'COMPANY' | 'PROJECT'; bankName: string | null; holderName: string | null;
  /** null with countFirst: this person counts the box before reading it. */
  balance: number | null; countFirst: boolean; minimum: number | null;
  /** The last statement of a bank, the last count of a box. */
  lastCheck: string | null; statementBalance: number | null; gap: Gap | null; toExplain: number; openGap: number | null;
}

export interface MoneyAlert {
  code: AlertCode; red: boolean; subject: string; name: string; amount: number | null; operations: number; since: string | null; upTo: string | null;
  /** One name; null = several persons may do it. */
  who: string | null; mine: boolean; snoozed: boolean; snooze: { until: string; reason: string; by: string } | null;
}

export interface MoneyState { accounts: Account[]; alerts: MoneyAlert[]; canSnooze: boolean }

export interface AlertRule { code: AlertCode; active: boolean; threshold: number | null; userId: string | null; userName: string | null }

export interface AlertRules { rules: AlertRule[]; minimums: { potId: string; name: string; amount: number | null }[] }

const API = '/api/cash/insight';

@Injectable({ providedIn: 'root' })
export class StateApi {
  private readonly http = inject(HttpClient);

  read(): Observable<MoneyState> { return this.http.get<MoneyState>(`${API}/accounts`); }

  export(): Observable<Blob> { return this.http.get(`${API}/accounts/export`, { responseType: 'blob' }); }

  /** Without a date: the alert is taken up again. */
  snooze(a: MoneyAlert, until: string | null, reason: string | null): Observable<MoneyState> {
    return this.http.put<MoneyState>(`${API}/alerts/snooze`, { code: a.code, subject: a.subject, until, reason });
  }

  rules(): Observable<AlertRules> { return this.http.get<AlertRules>(`${API}/alert-rules`); }

  changeRules(rules: AlertRules): Observable<AlertRules> { return this.http.put<AlertRules>(`${API}/alert-rules`, rules); }
}

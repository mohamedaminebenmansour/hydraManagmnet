import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';

/** T38: mirrors tn.hydra.check. */
export type CheckState = 'GAP' | 'NO_PROOF' | 'ACCEPTED' | 'OK';

export interface CheckSummary {
  code: string; question: string; sideA: string; sideB: string; rule: string; checked: number; gaps: number; gapTotal: number; noProof: number;
  accepted: number; olderGaps: number; leftOut: string | null; followedBy: string | null;
}

export interface CheckLine {
  key: string; label: string; who: string; projectName: string; amountA: number | null; amountB: number | null; gap: number | null; state: CheckState; since: string | null;
}

export interface CheckPage { items: CheckLine[]; total: number; gapTotal: number; gaps: number; noProof: number; accepted: number; ok: number; page: number; size: number }

export interface CheckProof { label: string; detail: string | null; date: string | null; amount: number | null; link: string | null }

export interface CheckDetail { line: CheckLine; sideA: string; sideB: string; rule: string; proofsA: CheckProof[]; proofsB: CheckProof[];
  decision: CheckDecision | null; decisionHolds: boolean; mayDecide: boolean; whyNot: string | null }

export interface CheckDecision { id: string; gap: number; reason: string; by: string; on: string }

/** limit and limitWords: null when the control has no limit. */
export interface CheckRule { code: string; question: string; active: boolean; limit: number | null; limitWords: string | null; userId: string | null; userName: string | null;
  /** DC7: an open gap stops the close of the month. */
  blocksMonth?: boolean }

/** The same words as in the Excel file. */
const LOOKS: Record<CheckState, StatusLook> = {
  GAP: { label: 'Écart', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  NO_PROOF: { label: 'Pas de preuve', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  ACCEPTED: { label: 'Accepté', icon: 'pi-check', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  OK: { label: "D'accord", icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
};
export const checkLook = (code: string): StatusLook => LOOKS[code as CheckState] ?? LOOKS.NO_PROOF;

type Params = Record<string, string | string[]>;
const URL = '/api/checks';

@Injectable({ providedIn: 'root' })
export class CheckApi {
  private readonly http = inject(HttpClient);

  summaries(all: boolean): Observable<CheckSummary[]> { return this.http.get<CheckSummary[]>(URL, { params: { all } }); }

  page(code: string, params: Params): Observable<CheckPage> { return this.http.get<CheckPage>(`${URL}/${code}`, { params }); }

  line(code: string, key: string): Observable<CheckDetail> { return this.http.get<CheckDetail>(`${URL}/${code}/line`, { params: { key } }); }

  /** gap: the one the person read; the server refuses if it changed. */
  accept(code: string, key: string, gap: number, reason: string): Observable<void> { return this.http.post<void>(`${URL}/${code}/decisions`, { key, gap, reason }); }

  cancel(code: string, id: string): Observable<void> { return this.http.delete<void>(`${URL}/${code}/decisions/${id}`); }

  rules(): Observable<CheckRule[]> { return this.http.get<CheckRule[]>(`${URL}/settings`); }

  changeRules(rules: CheckRule[]): Observable<CheckRule[]> { return this.http.put<CheckRule[]>(`${URL}/settings`, rules); }

  export(code: string, params: Params): Observable<Blob> { return this.http.get(`${URL}/${code}/export`, { params, responseType: 'blob' }); }
}

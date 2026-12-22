import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';

/** T38: mirrors tn.hydra.check. */
export type CheckState = 'GAP' | 'NO_PROOF' | 'OK';

export interface CheckSummary {
  code: string; question: string; sideA: string; sideB: string; rule: string; checked: number; gaps: number; gapTotal: number; noProof: number;
  olderGaps: number; leftOut: string | null;
}

export interface CheckLine {
  key: string; label: string; who: string; projectName: string; amountA: number | null; amountB: number | null; gap: number | null; state: CheckState; since: string | null;
}

export interface CheckPage { items: CheckLine[]; total: number; gapTotal: number; gaps: number; noProof: number; ok: number; page: number; size: number }

export interface CheckProof { label: string; detail: string | null; date: string | null; amount: number | null; link: string | null }

export interface CheckDetail { line: CheckLine; sideA: string; sideB: string; rule: string; proofsA: CheckProof[]; proofsB: CheckProof[] }

/** The same words as in the Excel file. */
const LOOKS: Record<CheckState, StatusLook> = {
  GAP: { label: 'Écart', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  NO_PROOF: { label: 'Pas de preuve', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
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

  export(code: string, params: Params): Observable<Blob> { return this.http.get(`${URL}/${code}/export`, { params, responseType: 'blob' }); }
}

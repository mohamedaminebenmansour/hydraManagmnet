import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { PaidSources } from '../source/source-words';
import { ForecastLow, ForecastWeek } from '../forecast/forecast.api';

/** T30 (docs/modules/cash/tableaux-de-bord.md): mirrors tn.hydra.cash.dashboard. A figure the person may not read is null, never 0. */
export interface DashMoney {
  available: number | null; banks: number; boxes: number | null; road: number; accountsBefore: number | null; beforeDay: string;
  oldestBank: string | null; oldestStatement: string | null; countFirst: boolean;
  /** D180: the current accounts of partners and sister companies; never deducted from « available ». Negative: we are owed. */
  weOwe?: number;
}

/** This month up to today, and the same days of the month before (TB3). */
export interface DashMonth { from: string; to: string; beforeFrom: string; beforeTo: string; in: number; inBefore: number; out: number; outBefore: number }

export interface Decision {
  type: string; label: string | null; project: string | null; amount: number | null; since: string | null; late: boolean;
  stepInstanceId: string | null; instanceId: string | null; subjectId: string | null;
}

/** committed and cost are HT, in and out TTC (TB5). */
export interface DashSite {
  id: string; name: string; client: string | null; market: number | null; committed: number | null; cost: number | null;
  in: number; out: number; balance: number; alert: boolean; snoozed: boolean;
  /** T43: HT, at the end of the last issued décompte; null or absent when unknown. */
  margin?: number | null;
}

/** T43 (TB10, TB11): the client market of a chantier, and its margin on the same days as the works. */
export interface ClientAccount {
  position: { marketId: string; projectId: string; marketHt: number; worksHt: number; due: number; received: number; left: number; asOf: string | null; decomptes: number; openedOn?: string | null };
  margin: { amount: number; percent: number | null; cost: number; costAfter: number; asOf: string; since?: string | null } | null;
  /** T244: a forecast, null when it is too early or finished. */
  atEnd?: { amount: number; percent: number; works: number; cost: number; done: number } | null;
}

export interface CompanyBoard {
  today: string; sentence: string[]; part: boolean; money: DashMoney; month: DashMonth;
  toPay: { amount: number; invoices: number; late: number } | null; watch: { red: number; orange: number };
  decisions: Decision[]; decisionCount: number; sites: DashSite[]; siteLimit: number | null; seesCost: boolean;
  /** T31: the point bas of « Prévision » and its 13 weeks; low null without a start. */
  low: ForecastLow | null; weeks: ForecastWeek[];
  /** T43: null or absent without a client market. */
  owed?: { amount: number; markets: number } | null;
  /** T57: the part of the money paid this month that a document explains. */
  sources?: PaidSources;
}

/** T72 (docs/modules/project/page-du-chantier.md). What the person may not read is null, and its code is not in `looked`. */
export interface SiteProgress {
  start: string | null; end: string | null; timePercent: number | null; daysLate: number; worksPercent: number | null; worksAsOf: string | null;
  articles: number | null; started: number | null; lastWork: string | null;
}
export type ProblemCode = 'DELAY' | 'MONEY' | 'OVER' | 'TICKETS' | 'ENTRIES';
export interface SiteProblem { code: ProblemCode; count: number; late: number; since: string | null; names: string[] }
export interface SiteState { progress: SiteProgress; problems: SiteProblem[]; looked: ProblemCode[] }

export interface MonthRow { month: string; in: number; out: number; net: number; running: number }

export interface SiteBoard {
  id: string; name: string; client: string | null; status: string; today: string; sentence: string[]; seesCost: boolean; seesMoney: boolean;
  market: number | null; committed: number | null; committedPercent: number | null; cost: number | null;
  in: number | null; out: number | null; advanced: number | null; balance: number | null;
  from: string; beforeFrom: string; beforeTo: string; inMonth: number | null; inBefore: number | null; outMonth: number | null; outBefore: number | null;
  months: MonthRow[]; alert: boolean; siteLimit: number | null; account?: ClientAccount | null; state?: SiteState;
}

const API = '/api/cash/insight/dashboard';

@Injectable({ providedIn: 'root' })
export class DashboardApi {
  private readonly http = inject(HttpClient);

  company(): Observable<CompanyBoard> { return this.http.get<CompanyBoard>(API); }

  site(id: string): Observable<SiteBoard> { return this.http.get<SiteBoard>(`${API}/projects/${id}`); }

  exportSites(): Observable<Blob> { return this.http.get(`${API}/sites/export`, { responseType: 'blob' }); }

  monday(): Observable<Blob> { return this.http.get(`${API}/monday.pdf`, { responseType: 'blob' }); }
}

import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { AlertCode } from '@app/features/cash/state/state.api';

/** One kind of work waiting for me. `target`, `stepInstanceId`, `instanceId`: what to open when there is only one. */
export interface HomeLine {
  code: string;
  count: number;
  late: number;
  oldest: string | null;
  target: string | null;
  stepInstanceId: string | null;
  instanceId: string | null;
}

/** null = not for this person, or no such account; never shown as 0. */
export interface HomeMoney {
  banks: number | null;
  boxes: number | null;
  countFirst: boolean;
  inTransit: number | null;
  toPay: number | null;
  /** T149: all that is owed, the total of « À payer ». */
  owed?: number | null;
}

/** One kind of money alert for me (T29). name and amount only when there is one. */
export interface HomeAlert { code: AlertCode; red: boolean; count: number; name: string | null; amount: number | null }

export interface HomeSite {
  id: string;
  name: string;
}

export interface TicketCount { count: number; amount: number }

/** A box I hold (T56). left and waiting: null while the box must be counted first, never shown as 0. */
export interface HomeBox { id: string; name: string; left: number | null; waiting: number | null; countFirst: boolean; inDrawer?: number | null; ownMoney?: number | null }

/** My cash tickets by state, and my boxes (T56). */
export interface HomeTickets { toFix: TicketCount; waiting: TicketCount; accepted: TicketCount; boxes: HomeBox[] }

export interface Home {
  lines: HomeLine[];
  money: HomeMoney | null;
  sites: HomeSite[] | null;
  alerts?: HomeAlert[] | null;
  /** For the gérant: money alerts that another person repairs (shown as one line, T29 shows him the red ones only). */
  othersWatch?: number;
  /** Absent for who holds no box and has no ticket to follow. */
  tickets?: HomeTickets | null;
  /** « Mise en route » (T157), for who holds the settings, until its lines are answered. */
  start?: { done: number; total: number } | null;
}

@Injectable({ providedIn: 'root' })
export class HomeApi {
  private readonly http = inject(HttpClient);

  read(): Observable<Home> { return this.http.get<Home>('/api/home'); }
}

import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** A box I hold. The amounts are null while it must be counted first (D154), never shown as 0. */
export interface MyBox {
  id: string;
  name: string;
  siteName: string | null;
  left: number | null;
  waiting: number | null;
  /** T451: what must be in the box now (left less the tickets sent); ownMoney: what the holder paid above it. */
  inDrawer?: number | null;
  ownMoney?: number | null;
  toReceive: number | null;
  countFirst: boolean;
  lastCountAt: string | null;
  /** T325: never counted, and no money ever moved. */
  untouched?: boolean;
}

/** amount: signed. transfer: from or to another account, which is not named. entryId: my ticket behind this line. */
export interface MyBoxLine {
  id: string;
  date: string;
  who: string | null;
  label: string | null;
  amount: number;
  transfer: boolean;
  onTheWay: boolean;
  entryId: string | null;
}

export interface MyBoxLines { items: MyBoxLine[]; total: number; page: number; size: number; countFirst: boolean }

/** amount: null while the box must be counted first. */
export interface MyArrival { id: string; sentOn: string; amount: number | null }
/** handover: the box was given to me with this amount. Otherwise somebody else counted my box. */
export interface MyCountToSign { id: string; number: string; countedOn: string; countedBy: string; counted: number; expected: number; handover: boolean }
/** transit: missing from money that was sent. explanation: mine, already written. */
export interface MyGap { id: string; openedOn: string; amount: number; transit: boolean; explanation: string | null }
export interface MyBoxTodo { arrivals: MyArrival[]; toSign: MyCountToSign[]; gaps: MyGap[] }

/** T68, T99 — /api/my-cash-boxes. */
@Injectable({ providedIn: 'root' })
export class MyBoxApi {
  private readonly http = inject(HttpClient);

  boxes(): Observable<MyBox[]> { return this.http.get<MyBox[]>('/api/my-cash-boxes'); }

  lines(id: string, page: number): Observable<MyBoxLines> { return this.http.get<MyBoxLines>(`/api/my-cash-boxes/${id}/lines`, { params: { page } }); }

  todo(id: string): Observable<MyBoxTodo> { return this.http.get<MyBoxTodo>(`/api/my-cash-boxes/${id}/todo`); }

  /** receivedAmount null: all the money arrived. */
  receive(id: string, arrival: string, receivedAmount: number | null, note: string | null): Observable<void> {
    return this.http.post<void>(`/api/my-cash-boxes/${id}/arrivals/${arrival}/receive`, { receivedAmount, note });
  }

  sign(id: string, count: string, agreed: boolean, note: string | null): Observable<void> {
    return this.http.post<void>(`/api/my-cash-boxes/${id}/counts/${count}/sign`, { agreed, note });
  }

  explain(id: string, gap: string, explanation: string): Observable<void> {
    return this.http.post<void>(`/api/my-cash-boxes/${id}/gaps/${gap}/explain`, { explanation });
  }
}

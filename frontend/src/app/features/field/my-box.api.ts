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
  toReceive: number | null;
  countFirst: boolean;
  lastCountAt: string | null;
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

/** T68 — /api/my-cash-boxes. */
@Injectable({ providedIn: 'root' })
export class MyBoxApi {
  private readonly http = inject(HttpClient);

  boxes(): Observable<MyBox[]> { return this.http.get<MyBox[]>('/api/my-cash-boxes'); }

  lines(id: string, page: number): Observable<MyBoxLines> { return this.http.get<MyBoxLines>(`/api/my-cash-boxes/${id}/lines`, { params: { page } }); }
}

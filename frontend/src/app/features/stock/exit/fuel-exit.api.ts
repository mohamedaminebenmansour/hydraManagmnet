import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T444 (docs/modules/stock/gasoil-du-depot.md): the litres of the day sheets that wait for the storekeeper. */
export interface FuelWait {
  dayId: string; projectId: string; project: string; day: string; author: string; partyId: string | null; party: string | null; litres: number; machines: string;
  /** Our machine that worked for him: his account already has these litres. */
  lentTo: string | null;
}
export interface FuelStore { locationId: string; location: string; itemId: string; item: string; inStock: number }
export interface FuelAlready { moveId: string; item: string; litres: number; location: string | null; receiver: string | null; author: string | null }
export interface FuelStart { ask: FuelWait; stores: FuelStore[]; already: FuelAlready[] }
export interface FuelAnswer {
  id: string; dayId: string; partyId: string | null; expected: number; litres?: number; locationId?: string; itemId?: string; moveId?: string; another?: boolean; reason?: string;
}

@Injectable({ providedIn: 'root' })
export class FuelExitApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/stock/fuel-exits';

  waiting(): Observable<FuelWait[]> { return this.http.get<FuelWait[]>(this.base); }
  start(w: FuelWait): Observable<FuelStart> { return this.http.get<FuelStart>(`${this.base}/start`, { params: { dayId: w.dayId, ...(w.partyId ? { partyId: w.partyId } : {}) } }); }
  answer(a: FuelAnswer): Observable<void> { return this.http.post<void>(this.base, a); }
}

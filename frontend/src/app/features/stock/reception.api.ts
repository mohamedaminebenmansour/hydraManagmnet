import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** One line of a confirmed order: what it asks for, and what is still to come. */
export interface LeftLine { lineId: string; itemId: string; item: string; uom: string; ordered: number; left: number }

export interface ToReceive { id: string; order: string | null; supplierName: string | null; expectedAt: string | null }

@Injectable({ providedIn: 'root' })
export class ReceptionApi {
  private readonly http = inject(HttpClient);

  /** T127: the confirmed orders of a chantier with something still to come. */
  orders(projectId: string): Observable<ToReceive[]> { return this.http.get<ToReceive[]>('/api/receptions/orders', { params: { projectId } }); }

  /** T127: no price; empty when the order is not to be received by this person. */
  left(orderId: string): Observable<LeftLine[]> { return this.http.get<LeftLine[]>('/api/receptions/left', { params: { orderId } }); }
}

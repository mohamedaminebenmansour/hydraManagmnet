import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** One line of a confirmed order: what it asks for, and what is still to come. */
export interface LeftLine { lineId: string; itemId: string; item: string; uom: string; ordered: number; left: number; toCount?: boolean }

export interface ToReceive { id: string; order: string | null; supplierName: string | null; expectedAt: string | null }

/** T143: a store of the chantier or the depot; a holder is a subcontractor with a contract there. */
export interface DeliveryStart { places: { id: string | null; name: string; central: boolean }[]; holders: { id: string; name: string }[] }
export interface NewShare { locationId: string | null; partyId: string | null; quantity: number }
export interface NewDeliveryLine { bcLineId: string; itemId: string; uom: string; onPaper: number; counted: number | null; refused: number; reason: string | null; shares: NewShare[] }
export interface NewDelivery {
  id: string; projectId: string; bcId: string; locationId: string | null; partyId: string | null; day: string; reference: string | null; signer: 'US' | 'SUB'; signerPartyId: string | null;
  signerName: string | null; note: string | null; draft: boolean;
  /** T316: more than the order was really counted; the buyer decides after. */
  above?: boolean;
  lines: NewDeliveryLine[];
}
/** T316: above the order. quantity 0: the order needs it after all. decision null: the buyer has not decided. */
export interface Surplus {
  quantity: number; ordered: number; decision: 'KEEP' | 'RETURN' | null; reason: string | null; by: string | null; at: string | null; goneBy: string | null; goneAt: string | null;
}
export interface TruthLine {
  id: string; item: string; uom: string; onPaper: number | null; counted: number; refused: number; reason: string | null; accepted: number; missing: number; shares: { place: string; quantity: number }[]; surplus?: Surplus | null;
}
export interface DeliveryTruth {
  deliveredOn: string | null; typedAt: string; typedBy: string; signer: 'US' | 'SUB' | null; signerParty: string | null; signerName: string | null; place: string; toConfirm: boolean; canConfirm: boolean;
  waitsForOther: boolean; confirmedBy: string | null; confirmedAt: string | null; missing: boolean; canClaim: boolean; claimNote: string | null; claimedBy: string | null; claimedAt: string | null; canDecide?: boolean; canGiveBack?: boolean; lines: TruthLine[];
}

@Injectable({ providedIn: 'root' })
export class ReceptionApi {
  private readonly http = inject(HttpClient);

  /** T127: the confirmed orders of a chantier with something still to come. */
  orders(projectId: string): Observable<ToReceive[]> { return this.http.get<ToReceive[]>('/api/receptions/orders', { params: { projectId } }); }

  /** T127: no price; empty when the order is not to be received by this person. */
  left(orderId: string): Observable<LeftLine[]> { return this.http.get<LeftLine[]>('/api/receptions/left', { params: { orderId } }); }

  /** T143: where it can go and who can sign. */
  start(projectId: string): Observable<DeliveryStart> { return this.http.get<DeliveryStart>('/api/receptions/start', { params: { projectId } }); }

  /** The delivery as it happened; the same id sent twice is one delivery. */
  receive(delivery: NewDelivery, paper: File | null): Observable<{ id: string }> {
    const form = new FormData();
    form.append('delivery', new Blob([JSON.stringify(delivery)], { type: 'application/json' }));
    if (paper) form.append('paper', paper, paper.name);
    return this.http.post<{ id: string }>('/api/receptions', form);
  }
  read(id: string): Observable<DeliveryTruth> { return this.http.get<DeliveryTruth>(`/api/receptions/${id}`); }
  confirm(id: string): Observable<DeliveryTruth> { return this.http.post<DeliveryTruth>(`/api/receptions/${id}/confirm`, {}); }
  claimed(id: string, note: string): Observable<DeliveryTruth> { return this.http.post<DeliveryTruth>(`/api/receptions/${id}/claimed`, { note }); }
  surplus(line: string, decision: 'KEEP' | 'RETURN'): Observable<DeliveryTruth> { return this.http.post<DeliveryTruth>(`/api/receptions/lines/${line}/surplus`, { decision }); }
  gone(line: string): Observable<DeliveryTruth> { return this.http.post<DeliveryTruth>(`/api/receptions/lines/${line}/gone`, {}); }
}

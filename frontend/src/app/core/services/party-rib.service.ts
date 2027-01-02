import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { PaymentRib, RibCheck, RibState } from '@app/core/models/party-rib.model';

/** V1.5 — RIB of a third party. Errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class PartyRibService {
  private http = inject(HttpClient);

  state(partyId: string): Observable<RibState> {
    return this.http.get<RibState>(`/api/parties/${partyId}/rib`);
  }

  propose(partyId: string, body: { rib: string; bankName: string | null; accountName: string | null; reason: string | null }): Observable<RibState> {
    return this.http.post<RibState>(`/api/parties/${partyId}/rib`, body);
  }

  decide(ribId: string, body: { approve: boolean; checkedHow: RibCheck | null; note: string | null }): Observable<RibState> {
    return this.http.post<RibState>(`/api/party-ribs/${ribId}/decide`, body);
  }

  cancel(ribId: string): Observable<RibState> {
    return this.http.post<RibState>(`/api/party-ribs/${ribId}/cancel`, {});
  }

  /** T461: I looked at the account of this transfer. reason: needed when the gérant passes alone. */
  checkAccount(movementId: string, body: { how: RibCheck | null; reason: string | null }): Observable<PaymentRib> {
    return this.http.post<PaymentRib>(`/api/cash/movements/${movementId}/account-check`, body);
  }

  forMovement(movementId: string): Observable<PaymentRib> {
    return this.http.get<PaymentRib>(`/api/cash/movements/${movementId}/rib`);
  }
}

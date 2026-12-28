import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { ControlPoint } from '@app/core/services/control.service';
import { Refusal } from '@app/shared/refusal.component';

export interface MoneyRequest {
  id: string;
  potId: string;
  potName: string;
  amount: number;
  reason: string | null;
  askedBy: string;
  askedAt: string;
  status: 'PENDING' | 'SENT' | 'REFUSED';
  decidedBy: string | null;
  decidedAt: string | null;
  refuseReason: string | null;
  movementId: string | null;
  movementStatus: 'DRAFT' | 'IN_TRANSIT' | 'POSTED' | 'VOID' | null;
  /** The account that filled this box the last time: proposed first. */
  usualSource: string | null;
  canAnswer: boolean;
  /** T338: what is odd in the amount asked. */
  points?: ControlPoint[];
}

/** T130: /api/cash/money-requests. Errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class RequestApi {
  private readonly http = inject(HttpClient);

  list(): Observable<MoneyRequest[]> { return this.http.get<MoneyRequest[]>('/api/cash/money-requests'); }

  /** warning: prepared, but waits for a second person or for money. */
  send(id: string, body: { fromPotId: string; amount: number }): Observable<{ movementId: string; warning: string | null }> {
    return this.http.post<{ movementId: string; warning: string | null }>(`/api/cash/money-requests/${id}/send`, body);
  }

  refuse(id: string, answer: Refusal): Observable<void> { return this.http.post<void>(`/api/cash/money-requests/${id}/refuse`, answer); }
}

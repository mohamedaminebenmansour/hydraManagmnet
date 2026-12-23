import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export type ChainKind = 'payments' | 'invoices' | 'orders';

/** One step of a record (tn.hydra.cash.chain.ChainQuery). A step that this person may not open is not sent. */
export interface ChainStep {
  code: 'ORDER' | 'DELIVERY' | 'INVOICE' | 'TICKET' | 'VISA' | 'PAYMENT' | 'RECEIVED' | 'BANK';
  state: 'DONE' | 'WAIT' | 'REFUSED' | 'NONE';
  count: number;
  ref: string | null;
  date: string | null;
  person: string | null;
  role: string | null;
  amount: number | null;
  id: string | null;
}

export interface ChainEffect {
  code: 'FROM' | 'TO' | 'COST' | 'ADVANCE' | 'TAX' | 'INVOICE_LEFT' | 'NO_SOURCE';
  name: string | null;
  nature: string | null;
  amount: number | null;
  waiting: boolean;
  id: string | null;
}

export interface Chain { steps: ChainStep[]; went: ChainEffect[] }

/** T71 — /api/chain. */
@Injectable({ providedIn: 'root' })
export class ChainService {
  private readonly http = inject(HttpClient);
  read(kind: ChainKind, id: string): Observable<Chain> { return this.http.get<Chain>(`/api/chain/${kind}/${id}`); }
}

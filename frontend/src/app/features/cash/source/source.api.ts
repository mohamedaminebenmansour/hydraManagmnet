import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** T57 (docs/modules/cash/source-du-paiement.md): mirrors tn.hydra.cash.source. */
export type SourceCode = 'INVOICE' | 'TICKET' | 'GAP' | 'SUBCONTRACT' | 'DELIVERY' | 'ORDER' | 'PAPER' | 'REASON' | 'NONE';

/** source null: nothing to justify (a receipt, a transfer, an advance, a cancelled payment). */
export interface PaymentSource {
  source: SourceCode | null; reason: string | null; reasonBy: string | null; reasonOn: string | null; paper: string | null; canFix: boolean;
}

@Injectable({ providedIn: 'root' })
export class SourceApi {
  private readonly http = inject(HttpClient);

  of(id: string): Observable<PaymentSource> { return this.http.get<PaymentSource>(this.url(id)); }

  explain(id: string, reason: string): Observable<PaymentSource> { return this.http.put<PaymentSource>(`${this.url(id)}/reason`, { reason }); }

  attach(id: string, file: File): Observable<PaymentSource> {
    const body = new FormData();
    body.append('file', file);
    return this.http.post<PaymentSource>(`${this.url(id)}/document`, body);
  }

  private url(id: string): string { return `/api/cash/movements/${id}/source`; }
}

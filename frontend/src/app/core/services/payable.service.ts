import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { InvoicePage, PayInvoiceBody, UninvoicedPage } from '@app/core/models/payable.model';

type Params = Record<string, string | string[]>;

/** V1.3 — /api/payables (CASH_SUBMIT) and the « Factures » list. Errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class PayableService {
  private http = inject(HttpClient);

  invoices(params: Params): Observable<InvoicePage> {
    return this.http.get<InvoicePage>('/api/factures', { params });
  }

  exportInvoices(params: Params): Observable<Blob> {
    return this.http.get('/api/factures/export', { params, responseType: 'blob' });
  }

  toPay(params: Params): Observable<InvoicePage> {
    return this.http.get<InvoicePage>('/api/payables', { params });
  }

  exportToPay(params: Params): Observable<Blob> {
    return this.http.get('/api/payables/export', { params, responseType: 'blob' });
  }

  pay(factureId: string, body: PayInvoiceBody): Observable<{ warnings: string[] }> {
    return this.http.post<{ warnings: string[] }>(`/api/payables/${factureId}/pay`, body);
  }

  withoutInvoice(params: Params): Observable<UninvoicedPage> {
    return this.http.get<UninvoicedPage>('/api/payables/without-invoice', { params });
  }

  exportWithoutInvoice(params: Params): Observable<Blob> {
    return this.http.get('/api/payables/without-invoice/export', { params, responseType: 'blob' });
  }

  link(movementId: string, factureId: string): Observable<{ amount: number }> {
    return this.http.post<{ amount: number }>(`/api/payables/without-invoice/${movementId}/link`, { factureId });
  }
}

import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { PaySettings, VoucherCard, VoucherPage } from '@app/core/models/voucher.model';
import { triggerBrowserDownload } from '@app/core/services/document.service';

type Params = Record<string, string | string[]>;

/** V1.9 — /api/cash/vouchers and /api/cash/payment-settings. Errors are left to the caller. */
@Injectable({ providedIn: 'root' })
export class VoucherService {
  private http = inject(HttpClient);

  list(params: Params): Observable<VoucherPage> {
    return this.http.get<VoucherPage>('/api/cash/vouchers', { params });
  }

  export(params: Params): Observable<Blob> {
    return this.http.get('/api/cash/vouchers/export', { params, responseType: 'blob' });
  }

  card(movementId: string): Observable<VoucherCard> {
    return this.http.get<VoucherCard>(`/api/cash/vouchers/${movementId}`);
  }

  attachProof(movementId: string, file: File): Observable<VoucherCard> {
    const body = new FormData();
    body.append('file', file);
    return this.http.post<VoucherCard>(`/api/cash/vouchers/${movementId}/proof`, body);
  }

  openPdf(movementId: string, number: string): Observable<void> {
    return this.http.get(`/api/cash/vouchers/${movementId}/pdf`, { responseType: 'blob' }).pipe(map(b => show(b, `${number}.pdf`)));
  }

  settings(): Observable<PaySettings> {
    return this.http.get<PaySettings>('/api/cash/payment-settings');
  }

  saveSettings(s: PaySettings): Observable<PaySettings> {
    return this.http.put<PaySettings>('/api/cash/payment-settings', s);
  }

  openSample(): Observable<void> {
    return this.http.get('/api/cash/payment-settings/sample', { responseType: 'blob' }).pipe(map(b => show(b, 'exemple-de-bon.pdf')));
  }
}

/** A new tab, or a download when the browser blocks it (window.open returns nothing with « noopener »). */
function show(blob: Blob, name: string): void {
  const url = URL.createObjectURL(blob);
  const tab = window.open(url, '_blank');
  if (tab) tab.opener = null;
  else triggerBrowserDownload(url, name);
  setTimeout(() => URL.revokeObjectURL(url), 60_000);
}

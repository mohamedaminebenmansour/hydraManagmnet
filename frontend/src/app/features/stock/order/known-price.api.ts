import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable, catchError, of } from 'rxjs';
import { KnownPrice } from './order-line';

@Injectable({ providedIn: 'root' })
export class KnownPriceApi {
  private readonly http = inject(HttpClient);

  /** A help, not a condition: when it fails, the order can still be written. */
  of(supplierId: string | null | undefined, itemIds: string[], on: string | null | undefined, except?: string): Observable<KnownPrice[]> {
    if (!supplierId || !itemIds.length) return of([]);
    return this.http.get<KnownPrice[]>('/api/purchase-orders/known-prices',
      { params: { supplierId, itemIds: [...new Set(itemIds)], ...(on ? { on } : {}), ...(except ? { except } : {}) } }).pipe(catchError(() => of([])));
  }
}

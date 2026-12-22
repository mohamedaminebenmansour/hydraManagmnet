import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';

/** T37 A8: mirrors tn.hydra.purchase.price. */
export type PriceState = 'NO_PRICE' | 'PRICED';

export interface ToPriceLine {
  lineId: string; deliveryId: string; delivery: string; receivedOn: string | null; order: string | null; supplierName: string | null; projectName: string;
  itemName: string; uom: string; quantity: number; unitPrice: number | null; value: number | null;
  knownPrice: number | null; knownFrom: string | null; knownOn: string | null; state: PriceState;
}

export interface ToPricePage { items: ToPriceLine[]; total: number; pricedValue: number; noPrice: number; priced: number; page: number; size: number }

/** The same words as in the Excel file. */
const LOOKS: Record<PriceState, StatusLook> = {
  NO_PRICE: { label: 'Sans prix', icon: 'pi-exclamation-triangle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  PRICED: { label: 'Prix noté', icon: 'pi-check-circle', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
};
export const priceLook = (code: string): StatusLook => LOOKS[code as PriceState] ?? LOOKS.NO_PRICE;

type Params = Record<string, string | string[]>;
const URL = '/api/purchase-orders/to-price';

@Injectable({ providedIn: 'root' })
export class ToPriceApi {
  private readonly http = inject(HttpClient);

  list(params: Params): Observable<ToPricePage> { return this.http.get<ToPricePage>(URL, { params }); }

  export(params: Params): Observable<Blob> { return this.http.get(URL + '/export', { params, responseType: 'blob' }); }

  /** null takes the written price away; 0 = free of charge. */
  price(lineId: string, unitPrice: number | null): Observable<void> { return this.http.put<void>(`${URL}/${lineId}`, { unitPrice }); }
}

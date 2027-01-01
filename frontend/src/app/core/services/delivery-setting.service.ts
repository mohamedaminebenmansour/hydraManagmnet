import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T391: who answers first when a delivery is not complete; the other one may be told too. */
export type Answers = 'ORDERER' | 'STORE';
export interface DeliverySetting { answers: Answers; tellOther: boolean }

@Injectable({ providedIn: 'root' })
export class DeliverySettingService {
  private readonly http = inject(HttpClient);
  read(): Observable<DeliverySetting> { return this.http.get<DeliverySetting>('/api/delivery-settings'); }
  change(s: DeliverySetting): Observable<DeliverySetting> { return this.http.put<DeliverySetting>('/api/delivery-settings', s); }
}

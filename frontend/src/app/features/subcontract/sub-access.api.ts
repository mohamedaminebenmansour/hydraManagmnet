import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { PhoneCode } from '@app/core/services/phones.service';

/** T381 (docs/modules/subcontract/compte-du-sous-traitant.md). JOINED: his firm was joined to another one, the access must be opened again. */
export interface SubPerson {
  id: string; partyId: string; firm: string; name: string; state: 'ON' | 'WAITING' | 'JOINED' | 'CLOSED';
  phones: number; lastSeen: string | null; openedBy: string; openedAt: string; contracts: number;
}
export interface SubCode extends PhoneCode { person: string }
export interface SubFirm { id: string; name: string; contracts: number }
export interface SubAccessPage { open: boolean; mayOpen: boolean; people: SubPerson[]; firms: SubFirm[] }

@Injectable({ providedIn: 'root' })
export class SubAccessApi {
  private readonly http = inject(HttpClient);
  private readonly place = '/api/sub-accounts';

  page(): Observable<SubAccessPage> { return this.http.get<SubAccessPage>(this.place); }
  door(open: boolean): Observable<SubAccessPage> { return this.http.put<SubAccessPage>(this.place + '/door', { open }); }
  open(partyId: string, name: string): Observable<SubCode> { return this.http.post<SubCode>(this.place, { partyId, name }); }
  again(id: string): Observable<SubCode> { return this.http.post<SubCode>(`${this.place}/${id}/code`, {}); }
  close(id: string): Observable<SubAccessPage> { return this.http.post<SubAccessPage>(`${this.place}/${id}/close`, {}); }
}

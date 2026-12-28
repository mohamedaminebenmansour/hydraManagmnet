import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type Idle = 'BREAKDOWN' | 'WAITING' | 'RAIN';
export interface SiteRow { name: string; worked: number; people: number | null; hours: number; stops: string[] }
export interface SiteDone { label: string; quantity: number; unit: string; days: number }
export interface SiteLine { machine: boolean; name: string; quantity: number; hours: number; idle: Idle | null }
export interface SiteDay { first: string; last: string; what: 'HIM' | 'NOT_HIM' | 'NO_SHEET'; lines: SiteLine[]; works: SiteDone[] }
export interface ContractMonth {
  month: string; firstMonth: string; summary: string | null; people: SiteRow[]; machines: SiteRow[]; works: SiteDone[]; days: SiteDay[]; projectId: string; sheets: boolean;
}

/** T352: his people, his machines and his accepted work, read in the sheets of the day. Never an amount. */
@Injectable({ providedIn: 'root' })
export class ContractSiteApi {
  private readonly http = inject(HttpClient);
  month(contract: string, month: string | null): Observable<ContractMonth> {
    return this.http.get<ContractMonth>(`/api/subcontracts/${contract}/site`, { params: month ? { month } : {} });
  }
}

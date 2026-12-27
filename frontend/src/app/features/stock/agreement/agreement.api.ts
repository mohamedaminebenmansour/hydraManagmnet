import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';
import { ListParams } from '@app/shared/list/list-state';

/** T237 (docs/modules/purchase/agrements.md). Mirrors tn.hydra.purchase.agreement.MaterialApprovals. */
export type AgreementState = 'WAITING' | 'TO_SEND' | 'ACCEPTED' | 'NOTED' | 'REFUSED';
export type Answer = 'ACCEPTED' | 'NOTED' | 'REFUSED';
export interface Agreement {
  id: string; projectId: string; project: string; itemId: string; item: string; brand: string | null; reference: string | null; sentOn: string | null; state: AgreementState; answeredOn: string | null;
  note: string | null; days: number | null; canWrite: boolean; version: number; hasPaper?: boolean;
}
export interface Site { id: string; name: string }
export interface AgreementPage { items: Agreement[]; total: number; sites: Site[]; writes: Site[] }
export interface Item { id: string; label: string; unit: string }
export interface AgreementChange { brand: string | null; reference: string | null; sentOn: string | null; answer: Answer | null; answeredOn: string | null; note: string | null; version: number }

export const AGREEMENT_LOOK: Record<AgreementState, StatusLook> = {
  WAITING: { label: 'Chez le client', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  TO_SEND: { label: 'À envoyer', icon: 'pi-send', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  ACCEPTED: { label: 'Accepté', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  NOTED: { label: 'Accepté, remarques', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  REFUSED: { label: 'Refusé', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
};

@Injectable({ providedIn: 'root' })
export class AgreementApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/material-approvals';
  page(params: ListParams): Observable<AgreementPage> { return this.http.get<AgreementPage>(this.base, { params }); }
  excel(params: ListParams): Observable<Blob> { return this.http.get(this.base + '/export', { params, responseType: 'blob' }); }
  /** The items of the catalogue, as « Besoins » reads them. */
  items(projectId: string): Observable<{ items: Item[] }> { return this.http.get<{ items: Item[] }>('/api/item-needs', { params: { projectId } }); }
  add(line: { id: string; projectId: string; itemId: string; brand: string | null; reference: string | null; sentOn: string | null; note: string | null }): Observable<void> { return this.http.post<void>(this.base, line); }
  change(id: string, c: AgreementChange): Observable<void> { return this.http.put<void>(`${this.base}/${id}`, c); }
  remove(id: string, version: number): Observable<void> { return this.http.delete<void>(`${this.base}/${id}`, { params: { version } }); }
}

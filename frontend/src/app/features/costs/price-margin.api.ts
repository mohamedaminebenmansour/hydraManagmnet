import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';

/** T39 (docs/modules/market/marge-par-prix.md): the margin of a chantier, price by price. Every figure is the server's. */
export type PriceState = 'LOSS' | 'DEARER' | 'UNSOLD' | 'TODO' | 'SHARED' | 'OK' | 'NO_COST' | 'NOTHING';
export interface PriceRow {
  kind: 'ARTICLE' | 'LOT' | 'SITE' | 'TODO'; key: string | null; articleNo: string | null; label: string; unit: string | null; lot: string | null; price: number | null; provisional: boolean; subPrice: number | null;
  contracts: number; otherUnit: boolean; ahead: number | null; quantity: number | null; sold: number | null; sub: number | null; ours: number | null; left: number | null; percent: number | null; state: PriceState;
}
export interface PricePage {
  items: PriceRow[]; total: number; page: number; size: number; projectId: string; market: boolean; marketId: string | null;
  margin: { amount: number; percent: number | null; cost: number; costAfter: number; asOf: string; since: string | null } | null;
  losing: number; lost: number; dearer: number; ahead: number; apart: number; todo: number; noCost: number; noCostSold: number; found: { sold: number; sub: number; ours: number; left: number }; lots: string[];
}

export const PRICE_LOOK: Record<PriceState, StatusLook> = {
  LOSS: { label: 'Perd de l\'argent', icon: 'pi-arrow-down', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  DEARER: { label: 'Acheté plus cher que vendu', icon: 'pi-exclamation-triangle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  UNSOLD: { label: 'Dépensé, pas encore vendu', icon: 'pi-clock', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  TODO: { label: 'À imputer', icon: 'pi-pencil', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  SHARED: { label: 'Dépense commune', icon: 'pi-info-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  OK: { label: 'Gagne', icon: 'pi-check', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  NO_COST: { label: 'Aucun coût écrit', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  NOTHING: { label: 'Pas commencé', icon: 'pi-minus', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

@Injectable({ providedIn: 'root' })
export class PriceMarginApi {
  private readonly http = inject(HttpClient);

  page(project: string, params: Record<string, string | string[]>): Observable<PricePage> { return this.http.get<PricePage>(`/api/projects/${project}/margin`, { params }); }
  export(project: string, params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`/api/projects/${project}/margin/export`, { params, responseType: 'blob' }); }
}

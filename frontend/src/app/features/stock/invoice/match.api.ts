import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ControlPoint } from '@app/core/services/control.service';
import { StatusLook } from '@app/shared/list/grid.component';

/** T23 (D157): mirrors tn.hydra.purchase.match. */
export type LineCode = 'OVER_INVOICE' | 'SURPLUS' | 'MISSING_FACTURE' | 'MISSING_BL' | 'PARTIAL_RECEIVE' | 'QTY_MISMATCH' | 'MATCHED';

export interface LineState {
  bcLineId: string; bcId: string; order: string; supplierName: string | null; projectName: string; itemName: string; uom: string;
  ordered: number; received: number; invoiced: number; toInvoice: number; unitPrice: number | null; toInvoiceValue: number | null; state: LineCode;
}

export interface LinePage { items: LineState[]; total: number; toInvoiceValue: number | null; overValue: number | null; statusCounts: Record<string, number>; page: number; size: number }

/** soft: said, but nobody has to explain it. */
export interface Gap { code: string; text: string; soft: boolean }

export interface Compared {
  line: {
    id: string; description: string; uom: string | null; qty: number; unitPrice: number | null; amount: number | null; linked: boolean;
    orderUom: string | null; ordered: number | null; received: number | null; here: number | null; before: number | null; orderPrice: number | null;
  };
  gaps: Gap[];
}

export interface Match {
  needs: 'NOTHING' | 'REASON' | 'BLOCKED'; lines: Compared[]; gaps: Gap[]; reason: string | null; acceptedBy: string | null; acceptedAt: string | null;
  /** T124: the checks of the company, on a draft. */
  points?: ControlPoint[];
}

export type MatchMode = 'WARN' | 'REASON' | 'BLOCK';
export interface Rule { mode: MatchMode; pricePct: number; priceMax: number }

/** One word per state, the same as in the Excel file. Colour, icon and word together. */
const LOOKS: Record<LineCode, StatusLook> = {
  OVER_INVOICE: { label: 'Facturé plus que reçu', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  SURPLUS: { label: 'Livré en trop, à décider', icon: 'pi-question-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  QTY_MISMATCH: { label: 'Écart avec le stock', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  MISSING_FACTURE: { label: 'Reçu, à facturer', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  PARTIAL_RECEIVE: { label: 'Reçu en partie', icon: 'pi-truck', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  MISSING_BL: { label: 'Pas encore reçu', icon: 'pi-history', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  MATCHED: { label: 'Conforme', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
};
export const LINE_CODES = Object.keys(LOOKS) as LineCode[];
export const lineLook = (code: string): StatusLook => LOOKS[code as LineCode] ?? LOOKS.MISSING_BL;

const QTY = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 3 });
/** `1 250,5`. An unknown quantity is « — », never 0. */
export const qtyText = (n: number | null | undefined): string => n == null ? '—' : QTY.format(n).replace(/\u202f/g, '\u00a0');

type Params = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class MatchApi {
  private readonly http = inject(HttpClient);

  of(factureId: string): Observable<Match> { return this.http.get<Match>(`/api/factures/${factureId}/match`); }

  /** T124: what the company says of a date in a closed month, while the invoice is typed. */
  month(projectId: string, date: string, ttc: number): Observable<ControlPoint[]> { return this.http.get<ControlPoint[]>('/api/factures/month-check', { params: { projectId, date, ttc } }); }

  toInvoice(bcId: string): Observable<LineState[]> { return this.http.get<LineState[]>('/api/factures/to-invoice', { params: { bcId } }); }

  list(params: Params): Observable<LinePage> { return this.http.get<LinePage>('/api/purchase-orders/match', { params }); }

  export(params: Params): Observable<Blob> { return this.http.get('/api/purchase-orders/match/export', { params, responseType: 'blob' }); }

  rule(): Observable<Rule> { return this.http.get<Rule>('/api/factures/match-rule'); }

  changeRule(rule: Rule): Observable<Rule> { return this.http.put<Rule>('/api/factures/match-rule', rule); }
}

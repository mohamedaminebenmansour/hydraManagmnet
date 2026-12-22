import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { PayChoice } from '@app/core/models/voucher.model';
import { NextLine } from '@app/shared/ui/next.component';

/** T21 (D156): mirrors tn.hydra.cash.operation. */
export type OperationKind = 'OUT' | 'IN' | 'TRANSFER';

export interface Who { partyId: string; name: string; type: string; factureId: string | null; reference: string | null; leftToPay: number | null }

export interface OpenInvoice {
  id: string; reference: string | null; dueDate: string | null; leftToPay: number; projectId: string; projectName: string;
}

export interface Prepared {
  accountId: string | null; accountOrigin: string | null;
  partyId: string | null; partyName: string | null; partyType: string | null;
  projectId: string | null; projectName: string | null; bcId: string | null;
  amount: number | null; amountOrigin: string | null; label: string | null; partLabel: string | null;
  paymentMode: string | null; invoice: OpenInvoice | null; openInvoices: OpenInvoice[];
}

export interface DraftExtra { factureId: string | null; bcId: string | null; noInvoiceReason: string | null; refusal: string | null; canCancel: boolean;
  /** The request waits for a visa and nobody approved it yet: its author may take it back. */
  canTakeBack?: boolean;
  forPartyId?: string | null; deliveryRefs?: string | null }

export interface Preview { lines: NextLine[]; canSend: boolean; canPost: boolean;
  /** T57: no document explains this payment yet. */
  noSource?: boolean }

export interface OperationBody {
  key: string; kind: OperationKind; send: boolean; replaces: string | null; amount: number; date: string;
  fromPotId: string | null; toPotId: string | null; projectId: string | null; partyId: string | null; factureId: string | null;
  bcId: string | null; label: string | null; note: string | null; claimedAmount: number | null; varianceReason: string | null;
  noInvoiceReason: string | null; nature: string | null; moneyKind: string | null; invoiceRef: string | null; voucherNo: string | null;
  paymentMode: string | null; paymentRef: string | null; mode: PayChoice | null;
  /** ST16 « Pour qui ? »: the subcontractor this payment is made for; null = for us. */
  forPartyId: string | null;
  /** T37 A4: numbers of the delivery notes paid, as typed; the server separates them. */
  deliveryRefs: string | null;
  /** T37 A6: the cancelled payment this one does again; its bon will name the old one. */
  redoes: string | null;
}

export interface OperationResult { id: string; state: 'DRAFT' | 'SENT' | 'DONE' | 'IN_TRANSIT' | 'CANCELLED'; warnings: string[] }

/** Mirrors tn.hydra.cash.operation.MoneyChain. id is empty when this person may not open the page. */
export interface ChainLink {
  code: 'ORDER' | 'DELIVERY' | 'INVOICE' | 'VISA' | 'PAYMENT' | 'RECEIPT' | 'BANK' | 'BOX' | 'SITE';
  state: 'DONE' | 'NOW' | 'TODO' | 'NONE' | 'BAD'; text: string; date: string | null; id: string | null;
}

const API = '/api/cash/operations';

/** Empty values are left out of the address: « unknown » is not « empty ». */
function params(o: Record<string, string | number | null | undefined>): Record<string, string | number> {
  return Object.fromEntries(Object.entries(o).filter(([, v]) => v != null && v !== '')) as Record<string, string | number>;
}

@Injectable({ providedIn: 'root' })
export class OperationApi {
  private readonly http = inject(HttpClient);

  who(q: string): Observable<Who[]> { return this.http.get<Who[]>(`${API}/who`, { params: params({ q }) }); }

  prepare(kind: OperationKind, partyId: string | null, factureId: string | null): Observable<Prepared> {
    return this.http.get<Prepared>(`${API}/prepare`, { params: params({ kind, partyId, factureId }) });
  }

  chain(id: string): Observable<ChainLink[]> { return this.http.get<ChainLink[]>(`/api/cash/movements/${id}/chain`); }

  draft(id: string): Observable<DraftExtra> { return this.http.get<DraftExtra>(`${API}/${id}`); }

  labels(kind: OperationKind, q: string, partyId: string | null, projectId: string | null): Observable<string[]> {
    return this.http.get<string[]>(`${API}/labels`, { params: params({ kind, q, partyId, projectId }) });
  }

  check(o: Record<string, string | number | null>): Observable<Preview> { return this.http.get<Preview>(`${API}/check`, { params: params(o) }); }

  /** ST16: the subcontractors with a contract on this chantier (« Pour qui ? »). */
  forWhom(projectId: string): Observable<{ id: string; label: string }[]> {
    return this.http.get<{ id: string; label: string }[]>('/api/subcontracts/on-site', { params: { projectId } });
  }

  save(body: OperationBody): Observable<OperationResult> { return this.http.post<OperationResult>(API, body); }

  cancel(id: string, reason: string | null): Observable<OperationResult> {
    return this.http.post<OperationResult>(`${API}/${id}/cancel`, { reason });
  }
}

/** What is said once the server answered. */
export const SENT: Record<OperationResult['state'], string> = {
  SENT: 'Paiement envoyé. Il attend sa validation.', DONE: 'Opération enregistrée.', IN_TRANSIT: "Envoyé. L'argent est en route jusqu'à sa réception.",
  DRAFT: 'Brouillon enregistré.', CANCELLED: 'Demande abandonnée.',
};

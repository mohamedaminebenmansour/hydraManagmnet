import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { PayChoice } from '@app/core/models/voucher.model';
import { ControlPoint } from '@app/core/services/control.service';
import { TaxInForce } from '@app/core/services/purchase-tax.service';
import { NextLine } from '@app/shared/ui/next.component';

/** T101 (docs/modules/cash/retenue-a-la-source.md): what is kept for the State on this payment. why: nothing is, and here is why. Mirrors PaymentWithholding.Proposal. */
export interface Withheld {
  ruleId: string | null; name: string | null; origin: 'PARTY' | 'CHOSEN' | 'NONE' | 'UNKNOWN'; why: string | null; rate: number | null;
  settled: number; base: number; expected: number; amount: number; net: number;
}
/** What the payer decided. All empty: the rule of the third party. */
export interface WithheldChoice { ruleId: string | null; none: boolean; amount: number | null; reason: string | null }
export const USUAL_RULE: WithheldChoice = { ruleId: null, none: false, amount: null, reason: null };

/** T21 (D156): mirrors tn.hydra.cash.operation. */
export type OperationKind = 'OUT' | 'IN' | 'TRANSFER';

export interface Who { partyId: string; name: string; type: string; factureId: string | null; reference: string | null; leftToPay: number | null }

export interface OpenInvoice {
  id: string; reference: string | null; dueDate: string | null; leftToPay: number; projectId: string; projectName: string;
  /** Where the invoice is: « Détail » shows it. Absent from an older answer. */
  netToPay?: number; paid?: number; inProgress?: number;
}

export interface Prepared {
  accountId: string | null; accountOrigin: string | null; onlyAccountId?: string | null;
  partyId: string | null; partyName: string | null; partyType: string | null;
  projectId: string | null; projectName: string | null; bcId: string | null;
  amount: number | null; amountOrigin: string | null; label: string | null; partLabel: string | null;
  paymentMode: string | null; invoice: OpenInvoice | null; openInvoices: OpenInvoice[];
}

export interface DraftExtra { factureId: string | null; bcId: string | null; noInvoiceReason: string | null; refusal: string | null; canCancel: boolean;
  /** The request waits for a visa and nobody approved it yet: its author may take it back. */
  canTakeBack?: boolean;
  /** T126: why this person may not validate this receipt or transfer; null when they may. */
  otherMustPost?: string | null;
  forPartyId?: string | null; deliveryRefs?: string | null; withheld?: { ruleId: string | null; amount: number; expected: number; reason: string | null } | null }

export interface Preview { lines: NextLine[]; canSend: boolean; canPost: boolean;
  /** T57: no document explains this payment yet. */
  noSource?: boolean;
  /** T101. rules: what may be chosen instead. */
  withholding?: Withheld | null; rules?: TaxInForce[];
  /** D249: the checks of the company that want a reason; those that warn or block are lines. */
  points?: ControlPoint[];
  /** T325: the box that has not enough money. start: it never held any in HYDRA. */
  missing?: MissingMoney | null }

export interface MissingMoney { potId: string; name: string; start: boolean; mayCount: boolean }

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
  withholding: WithheldChoice | null;
  /** D249: why the person goes on although a check asked. */
  controlReason: string | null;
  /** T431: a paper follows this request, so « aucun document » is not said. */
  paper: boolean | null;
}

export interface OperationResult { id: string; state: 'DRAFT' | 'SENT' | 'DONE' | 'IN_TRANSIT' | 'CANCELLED'; warnings: string[] }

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

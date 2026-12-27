/** V1.3 (D143) — supplier invoices to pay: types of /api/payables and /api/factures, and their labels. */
import { ICONS } from '@app/shared/ui/icons';

export type DueBand = 'LATE' | 'WEEK' | 'LATER' | 'NONE';

export interface InvoiceRow {
  id: string;
  projectId: string;
  projectName: string;
  supplierPartyId: string | null;
  supplierName: string | null;
  bcId: string | null;
  bcReference: string | null;
  status: 'DRAFT' | 'VALIDATED' | 'CANCELLED';
  reference: string | null;
  invoiceDate: string;
  dueDate: string | null;
  dueBand: DueBand;
  daysLate: number | null;
  amountTtc: number | null;
  netToPay: number | null;
  paid: number;
  inProgress: number;
  leftToPay: number | null;
  lineCount: number;
}

/** T149: one line of « On doit ». SUBCONTRACT: validated work whose invoice has not come; id is the contract; its due date is the one of his contract (T177), none when it says nothing. */
export type PayableKind = 'INVOICE' | 'SUBCONTRACT';
export interface PayableRow {
  kind: PayableKind; id: string; projectId: string; projectName: string; supplierPartyId: string | null; supplierName: string | null;
  reference: string | null; invoiceDate: string | null; dueDate: string | null; dueBand: DueBand; daysLate: number | null;
  netToPay: number | null; paid: number | null; inProgress: number | null; leftToPay: number;
  /** T177: where the due date of his contract comes from, or what it waits for; waitingClient: the part that waits for the client. */
  note?: string | null; waitingClient?: number | null;
}
/** waiting: the part of totalLeft whose invoice has not come. */
export interface PayablePage { items: PayableRow[]; total: number; totalLeft: number; waiting: number; page: number; size: number }

export const PAYABLE_KINDS: Record<PayableKind, string> = { INVOICE: 'Facture', SUBCONTRACT: 'Travail validé, facture à recevoir' };

/** T149: one line of « On nous doit » (tn.hydra.market.MarketOwed). date: the day it is expected, or the day that went by when LATE. */
export type OwedState = 'LATE' | 'DATED' | 'UNDATED';
export interface OwedRow { id: string; marketId: string; kind: string; label: string; who: string; date: string | null; state: OwedState; amount: number; why: string }
export interface OwedPage { items: OwedRow[]; total: number; totalAmount: number; page: number; size: number }

export const OWED_KINDS: Record<string, string> = { BILL: 'Décompte', ADVANCE: 'Avance', RETENTION: 'Retenue de garantie', CAUTION: 'Caution bloquée' };

export interface InvoicePage {
  items: InvoiceRow[];
  total: number;
  totalAmount: number;
  totalLeft: number;
  page: number;
  size: number;
}

/** A supplier payment with a part no invoice explains yet. */
export interface UninvoicedRow {
  movementId: string;
  number: string | null;
  date: string;
  supplierId: string;
  supplierName: string;
  projectId: string | null;
  projectName: string | null;
  potName: string | null;
  amount: number;
  notInvoiced: number;
  reason: string | null;
  state: 'PAID' | 'IN_PROGRESS';
}

export interface UninvoicedPage {
  items: UninvoicedRow[];
  total: number;
  totalAmount: number;
  page: number;
  size: number;
}

export interface StateLook { label: string; icon: string; color: string; soft: string }

export function dueLook(band: string): StateLook {
  switch (band) {
    case 'LATE': return { label: 'En retard', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' };
    case 'WEEK': return { label: 'Sous 7 jours', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' };
    case 'LATER': return { label: 'Plus tard', icon: 'pi-calendar', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)' };
    default: return { label: 'Sans échéance', icon: 'pi-minus-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
  }
}

export function owedLook(state: string): StateLook {
  switch (state) {
    case 'LATE': return { label: 'Date passée', icon: ICONS.late, color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' };
    case 'DATED': return { label: 'Attendu', icon: ICONS.month, color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' };
    default: return { label: 'Sans date', icon: ICONS.none, color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
  }
}

export function uninvoicedLook(state: string): StateLook {
  return state === 'PAID'
    ? { label: 'Payé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' }
    : { label: 'En validation', icon: 'pi-hourglass', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' };
}

export function invoicePaymentLook(state: string): StateLook {
  switch (state) {
    case 'PAID': return { label: 'Payé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' };
    case 'IN_PROGRESS': return { label: 'En validation', icon: 'pi-hourglass', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' };
    default: return { label: 'Sans effet (refusé ou annulé)', icon: 'pi-ban', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
  }
}

/** Why « Payer » cannot be sent yet, or null. The server checks the amount again. */
export function payProblem(amount: number | null, left: number, potId: string | null): string | null {
  if (!potId) return 'Choisissez le compte ou la caisse qui paie.';
  if (amount == null || amount <= 0) return 'Saisissez le montant.';
  if (Math.round(amount * 1000) > Math.round(left * 1000)) return 'Le montant dépasse ce qui reste à payer.';
  return null;
}

/** Local day as yyyy-MM-dd (toISOString would give the day before, just after midnight). */
export function localDay(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

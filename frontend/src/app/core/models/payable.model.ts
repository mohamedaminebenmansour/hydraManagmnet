import { PayChoice } from './voucher.model';
/** V1.3 (D143) — supplier invoices to pay: types of /api/payables and /api/factures, and their labels. */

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

export interface PayInvoiceBody {
  fromPotId: string;
  amount: number;
  movementDate: string;
  paymentMode: string;
  paymentRef: string | null;
  note: string | null;
  mode?: PayChoice | null;
}

/** What the payment dialog needs to know about the invoice. */
export interface InvoiceToPay {
  id: string;
  reference: string | null;
  supplierName: string | null;
  leftToPay: number;
}

export interface StateLook { label: string; icon: string; color: string; soft: string }

export function dueLook(band: string): StateLook {
  switch (band) {
    case 'LATE': return { label: 'En retard', icon: 'pi-exclamation-triangle', color: '#b91c1c', soft: '#fef2f2' };
    case 'WEEK': return { label: 'Sous 7 jours', icon: 'pi-clock', color: '#b45309', soft: '#fffbeb' };
    case 'LATER': return { label: 'Plus tard', icon: 'pi-calendar', color: '#1d4ed8', soft: '#eff6ff' };
    default: return { label: 'Sans échéance', icon: 'pi-minus-circle', color: '#475569', soft: '#f1f5f9' };
  }
}

export function uninvoicedLook(state: string): StateLook {
  return state === 'PAID'
    ? { label: 'Payé', icon: 'pi-check-circle', color: '#15803d', soft: '#f0fdf4' }
    : { label: 'En validation', icon: 'pi-hourglass', color: '#7c3aed', soft: '#f5f3ff' };
}

export function invoicePaymentLook(state: string): StateLook {
  switch (state) {
    case 'PAID': return { label: 'Payé', icon: 'pi-check-circle', color: '#15803d', soft: '#f0fdf4' };
    case 'IN_PROGRESS': return { label: 'En validation', icon: 'pi-hourglass', color: '#7c3aed', soft: '#f5f3ff' };
    default: return { label: 'Sans effet (refusé ou annulé)', icon: 'pi-ban', color: '#475569', soft: '#f1f5f9' };
  }
}

/** Why « Payer » cannot be sent yet, or null. The server checks the amount again. */
export function payProblem(amount: number | null, left: number, potId: string | null): string | null {
  if (!potId) return 'Choisissez le compte ou la caisse qui paie.';
  if (amount == null || amount <= 0) return 'Saisissez le montant à payer.';
  if (Math.round(amount * 1000) > Math.round(left * 1000)) return 'Le montant dépasse ce qui reste à payer.';
  return null;
}

/** Local day as yyyy-MM-dd (toISOString would give the day before, just after midnight). */
export function localDay(d: Date): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`;
}

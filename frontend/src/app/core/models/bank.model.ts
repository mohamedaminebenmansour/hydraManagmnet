/** V1.2 (D140) — bank statements, bank lines and « à expliquer ». Mirrors tn.hydra.cash.bank. */

export interface BankProfile {
  headerRow: number;
  date: number | null;
  valueDate: number | null;
  label: number | null;
  debit: number | null;
  credit: number | null;
  amount: number | null;
  balance: number | null;
}

export interface BankPreview {
  rows: string[][];
  guessed: BankProfile | null;
  saved: BankProfile | null;
  rowCount: number;
}

export interface BankImportResult {
  statementId: string;
  linesRead: number;
  linesNew: number;
  linesSkipped: number;
  matched: number;
  unexplained: number;
  openingBalance: number | null;
  closingBalance: number | null;
  forced: boolean;
}

export interface BankAccountSummary {
  potId: string;
  name: string;
  bankName: string | null;
  statementDate: string | null;
  bankBalance: number | null;
  hydraBalance: number | null;
  gap: number | null;
  unexplained: number;
  unexplainedTotal: number;
  age0to30: number;
  age31to90: number;
  ageOver90: number;
}

export type AgeBand = '0_30' | '31_90' | 'OVER_90';

export interface BankLine {
  id: string;
  potId: string;
  potName: string;
  opDate: string;
  valueDate: string | null;
  label: string;
  amount: number;
  balance: number | null;
  status: 'UNMATCHED' | 'MATCHED' | 'EXPLAINED';
  movementId: string | null;
  movementNumber: string | null;
  matchedAuto: boolean;
  ageDays: number;
  ageBand: AgeBand;
}

export interface BankLinePage {
  items: BankLine[];
  total: number;
  totalAmount: number;
  page: number;
  size: number;
}

export interface BankProposal {
  movementId: string;
  number: string | null;
  movementDate: string;
  label: string | null;
  amount: number;
  partyName: string | null;
  daysApart: number;
}

export interface StateLook { label: string; icon: string; color: string; soft: string }

/** State of a line for the table: linked, or « à expliquer » by age (colour + icon + word). */
export function bankLineLook(state: string): StateLook {
  switch (state) {
    case 'MATCHED': return { label: 'Rapprochée', icon: 'pi-check-circle', color: '#15803d', soft: '#f0fdf4' };
    case '0_30': return { label: 'À expliquer (< 30 j)', icon: 'pi-question-circle', color: '#1d4ed8', soft: '#eff6ff' };
    case '31_90': return { label: 'À expliquer (31–90 j)', icon: 'pi-clock', color: '#b45309', soft: '#fffbeb' };
    case 'OVER_90': return { label: 'À expliquer (> 90 j)', icon: 'pi-exclamation-triangle', color: '#b91c1c', soft: '#fef2f2' };
    default: return { label: state, icon: 'pi-circle', color: '#475569', soft: '#f1f5f9' };
  }
}

/** The value shown in the « État » column. */
export function bankLineState(l: Pick<BankLine, 'status' | 'ageBand'>): string {
  return l.status === 'UNMATCHED' ? l.ageBand : 'MATCHED';
}

/** The columns a person can choose for the import, in the order of the picker. */
export const BANK_FIELDS: { key: keyof Omit<BankProfile, 'headerRow'>; label: string; required: boolean }[] = [
  { key: 'date', label: 'Date', required: true },
  { key: 'label', label: 'Libellé', required: true },
  { key: 'debit', label: 'Débit', required: false },
  { key: 'credit', label: 'Crédit', required: false },
  { key: 'amount', label: 'Montant (signé)', required: false },
  { key: 'balance', label: 'Solde', required: false },
  { key: 'valueDate', label: 'Date de valeur', required: false },
];

/** Usable = date, label and either one signed amount or debit + credit (same rule as the server). */
export function profileUsable(p: BankProfile | null): boolean {
  return !!p && p.date != null && p.label != null && (p.amount != null || (p.debit != null && p.credit != null));
}

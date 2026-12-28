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
  /** D141: created from the bank, waits for « Vu » (mode REVIEW). */
  toReview: boolean;
  /** D141: proposed by this person, waits for a second person (mode APPROVAL). */
  proposedBy: string | null;
  proposedLabel: string | null;
  /** D154: number of operations this line pays, 0 when it is linked to one only. */
  parts: number;
  /** BL9: who and which delivery note a waiting proposal says. */
  proposedPartyId?: string | null;
  proposedParty?: string | null;
  proposedRefs?: string | null;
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

/** T133: an operation that may be this bank line, written on another date, another account or with another amount. */
export interface BankTwin {
  movementId: string;
  number: string | null;
  movementDate: string;
  label: string | null;
  amount: number;
  partyName: string | null;
  potName: string;
  sameCheque: boolean;
  sameAccount: boolean;
  sameAmount: boolean;
  canLink: boolean;
}

/** D154: an operation of HYDRA that the imported statements should show and do not. */
export interface BankUnseen {
  movementId: string;
  number: string | null;
  movementDate: string;
  label: string | null;
  partyName: string | null;
  potName: string;
  amount: number;
  ageDays: number;
}

export interface BankUnseenPage {
  items: BankUnseen[];
  total: number;
  totalAmount: number;
  page: number;
  size: number;
}

/** One bank account of an operation; seenOn null: no statement shows it yet. */
export interface BankSeen { potName: string; seenOn: string | null }

export interface StateLook { label: string; icon: string; color: string; soft: string }

/** State of a line for the table: linked, or « à expliquer » by age (colour + icon + word). */
export function bankLineLook(state: string): StateLook {
  switch (state) {
    case 'MATCHED': return { label: 'Rapprochée', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' };
    case 'TO_REVIEW': return { label: 'À vérifier', icon: 'pi-eye', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' };
    case 'TO_APPROVE': return { label: 'À valider', icon: 'pi-user-plus', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' };
    case '0_30': return { label: 'À expliquer (< 30 j)', icon: 'pi-question-circle', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)' };
    case '31_90': return { label: 'À expliquer (31–90 j)', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' };
    case 'OVER_90': return { label: 'À expliquer (> 90 j)', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' };
    default: return { label: state, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
  }
}

/** The value shown in the « État » column. */
export function bankLineState(l: Pick<BankLine, 'status' | 'ageBand'> & Partial<Pick<BankLine, 'toReview' | 'proposedBy'>>): string {
  if (l.status === 'UNMATCHED') return l.proposedBy ? 'TO_APPROVE' : l.ageBand;
  return l.toReview ? 'TO_REVIEW' : 'MATCHED';
}

/** D141 — how a movement created from a bank line is controlled, chosen by the gérant. */
export type BankCreateControl = 'NONE' | 'REVIEW' | 'APPROVAL';

export interface CashSettings {
  selfPostLimit: number;
  /** D354: total of 30 days to the account of a partner; above, the gérant sends it. */
  partnerTransferLimit: number;
  bankCreateControl: BankCreateControl;
  /** D144: a count gap up to this amount is written off at once. */
  gapTolerance: number;
  /** T350: total of 30 days of the small missing amounts accepted without a decision, for one box or one person. */
  smallGapTotal?: number;
  /** D145: a bank transfer needs an approved RIB. */
  requireRib: boolean;
  /** T92 (D219): ON at the start, the gérant can switch it off. */
  buyersCreateParty: boolean;
}

export const BANK_CONTROL_OPTIONS: { value: BankCreateControl; label: string; hint: string }[] = [
  { value: 'NONE', label: 'Aucun contrôle',
    hint: "L'opération est créée tout de suite. Pour une petite société où une seule personne tient la banque." },
  { value: 'REVIEW', label: 'Vérification après (recommandé)',
    hint: "Créée tout de suite ; au-delà du seuil, le gérant ou la Direction la voit dans « Mes actions » et clique « Vu »." },
  { value: 'APPROVAL', label: 'Deuxième personne avant',
    hint: "Au-delà du seuil, l'opération est seulement proposée ; une autre personne la valide. Pour les sociétés avec plusieurs trésoriers." },
];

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

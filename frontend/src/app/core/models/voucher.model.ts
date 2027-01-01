import { StatusLook } from '@app/shared/list/grid.component';

/** V1.9 (D150) — the « bon pour paiement » and the payment modes of the company. Mirrors tn.hydra.cash.voucher. */
export type ProofKind = 'SIGNED' | 'BANK' | 'DOCUMENT' | 'NONE';
export type FieldType = 'TEXT' | 'NUMBER' | 'DATE' | 'CHOICE';

export interface PayField { key: string | null; label: string; type: FieldType; required: boolean; options: string[] }

/** kind: the fixed family the controls know (PaymentMode); label: the name the company gives. */
export interface PayMode { id: string | null; kind: string; label: string; proof: ProofKind; active: boolean; fields: PayField[] }

export interface PaySettings {
  title: string;
  footer: string | null;
  paper: 'A5' | 'A4';
  hidden: string[];
  /** Asked for every mode. */
  fields: PayField[];
  modes: PayMode[];
  /** T432: the company writes its own bon by hand; absent or false: HYDRA makes it. */
  own?: boolean;
  version: number;
}

/** What is sent with a payment. */
export interface PayChoice { modeId: string; details: Record<string, string> }

/** The choice on the screen: problem says what is still missing (null = complete). */
export interface PayChoiceState { choice: PayChoice; kind: string; reference: string; problem: string | null; own?: boolean }

export interface VoucherCard {
  movementId: string;
  number: string;
  state: VoucherState;
  modeLabel: string | null;
  proof: ProofKind;
  details: { label: string; value: string }[];
  missing: string[];
  documentId: string | null;
  proofDocumentId: string | null;
  /** The number is the one of the paper written by hand. */
  ownPaper?: boolean;
  links?: VoucherLinks;
  /** T431: how the amount was found, the day it was asked; empty when nothing was calculated. sign 0: a total. */
  reckoning?: SumLine[];
}

export interface SumLine { label: string; amount: number; sign: number }

/** T37 A6 (D178): the bon this one replaces, and the one that replaces it. difference: new amount − old amount. */
export interface VoucherLink { movementId: string; number: string; amount: number; difference: number; reason: string }

/** cancelledFor: why this bon was cancelled, while nothing replaces it yet; null = it cannot be done again. */
export interface VoucherLinks { replaces: VoucherLink | null; replacedBy: VoucherLink | null; cancelledFor: string | null }

export type VoucherState = 'PENDING' | 'PAID' | 'REFUSED' | 'CANCELLED';

export interface VoucherRow {
  movementId: string;
  number: string | null;
  paymentNumber: string | null;
  date: string;
  beneficiary: string | null;
  projectId: string | null;
  projectName: string | null;
  label: string | null;
  mode: string | null;
  amount: number;
  state: VoucherState;
  missing: string[];
}

export interface VoucherPage { items: VoucherRow[]; total: number; totalAmount: number; page: number; size: number }

export const PROOF_OPTIONS: { value: ProofKind; label: string }[] = [
  { value: 'SIGNED', label: 'Bon signé par le bénéficiaire' },
  { value: 'BANK', label: 'Ligne du relevé bancaire' },
  { value: 'DOCUMENT', label: 'Document à joindre' },
  { value: 'NONE', label: 'Aucun' },
];

export const FIELD_TYPE_OPTIONS: { value: FieldType; label: string }[] = [
  { value: 'TEXT', label: 'Texte' },
  { value: 'NUMBER', label: 'Nombre' },
  { value: 'DATE', label: 'Date' },
  { value: 'CHOICE', label: 'Liste de choix' },
];

/** The blocks of the bon a company may hide. */
export const BON_BLOCKS: { value: string; label: string }[] = [
  { value: 'COMPANY', label: 'Logo et identité de la société' },
  { value: 'WORDS', label: 'Montant en lettres' },
  { value: 'INVOICE', label: 'Facture et reste à payer' },
  { value: 'LOT', label: 'Lot et article' },
  { value: 'RIB', label: 'Fin du RIB du bénéficiaire' },
  { value: 'NOTE', label: 'Remarque' },
];

const MISSING: Record<string, string> = {
  SIGNED: 'Bon signé', BANK: 'Ligne de la banque', DOCUMENT: 'Justificatif', INVOICE: 'Facture',
};

export function missingLabel(missing: readonly string[]): string {
  return missing.map(m => MISSING[m] ?? m).join(', ');
}

export function voucherLook(state: string): StatusLook {
  switch (state) {
    case 'PAID': return { label: 'Payé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' };
    case 'REFUSED': return { label: 'Refusé', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' };
    case 'CANCELLED': return { label: 'Annulé', icon: 'pi-ban', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
    default: return { label: 'À valider', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' };
  }
}

/** The fields to fill for a mode: its own, then those of every bon. */
export function fieldsOf(s: PaySettings, mode: PayMode | null): PayField[] {
  return mode ? [...mode.fields, ...s.fields] : [];
}

/** The mode proposed first: the last one used, else the wanted family, else the first one. */
export function firstMode(s: PaySettings, lastId: string | null, kind: string | null): PayMode | null {
  const active = s.modes.filter(m => m.active);
  return active.find(m => m.id === lastId) ?? active.find(m => m.kind === kind) ?? active[0] ?? null;
}

export function toChoice(s: PaySettings, mode: PayMode | null, typed: Readonly<Record<string, string>>): PayChoiceState | null {
  if (!mode?.id) return null;
  const details: Record<string, string> = {};
  let problem: string | null = null;
  for (const f of fieldsOf(s, mode)) {
    const v = (typed[f.key ?? ''] ?? '').trim();
    if (v) details[f.key ?? ''] = v;
    else if (f.required) problem ??= `Remplissez « ${f.label} ».`;
  }
  return { choice: { modeId: mode.id, details }, kind: mode.kind, reference: details['ref'] ?? '', problem };
}

/** Checked before sending, so the message comes next to the form. The server checks again. */
export function settingsProblem(s: PaySettings): string | null {
  if (!s.title.trim()) return 'Indiquez le titre du bon.';
  if (!s.modes.some(m => m.active)) return 'Gardez au moins un mode de paiement actif.';
  const names = s.modes.map(m => m.label.trim().toLowerCase());
  if (names.some(n => !n)) return 'Donnez un nom à chaque mode de paiement.';
  if (new Set(names).size < names.length) return 'Deux modes de paiement ont le même nom.';
  for (const f of [...s.fields, ...s.modes.flatMap(m => m.fields)]) {
    if (!f.label.trim()) return 'Donnez un nom à chaque champ.';
    if (f.type === 'CHOICE' && !f.options.some(o => o.trim())) return `Écrivez les choix possibles de « ${f.label} ».`;
  }
  return null;
}

/** V1.5 (D145) — RIB of a third party. Mirrors tn.hydra.cash.rib. */
export interface Rib {
  id: string;
  rib: string;
  bankName: string | null;
  accountName: string | null;
  status: 'PROPOSED' | 'ACTIVE' | 'REFUSED' | 'CANCELLED' | 'REPLACED';
  reason: string | null;
  proposedByName: string;
  proposedAt: string;
  decidedByName: string | null;
  decidedAt: string | null;
  checkedHow: RibCheck | null;
  decisionNote: string | null;
  ownApproval: boolean;
  keyWarning: boolean;
  mine: boolean;
}

export interface RibState { active: Rib | null; waiting: Rib | null; history: Rib[]; canDecide: boolean; warnings: string[] }

export interface PaymentRib {
  transfer: boolean;
  paid: boolean;
  rib: string | null;
  bankName: string | null;
  accountName: string | null;
  warnings: string[];
  account?: AccountLook | null;
}

/** T461: is the account of this transfer sure? Mirrors AccountCheck.Look. state: ASK somebody must look, SEEN somebody did. */
export interface AccountLook {
  state: 'ASK' | 'SEEN' | null;
  text: string | null;
  nowRib: string | null;
  nowBank: string | null;
  otherRib: string | null;
  otherBank: string | null;
  otherIsNew: boolean;
  mayAnswer: boolean;
  alone: boolean;
  by: string | null;
  at: string | null;
  how: string | null;
  reason: string | null;
}

export type RibCheck = 'PHONE' | 'DOCUMENT' | 'IN_PERSON';

export const RIB_CHECKS: { value: RibCheck; label: string }[] = [
  { value: 'PHONE', label: 'J\'ai appelé le tiers à son numéro habituel' },
  { value: 'IN_PERSON', label: 'Le tiers me l\'a confirmé en personne' },
  { value: 'DOCUMENT', label: 'J\'ai l\'attestation de RIB de la banque' },
];

export const RIB_STATUS: Record<Rib['status'], string> = {
  PROPOSED: 'À valider', ACTIVE: 'Validé', REFUSED: 'Refusé', CANCELLED: 'Annulé', REPLACED: 'Remplacé',
};

/** « 00 000 0000000000001 01 »: bank, branch, account, key. A masked number is left as it is. */
export function formatRib(rib: string | null): string {
  if (!rib) return '';
  return /^\d{20}$/.test(rib) ? `${rib.slice(0, 2)} ${rib.slice(2, 5)} ${rib.slice(5, 18)} ${rib.slice(18)}` : rib;
}

/** The end of the number is what people compare: « 00 000 0000000000001 » and « 01 ». */
export function ribParts(rib: string | null): { start: string; end: string } {
  const t = (rib ?? '').trim();
  return { start: formatRib(t.length === 20 ? t : null).slice(0, -6) || t.slice(0, -4), end: t.length === 20 ? formatRib(t).slice(-6) : t.slice(-4) };
}

/** What stops the form, or null. Spaces, dots and dashes are accepted. */
export function ribProblem(typed: string): string | null {
  const digits = typed.replace(/[\s.-]/g, '');
  if (!digits) return 'Tapez le RIB.';
  return /^\d{20}$/.test(digits) ? null : `Le RIB doit avoir 20 chiffres (${digits.length} tapés).`;
}

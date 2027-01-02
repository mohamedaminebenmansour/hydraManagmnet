import { PayChoice } from './voucher.model';
/**
 * ============================================================================
 *  CASH MODELS — trésorerie (caisses, mouvements, sous-traitants)
 * ============================================================================
 *  Phase 1 UI for the /api/cash/* + /api/parties backend APIs.
 *  Language: Tunisian BTP — "Caisse", "Opération", "Sous-traitant".
 * ============================================================================
 */

export type PotType = 'COMPANY' | 'PROJECT' | 'BANK' | 'CURRENT';
/** Money that can be counted: neither a bank nor a current account (D180). */
export const isBox = (p: { type: string }): boolean => p.type === 'COMPANY' || p.type === 'PROJECT';
export type MovementType = 'IN' | 'OUT' | 'TRANSFER';
export type MovementStatus = 'DRAFT' | 'POSTED' | 'VOID' | 'IN_TRANSIT';
export type PartyType = 'SUB' | 'SUPPLIER' | 'OTHER';

/**
 * V26 (TASK 1) — Tunisian caisse vocabularies (defaults; extensible).
 * Codes = stable API + DB values; labels = French for the UI.
 */
export type PaymentMode = 'ESPECE' | 'CHEQUE' | 'VIREMENT' | 'VERSEMENT' | 'MANDAT' | 'AUTRE';
export type MovementNature =
  | 'ECART_CAISSE' | 'ALIM_CAISSE' | 'SOUS_TRAITANCE' | 'MATERIEL' | 'TRANSPORT'
  | 'MAIN_OEUVRE' | 'LOCATION' | 'LABO' | 'CARBURANT' | 'DIVERS';

/** paymentMode → French label + PrimeNG icon. */
export const PAYMENT_MODE_LABEL: Record<PaymentMode, string> = {
  ESPECE:   'Espèces',
  CHEQUE:   'Chèque',
  VIREMENT: 'Virement',
  VERSEMENT:'Versement',
  MANDAT:   'Mandat',
  AUTRE:    'Autre',
};

export const PAYMENT_MODE_ICON: Record<PaymentMode, string> = {
  ESPECE:   'pi-wallet',
  CHEQUE:   'pi-ticket',
  VIREMENT: 'pi-arrow-right-arrow-left',
  VERSEMENT:'pi-download',
  MANDAT:   'pi-envelope',
  AUTRE:    'pi-ellipsis-h',
};

/** nature → French label. */
export const NATURE_LABEL: Record<MovementNature, string> = {
  ALIM_CAISSE:    'Alimentation caisse',
  SOUS_TRAITANCE: 'Sous-traitance',
  MATERIEL:       'Matériel',
  TRANSPORT:      'Transport',
  MAIN_OEUVRE:    'Main d\u2019œuvre',
  LOCATION:       'Location',
  LABO:           'Laboratoire',
  CARBURANT:      'Carburant',
  DIVERS:         'Divers',
  ECART_CAISSE:   'Écart de caisse',
};

/** Select options for PrimeNG <p-select>. */
export const PAYMENT_MODE_OPTIONS: { value: PaymentMode; label: string }[] =
  (Object.keys(PAYMENT_MODE_LABEL) as PaymentMode[]).map(v => ({
    value: v, label: PAYMENT_MODE_LABEL[v],
  }));

export const NATURE_OPTIONS: { value: MovementNature; label: string }[] =
  // ECART_CAISSE is only written by the decision of a gap, never typed.
  (Object.keys(NATURE_LABEL) as MovementNature[]).filter(v => v !== 'ECART_CAISSE').map(v => ({
    value: v, label: NATURE_LABEL[v],
  }));

/** Whether a paymentMode usually needs a payment_ref (n° chèque / réf virement). */
export function paymentModeNeedsRef(mode: PaymentMode | string | null | undefined): boolean {
  const m = String(mode ?? '').toUpperCase();
  return m === 'CHEQUE' || m === 'VIREMENT' || m === 'VERSEMENT' || m === 'MANDAT';
}

/** A caisse — either the company's central one or a project's chantier one. */
export interface CashPot {
  id: string;
  type: PotType;
  projectId?: string | null;
  name: string;
  currency?: string;
  active?: boolean;
  balance?: number; // filled from balance endpoint
  /** V1.1: bank account (type BANK) and the person who holds a cash box. */
  bankName?: string | null;
  ribMasked?: string | null;
  holderId?: string | null;
}

/** Sous-traitant / fournisseur directory entry. */
export interface Party {
  id: string;
  name: string;
  /** The main role; `supplier` and `sub` say every role (T92, D219). */
  type: PartyType;
  supplier: boolean;
  sub: boolean;
  phone?: string;
  active?: boolean;
  /** F4: matricule fiscal, formatted « 1234567/A/B/M/000 ». */
  taxId?: string;
  /** F4: set when this record was merged into another one (it is then an alias). */
  mergedInto?: string;
  mergedIntoName?: string;
  /** T92: no new order while it is there. */
  blockedReason?: string;
  /** T92: the usual terms, proposed on the invoice, never imposed. */
  paymentDays?: number;
  paymentEndOfMonth?: boolean;
  usualTva?: number;
}

/** F4: an existing record that looks like the one being created, and why. */
export interface PartyCandidate {
  id: string;
  name: string;
  type: PartyType;
  taxId?: string;
  reason: string;   // « Même matricule fiscal », « Même nom », « Nom proche »
}

/** F4: a group of likely duplicates (owner report). usage = French label → count. */
export interface PartyDuplicateGroup {
  reason: string;
  members: { id: string; name: string; type: PartyType; taxId?: string; phone?: string;
             usage: Record<string, number> }[];
}

/** One money event. DRAFT → POSTED → VOID (immutable after POSTED). */
export interface CashMovement {
  id: string;
  movementType: MovementType;
  amount: number;
  currency?: string;
  movementDate: string;
  fromPotId?: string | null;
  toPotId?: string | null;
  projectId?: string | null;
  partyId?: string | null;
  label?: string;
  note?: string;
  status: MovementStatus;
  processInstanceId?: string | null;
  /** TASK 1 — claimed vs assessed: what the party asked vs what we pay. */
  claimedAmount?: number | null;
  assessedAmount?: number | null;
  varianceReason?: string | null;
  /** TASK 3 — proof document attached to this movement (Finance folder). */
  documentId?: string | null;
  documentName?: string | null;
  /** V26 — Tunisian état de caisse enriched fields (all optional, legacy-safe). */
  paymentMode?: PaymentMode | string | null;
  paymentRef?: string | null;
  voucherNo?: string | null;
  nature?: MovementNature | string | null;
  invoiceRef?: string | null;
  /** Part 3.3 — link to a Bon de Commande for material-proof warnings. */
  bcId?: string | null;
  /** V1.1 — type of money (R2), number OP-2026-00001, transit and « Contre-passer » links. */
  moneyKind?: MoneyKind | string | null;
  number?: string | null;
  receivedAmount?: number | null;
  receivedAt?: string | null;
  reversesId?: string | null;
  reversesNumber?: string | null;
  reversedById?: string | null;
  reversedByNumber?: string | null;
  /** True when I may click « Reçu » (holder of the receiving cash box, or the gérant). */
  canConfirm?: boolean;
  materialWarnings?: string[];
}

/** GET /api/cash/pots/{id}/balance response. V1.1: written = balance; real = written − non-real (R2). */
export interface BalanceResponse {
  potId: string;
  balance: number;
  currency: string;
  nonReal: number;
  real: number;
  transitOut: number;
  transitIn: number;
  /** Sent but not received (« Reçu en partie »): in no box until someone decides. */
  transitGap: number;
  /** D154: this person must count the box first; the amounts are not sent. */
  hidden: boolean;
}

/** D154: a balance is a number, null when it is hidden until the count, undefined when it is not known (yet). */
export function balanceText(b: number | null | undefined): string {
  return b === null ? "Comptez d'abord" : formatAmount(b);
}

/** R2 — the type of money. Only REAL is real money of the company; the others must be given back or are internal. */
export type MoneyKind = 'REAL' | 'INTERNAL' | 'LOAN' | 'CAUTION' | 'ADVANCE' | 'RETENTION' | 'PARTNER' | 'ASSOCIATE';

export const MONEY_KIND_LABELS: Record<MoneyKind, string> = {
  REAL: 'Argent réel',
  INTERNAL: 'Mouvement interne',
  LOAN: 'Prêt',
  CAUTION: 'Caution',
  ADVANCE: 'Avance',
  RETENTION: 'Retenue de garantie',
  PARTNER: 'Argent d\'un partenaire',
  ASSOCIATE: 'Apport d\'associé',
};

export function moneyKindLabel(k: string | null | undefined): string {
  return MONEY_KIND_LABELS[(k ?? 'REAL') as MoneyKind] ?? String(k);
}

/**
 * Tunisian RIB key (same rule as RibKey.java): key = 97 − ((first 18 digits × 100) mod 97).
 * Computed piece by piece so no number goes above 2^53.
 */
export function ribKeyMatches(rib: string): boolean {
  if (!/^[0-9]{20}$/.test(rib)) return false;
  let rest = 0;
  for (const c of rib.substring(0, 18) + '00') rest = (rest * 10 + Number(c)) % 97;
  return 97 - rest === Number(rib.substring(18));
}

/** Map GET /api/cash/pots/{id}/balance. */
export function mapBalance(raw: any): BalanceResponse {
  const n = (v: any) => Number(v ?? 0);
  return {
    potId: String(raw?.potId ?? ''),
    balance: n(raw?.balance),
    currency: String(raw?.currency ?? 'TND'),
    nonReal: n(raw?.nonReal),
    real: raw?.real != null ? n(raw.real) : n(raw?.balance),
    transitOut: n(raw?.transitOut),
    transitIn: n(raw?.transitIn),
    transitGap: n(raw?.transitGap),
    hidden: raw?.hidden === true,
  };
}

/** POST /api/cash/movements/{id}/post response. */
export interface PostResponse {
  id: string;
  status: string;
  fromPotBalanceAfter?: number | null;
}

/** One event of the movement timeline (from event_log). */
export interface MovementTimelineEvent {
  action: string; // CASH_MOVEMENT_CREATED | SUBMITTED | POSTED | VOIDED | REJECTED
  at: string | null;
  userId?: string | null;
  userName?: string | null;
  details?: string | null; // raw JSON string
  /** TASK 2 — where the event came from: 'cash_movement' | 'process_instance' | 'process_step'. */
  source?: string | null;
}

/** GET /api/cash/movements/{id}/timeline — snapshot + ordered events. */
export interface MovementTimeline {
  movementId: string;
  movementType: MovementType | string;
  amount: number;
  currency: string;
  status: MovementStatus | string;
  fromPotName?: string | null;
  toPotName?: string | null;
  partyName?: string | null;
  projectName?: string | null;
  processInstanceId?: string | null;
  /** TASK 1 — claimed vs assessed snapshot (for "where every dinar went"). */
  claimedAmount?: number | null;
  assessedAmount?: number | null;
  varianceReason?: string | null;
  /** TASK 3 — attached proof document. */
  documentId?: string | null;
  documentName?: string | null;
  events: MovementTimelineEvent[];
}

/** Timeline action → French label + icon + color. */
export const TIMELINE_ACTION_VISUAL: Record<string, { label: string; icon: string; color: string }> = {
  CASH_MOVEMENT_CREATED:   { label: 'Opération créée',             icon: 'pi-pencil',       color: 'var(--hy-ink-2)' },
  CASH_MOVEMENT_SUBMITTED: { label: 'Envoyée pour validation',     icon: 'pi-send',         color: 'var(--hy-wait)' },
  CASH_MOVEMENT_POSTED:    { label: 'Comptabilisée',               icon: 'pi-check-circle', color: 'var(--hy-ok)' },
  CASH_MOVEMENT_VOIDED:    { label: 'Annulée',                     icon: 'pi-ban',          color: 'var(--hy-bad)' },
  CASH_MOVEMENT_WITHDRAWN: { label: 'Demande reprise',             icon: 'pi-undo',         color: 'var(--hy-ink-2)' },
  CASH_MOVEMENT_REJECTED:  { label: 'Refusée',                     icon: 'pi-times',        color: 'var(--hy-bad)' },
  // TASK 2 — merged workflow events (process_instance + process_step sources)
  PROCESS_STARTED:         { label: 'Validation démarrée',         icon: 'pi-play',         color: 'var(--hy-brand)' },
  PROCESS_COMPLETED:       { label: 'Validation terminée',         icon: 'pi-check-circle', color: 'var(--hy-ok)' },
  PROCESS_REJECTED:        { label: 'Paiement refusé',             icon: 'pi-times',        color: 'var(--hy-bad)' },
  PROCESS_CANCELLED:       { label: 'Validation annulée',          icon: 'pi-ban',          color: 'var(--hy-ink-2)' },
  STEP_STARTED:            { label: 'Étape de validation commencée', icon: 'pi-hourglass', color: 'var(--hy-brand)' },
  STEP_COMPLETED:          { label: 'Étape validée',               icon: 'pi-check',        color: 'var(--hy-ok)' },
  STEP_PARTIAL_APPROVAL:   { label: "Un des visas de l'étape donné", icon: 'pi-check',      color: 'var(--hy-brand)' },
  STEP_COMPLETED_BY_SUBSTITUTE: { label: 'Étape validée par le remplaçant', icon: 'pi-check', color: 'var(--hy-ok)' },
  STEP_OWNER_OVERRIDE:     { label: 'Étape validée par le gérant à la place', icon: 'pi-check', color: 'var(--hy-ok)' },
  STEP_REJECTED:           { label: 'Étape refusée',               icon: 'pi-times',        color: 'var(--hy-bad)' },
  // TASK 3 — proof document attached (Finance folder)
  CASH_TRANSIT_CONFIRMED:  { label: 'Argent reçu',                 icon: 'pi-inbox',        color: 'var(--hy-ok)' },
  CASH_MOVEMENT_REVERSED:  { label: 'Contre-passée',               icon: 'pi-replay',       color: 'var(--hy-bad)' },
  CASH_VOID_REQUESTED:     { label: 'Annulation demandée',         icon: 'pi-question-circle', color: 'var(--hy-wait)' },
  PAYMENT_VOUCHER_OPENED:  { label: 'Bon pour paiement ouvert',    icon: 'pi-file',         color: 'var(--hy-brand)' },
  PAYMENT_VOUCHER_PROOF:   { label: 'Preuve du bon jointe',        icon: 'pi-paperclip',    color: 'var(--hy-info)' },
  PAYMENT_REASON_WRITTEN:  { label: 'Raison écrite, sans document', icon: 'pi-comment',     color: 'var(--hy-brand)' },
  PAYMENT_SOURCE_ATTACHED: { label: 'Document du paiement joint',  icon: 'pi-paperclip',    color: 'var(--hy-info)' },
  PAYMENT_LINKED_TO_FACTURE: { label: 'Liée à une facture',        icon: 'pi-link',         color: 'var(--hy-brand)' },
  DOCUMENT_ATTACHED_TO_MOVEMENT: { label: 'Pièce justificative jointe', icon: 'pi-paperclip', color: 'var(--hy-info)' },
};

export function timelineActionVisual(action: string | null | undefined) {
  return TIMELINE_ACTION_VISUAL[String(action ?? '').toUpperCase()] ??
         { label: action || 'Événement', icon: 'pi-circle-fill', color: 'var(--hy-ink-2)' };
}

/** Parse the event details JSON defensively (null when not valid JSON). */
export function parseTimelineDetails(raw: string | null | undefined): Record<string, any> | null {
  if (!raw) return null;
  try {
    const v = JSON.parse(raw);
    return (v && typeof v === 'object' && !Array.isArray(v)) ? v : null;
  } catch { return null; }
}

// ============================================================================
//  VISUAL LANGUAGE — colors + icons (consistent with HYDRA design system)
// ============================================================================

/** Movement type → icon + color + French label. */
export interface MovementTypeVisual {
  icon: string;
  color: string;
  soft: string;
  label: string;
  verb: string; // CTA label, e.g. "Encaisser" / "Payer"
}

export const MOVEMENT_TYPE_VISUAL: Record<MovementType, MovementTypeVisual> = {
  IN: {
    icon: 'pi-arrow-circle-down', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)',
    label: 'Encaissement', verb: 'Encaisser',
  },
  OUT: {
    icon: 'pi-arrow-circle-up', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)',
    label: 'Paiement', verb: 'Payer',
  },
  TRANSFER: {
    icon: 'pi-arrows-h', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)',
    label: 'Transfert', verb: 'Transférer',
  },
};

export function movementTypeVisual(t: MovementType | string | null | undefined): MovementTypeVisual {
  const key = String(t ?? '').toUpperCase();
  return MOVEMENT_TYPE_VISUAL[key as MovementType] ?? MOVEMENT_TYPE_VISUAL['OUT'];
}

/** Movement status → chip visuals. */
export interface MovementStatusVisual {
  icon: string;
  color: string;
  soft: string;
  label: string;
}

export const MOVEMENT_STATUS_VISUAL: Record<MovementStatus, MovementStatusVisual> = {
  DRAFT:  { icon: 'pi-pencil',       color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)',  label: 'Brouillon' },
  POSTED: { icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)',  label: 'Comptabilisé' },
  VOID:   { icon: 'pi-ban',          color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)',  label: 'Annulé' },
  IN_TRANSIT: { icon: 'pi-truck',    color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)',  label: 'En transit' },
};

/** Visual used while an approval process is running on a DRAFT movement. */
const PENDING_VISUAL: MovementStatusVisual = {
  icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'En attente',
};

/**
 * Visual for a DRAFT movement whose approval process ended in a rejection.
 * The ledger keeps the movement DRAFT (money was never posted) — but the
 * owner must see at a glance that the payment was REFUSED, not still pending.
 */
export const REJECTED_VISUAL: MovementStatusVisual = {
  icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)', label: 'Rejeté',
};

/** Timeline actions that mark an approval as refused (backend: ProcessService + CashService). */
export const REJECTION_ACTIONS = ['PROCESS_REJECTED', 'STEP_REJECTED', 'CASH_MOVEMENT_REJECTED'];

/**
 * A DRAFT movement is "Rejeté" when its approval timeline contains a
 * rejection event (process/step/cash rejection). Used on the movement
 * detail page, where the merged timeline (TASK 2) is available.
 */
export function movementRejected(
  m: Pick<CashMovement, 'status'> | null | undefined,
  events?: { action: string }[] | null
): boolean {
  return String(m?.status ?? '').toUpperCase() === 'DRAFT' &&
         !!events?.some(e => REJECTION_ACTIONS.includes(String(e?.action ?? '').toUpperCase()));
}

/**
 * A DRAFT movement with a running approval process is "pending":
 * it is locked for editing and must display "En attente" instead of "Brouillon".
 */
export function movementPending(
  m: Pick<CashMovement, 'status' | 'processInstanceId'> | null | undefined
): boolean {
  return String(m?.status ?? '').toUpperCase() === 'DRAFT' && !!m?.processInstanceId;
}

export function movementStatusVisual(
  s: MovementStatus | string | null | undefined,
  pending = false
): MovementStatusVisual {
  if (pending && String(s ?? '').toUpperCase() === 'DRAFT') {
    return PENDING_VISUAL; // DRAFT + process en cours → "En attente"
  }
  const key = String(s ?? '').toUpperCase();
  return MOVEMENT_STATUS_VISUAL[key as MovementStatus] ?? MOVEMENT_STATUS_VISUAL['DRAFT'];
}

/** Pot type → visuals. */
export const POT_TYPE_VISUAL: Record<PotType, { icon: string; color: string; soft: string; label: string }> = {
  COMPANY: { icon: 'pi-building', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'Centrale' },
  PROJECT: { icon: 'pi-briefcase', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'Chantier' },
  BANK:    { icon: 'pi-building-columns', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)', label: 'Banque' },
  CURRENT: { icon: 'pi-user', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Compte courant' },
};

export function potTypeVisual(t: PotType | string | null | undefined) {
  const key = String(t ?? '').toUpperCase();
  return POT_TYPE_VISUAL[key as PotType] ?? POT_TYPE_VISUAL['COMPANY'];
}

/** Party type → visuals + French label. */
export const PARTY_TYPE_VISUAL: Record<PartyType, { icon: string; color: string; soft: string; label: string }> = {
  SUB:      { icon: 'pi-users',    color: 'var(--hy-info)', soft: 'var(--hy-info-soft)', label: 'Sous-traitant' },
  SUPPLIER: { icon: 'pi-shopping-cart', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)', label: 'Fournisseur' },
  OTHER:    { icon: 'pi-user',     color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', label: 'Autre' },
};

/** « Fournisseur et sous-traitant » when it is both. */
export function partyRoles(p: { type: string; supplier?: boolean; sub?: boolean }): string {
  return p.supplier && p.sub ? 'Fournisseur et sous-traitant' : partyTypeVisual(p.type).label;
}

export function partyTypeVisual(t: PartyType | string | null | undefined) {
  const key = String(t ?? '').toUpperCase();
  return PARTY_TYPE_VISUAL[key as PartyType] ?? PARTY_TYPE_VISUAL['OTHER'];
}

// ============================================================================
//  HELPERS
// ============================================================================

/**
 * Format an amount the Tunisian BTP way: "1 500,000 TND"
 * (space thousands separator, comma decimals, 3 decimals like TND millimes).
 */
export function formatAmount(amount: number | null | undefined, currency: string = 'TND'): string {
  if (amount == null || isNaN(amount)) return '— ' + currency;
  const formatted = new Intl.NumberFormat('fr-FR', {
    minimumFractionDigits: 3,
    maximumFractionDigits: 3,
  }).format(amount);
  return `${formatted} ${currency}`;
}

/** Format a date (yyyy-MM-dd or ISO) as "27/10/2026". */
export function formatDate(iso: string | null | undefined): string {
  if (!iso) return '—';
  const d = new Date(iso);
  if (isNaN(d.getTime())) return iso;
  return d.toLocaleDateString('fr-FR', { day: '2-digit', month: '2-digit', year: 'numeric' });
}

/** Map any raw backend row defensively into a CashPot. */
export function mapPot(raw: any): CashPot {
  return {
    id: String(raw?.id ?? raw?.potId ?? ''),
    type: String(raw?.type ?? raw?.potType ?? 'COMPANY').toUpperCase() as PotType,
    projectId: raw?.projectId ?? raw?.project_id ?? null,
    name: String(raw?.name ?? raw?.potName ?? 'Caisse'),
    currency: String(raw?.currency ?? 'TND'),
    active: Boolean(raw?.active ?? true),
    balance: raw?.balance ?? undefined,
    bankName: raw?.bankName ?? null,
    ribMasked: raw?.ribMasked ?? null,
    holderId: raw?.holderId ?? null,
  };
}

/** Map any raw backend row defensively into a Party. */
export function mapParty(raw: any): Party {
  return {
    id: String(raw?.id ?? raw?.partyId ?? ''),
    name: String(raw?.name ?? raw?.partyName ?? '—'),
    type: String(raw?.type ?? raw?.partyType ?? 'OTHER').toUpperCase() as PartyType,
    supplier: Boolean(raw?.supplier ?? raw?.type === 'SUPPLIER'),
    sub: Boolean(raw?.sub ?? raw?.type === 'SUB'),
    phone: raw?.phone ?? undefined,
    active: Boolean(raw?.active ?? true),
    taxId: raw?.taxId ?? undefined,
    mergedInto: raw?.mergedInto ?? undefined,
    mergedIntoName: raw?.mergedIntoName ?? undefined,
    blockedReason: raw?.blockedReason ?? undefined,
    paymentDays: raw?.paymentDays ?? undefined,
    paymentEndOfMonth: raw?.paymentEndOfMonth ?? false,
    usualTva: raw?.usualTva ?? undefined,
  };
}

/** Map any raw backend row defensively into a CashMovement. */
export function mapMovement(raw: any): CashMovement {
  return {
    id: String(raw?.id ?? raw?.movementId ?? ''),
    movementType: String(raw?.movementType ?? raw?.movement_type ?? 'OUT').toUpperCase() as MovementType,
    amount: Number(raw?.amount ?? 0),
    currency: String(raw?.currency ?? 'TND'),
    movementDate: String(raw?.movementDate ?? raw?.movement_date ?? ''),
    fromPotId: raw?.fromPotId ?? raw?.from_pot_id ?? null,
    toPotId: raw?.toPotId ?? raw?.to_pot_id ?? null,
    projectId: raw?.projectId ?? raw?.project_id ?? null,
    partyId: raw?.partyId ?? raw?.party_id ?? null,
    label: raw?.label ?? raw?.libelle ?? undefined,
    note: raw?.note ?? undefined,
    status: String(raw?.status ?? raw?.movementStatus ?? 'DRAFT').toUpperCase() as MovementStatus,
    processInstanceId: raw?.processInstanceId ?? raw?.process_instance_id ?? null,
    claimedAmount: raw?.claimedAmount != null ? Number(raw.claimedAmount) : null,
    assessedAmount: raw?.assessedAmount != null ? Number(raw.assessedAmount) : null,
    varianceReason: raw?.varianceReason ?? raw?.variance_reason ?? null,
    documentId: raw?.documentId ?? raw?.document_id ?? null,
    documentName: raw?.documentName ?? raw?.document_name ?? null,
    // V26 — Tunisian état de caisse enriched fields
    paymentMode: raw?.paymentMode ?? raw?.payment_mode ?? null,
    paymentRef: raw?.paymentRef ?? raw?.payment_ref ?? null,
    voucherNo: raw?.voucherNo ?? raw?.voucher_no ?? null,
    nature: raw?.nature ?? null,
    invoiceRef: raw?.invoiceRef ?? raw?.invoice_ref ?? null,
    moneyKind: raw?.moneyKind ?? null,
    number: raw?.number ?? null,
    receivedAmount: raw?.receivedAmount != null ? Number(raw.receivedAmount) : null,
    receivedAt: raw?.receivedAt ?? null,
    reversesId: raw?.reversesId ?? null,
    reversesNumber: raw?.reversesNumber ?? null,
    reversedById: raw?.reversedById ?? null,
    reversedByNumber: raw?.reversedByNumber ?? null,
    canConfirm: Boolean(raw?.canConfirm ?? false),
    materialWarnings: Array.isArray(raw?.materialWarnings) ? raw.materialWarnings : [],
  };
}

/**
 * StatementLine — one row of an "état de caisse" (TASK 2 backend API).
 * Mirrors CashService.StatementLine. Used by the pot statement UI (TASK 4)
 * and the monthly export (TASK 5).
 */
export interface StatementLine {
  id: string;
  movementDate: string;
  voucherNo?: string | null;
  partyId?: string | null;
  partyName?: string | null;
  nature?: MovementNature | string | null;
  label?: string | null;
  movementType: MovementType | string;
  paymentMode?: PaymentMode | string | null;
  paymentRef?: string | null;
  invoiceRef?: string | null;
  amount: number;
  currency: string;
  status: MovementStatus | string;
  projectId?: string | null;
  projectName?: string | null;
  processInstanceId?: string | null;
  toPotId?: string | null;
}

/** Money in or out, seen from one box: a transfer that arrives in this box is money in. */
export function potDirection(m: { movementType: string; toPotId?: string | null }, potId: string): 'IN' | 'OUT' {
  return m.movementType === 'IN' || (m.movementType === 'TRANSFER' && !!potId && m.toPotId === potId) ? 'IN' : 'OUT';
}

/** Map any raw backend row defensively into a StatementLine. */
export function mapStatementLine(raw: any): StatementLine {
  return {
    id: String(raw?.id ?? ''),
    movementDate: String(raw?.movementDate ?? raw?.movement_date ?? ''),
    voucherNo: raw?.voucherNo ?? raw?.voucher_no ?? null,
    partyId: raw?.partyId ?? raw?.party_id ?? null,
    partyName: raw?.partyName ?? raw?.party_name ?? null,
    nature: raw?.nature ?? null,
    label: raw?.label ?? null,
    movementType: String(raw?.movementType ?? raw?.movement_type ?? '').toUpperCase(),
    paymentMode: raw?.paymentMode ?? raw?.payment_mode ?? null,
    paymentRef: raw?.paymentRef ?? raw?.payment_ref ?? null,
    invoiceRef: raw?.invoiceRef ?? raw?.invoice_ref ?? null,
    amount: Number(raw?.amount ?? 0),
    currency: String(raw?.currency ?? 'TND'),
    status: String(raw?.status ?? 'DRAFT').toUpperCase(),
    projectId: raw?.projectId ?? raw?.project_id ?? null,
    projectName: raw?.projectName ?? raw?.project_name ?? null,
    processInstanceId: raw?.processInstanceId ?? raw?.process_instance_id ?? null,
    toPotId: raw?.toPotId ?? raw?.to_pot_id ?? null,
  };
}

/**
 * CashSummary — "fiche tiers" money side (TASK 2 backend API).
 * Mirrors PartyService.CashSummary.
 */
export interface CashSummaryLine {
  id: string;
  movementDate: string;
  amount: number;
  movementType: MovementType | string;
  status: MovementStatus | string;
  paymentMode?: PaymentMode | string | null;
  voucherNo?: string | null;
  label?: string | null;
  projectId?: string | null;
  projectName?: string | null;
  potId?: string | null;
  potName?: string | null;
}

export interface CashSummary {
  partyId: string;
  partyName: string;
  partyType: PartyType | string;
  totalPaid: number;
  /** Tax kept for the State on these payments. */
  withheld: number;
  movementCount: number;
  lastMovementDate?: string | null;
  recent: CashSummaryLine[];
  /** T126: what this third party paid us. */
  received: number;
  receiptCount: number;
  lastReceiptDate?: string | null;
  /** Which side its page shows, decided by the server: a client contract or a receipt; somebody we pay. */
  receives: boolean;
  pays: boolean;
  /** T431: what is left due to him on his contracts; null without a contract that I may read. */
  left: number | null;
}

/** Map a raw backend row into a CashSummary (with its recent lines). */
export function mapCashSummary(raw: any): CashSummary {
  const recentRaw: any[] = Array.isArray(raw?.recent) ? raw.recent : [];
  return {
    partyId: String(raw?.partyId ?? raw?.party_id ?? ''),
    partyName: String(raw?.partyName ?? raw?.party_name ?? '—'),
    partyType: String(raw?.partyType ?? raw?.party_type ?? 'OTHER').toUpperCase(),
    totalPaid: Number(raw?.totalPaid ?? raw?.total_paid ?? 0),
    withheld: Number(raw?.withheld ?? 0),
    movementCount: Number(raw?.movementCount ?? raw?.movement_count ?? 0),
    lastMovementDate: raw?.lastMovementDate ?? raw?.last_date ?? null,
    received: Number(raw?.received ?? 0),
    receiptCount: Number(raw?.receiptCount ?? 0),
    lastReceiptDate: raw?.lastReceiptDate ?? null,
    receives: raw?.receives ?? false,
    pays: raw?.pays ?? true,
    left: raw?.left ?? null,
    recent: recentRaw.map(r => ({
      id: String(r?.id ?? ''),
      movementDate: String(r?.movementDate ?? r?.movement_date ?? ''),
      amount: Number(r?.amount ?? 0),
      movementType: String(r?.movementType ?? r?.movement_type ?? '').toUpperCase(),
      status: String(r?.status ?? 'DRAFT').toUpperCase(),
      paymentMode: r?.paymentMode ?? r?.payment_mode ?? null,
      voucherNo: r?.voucherNo ?? r?.voucher_no ?? null,
      label: r?.label ?? null,
      projectId: r?.projectId ?? r?.project_id ?? null,
      projectName: r?.projectName ?? r?.project_name ?? null,
      potId: r?.potId ?? r?.pot_id ?? null,
      potName: r?.potName ?? r?.pot_name ?? null,
    })),
  };
}

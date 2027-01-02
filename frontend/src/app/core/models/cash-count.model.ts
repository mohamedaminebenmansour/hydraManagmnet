import { StatusLook } from '@app/shared/list/grid.component';

/** V1.4 (D144) — the cash box: count « PV », gap, decision. Mirrors tn.hydra.cash.count. */
export interface BoxState {
  potId: string;
  floatAmount: number | null;
  countEveryDays: number | null;
  lastCountAt: string | null;
  lastNumber: string | null;
  dueAt: string | null;
  overdue: boolean;
  holderName: string | null;
  /** null when balanceHidden (D154). */
  balance: number | null;
  toRefill: number | null;
  openGaps: number;
  canCount: boolean;
  requestId: string | null;
  balanceHidden: boolean;
  /** T325: never counted, and no money ever moved. */
  untouched?: boolean;
}

export interface CountBody {
  denominations?: Record<string, number>;
  countedAmount?: number;
  note?: string | null;
  requestId?: string | null;
}

export interface CountResult {
  id: string;
  number: string;
  counted: number;
  expected: number;
  /** T451: tickets sent and not yet checked, already off « expected ». */
  waiting?: number;
  gap: number;
  gapId: string | null;
  gapStatus: 'OPEN' | 'DECIDED' | null;
  /** T325: money that was there before HYDRA; mayKeepStart: this person may say so now. */
  start?: boolean;
  mayKeepStart?: boolean;
}

export interface CountRow {
  id: string;
  number: string | null;
  kind: 'REGULAR' | 'SURPRISE';
  status: 'REQUESTED' | 'COUNTED' | 'CANCELLED';
  potId: string;
  potName: string;
  holderName: string | null;
  countedByName: string | null;
  countedAt: string | null;
  counted: number | null;
  expected: number | null;
  waiting?: number;
  gap: number | null;
  denominations: string | null;
  lastNumber: string | null;
  note: string | null;
  signature: 'SELF' | 'WAITING' | 'AGREED' | 'DISPUTED' | null;
  signNote: string | null;
  handoverToName: string | null;
  handoverSigned: boolean;
  toSign: 'HOLDER' | 'HANDOVER' | null;
  requestNote: string | null;
  canCancel: boolean;
}

export interface CountPage { items: CountRow[]; total: number; totalGap: number; page: number; size: number }

export interface GapRow {
  id: string;
  source: 'COUNT' | 'TRANSIT';
  reference: string | null;
  potId: string;
  potName: string;
  holderId: string | null;
  holderName: string | null;
  amount: number;
  state: 'OPEN' | 'DECIDED' | 'REPLACED';
  createdAt: string;
  explanation: string | null;
  decision: GapDecision | null;
  decisionNote: string | null;
  chargedToName: string | null;
  automatic: boolean;
  decidedByName: string | null;
  decidedAt: string | null;
  firstCount: boolean;
  mine: boolean;
}

export interface GapPage { items: GapRow[]; total: number; missing: number; surplus: number; page: number; size: number }

/** T350: the small missing amounts accepted without a decision. limit: above it in 30 days, the next one waits for a decision. */
export interface SmallGaps {
  items: { potId: string; potName: string; holderId: string | null; holderName: string | null; counts: number; missing: number }[];
  from: string;
  to: string;
  total: number;
  limit: number;
}

export type GapDecision = 'COMPANY' | 'HOLDER' | 'EXPLAINED' | 'OPENING' | 'RECEIVED' | 'RETURNED';

/** Notes and coins of Tunisia, biggest first. Same list as the server. */
export const DENOMINATIONS = ['50', '20', '10', '5', '2', '1', '0.5', '0.2', '0.1', '0.05', '0.02', '0.01', '0.005'];

/** Total in millimes first, so 3 × 0.1 is exactly 0.3. */
export function countTotal(pieces: Record<string, number | null | undefined>): number {
  const millimes = Object.entries(pieces)
    .reduce((sum, [value, n]) => sum + Math.round(Number(value) * 1000) * (n ?? 0), 0);
  return millimes / 1000;
}

export const DECISION_LABELS: Record<GapDecision, string> = {
  COMPANY: 'Coût de la société',
  HOLDER: 'À la charge d\'une personne',
  EXPLAINED: 'Expliqué : la pièce manquante sera saisie',
  OPENING: 'Solde de départ de la caisse',
  RECEIVED: 'L\'argent est arrivé plus tard',
  RETURNED: 'L\'argent est revenu à l\'envoyeur',
};

/** The decisions that make sense for this gap; the server checks them again. */
export function decisionsFor(g: Pick<GapRow, 'source' | 'amount' | 'firstCount'>): GapDecision[] {
  if (g.source === 'TRANSIT') return ['COMPANY', 'HOLDER', 'RECEIVED', 'RETURNED'];
  const list: GapDecision[] = g.amount < 0 ? ['COMPANY', 'HOLDER', 'EXPLAINED'] : ['COMPANY', 'EXPLAINED'];
  return g.firstCount ? ['OPENING', ...list] : list;
}

/** A debt or an explanation is never accepted without words. */
export function decisionNeedsNote(d: GapDecision | null): boolean {
  return d === 'HOLDER' || d === 'EXPLAINED';
}

/** What the « État » column shows for a count. */
export function countState(c: Pick<CountRow, 'status' | 'signature' | 'handoverToName' | 'handoverSigned'>): string {
  if (c.status !== 'COUNTED') return c.status;
  if (c.signature === 'WAITING' || (c.handoverToName && !c.handoverSigned)) return 'TO_SIGN';
  return c.signature === 'DISPUTED' ? 'DISPUTED' : 'DONE';
}

const LOOKS: Record<string, StatusLook> = {
  REQUESTED: { label: 'Surprise à faire', icon: 'pi-eye', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  CANCELLED: { label: 'Demande annulée', icon: 'pi-ban', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  TO_SIGN: { label: 'À signer', icon: 'pi-pencil', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  DISPUTED: { label: 'Pas d\'accord', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  DONE: { label: 'Compté', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  OPEN: { label: 'À décider', icon: 'pi-hourglass', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  DECIDED: { label: 'Décidé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  REPLACED: { label: 'Remplacé', icon: 'pi-refresh', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

export const countLook = (s: string): StatusLook => LOOKS[s] ?? LOOKS['DONE'];

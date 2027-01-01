import { StretchBody, StretchLine } from '@app/shared/forms/stretch-words';
/** V1.8 (D148) — field entries: types of /api/field-entries, French labels and the rules of the decision form. */
import { StatusLook } from '@app/shared/list/grid.component';

export type EntryKind = 'RECEPTION' | 'WORK' | 'CASH' | 'PAPER';
export type PaperKind = 'INVOICE' | 'DELIVERY' | 'OTHER';
/** NOTED (T415): the mark of a rock. It waits for nobody, and the office may refuse it. */
export type EntryStatus = 'PENDING' | 'ACCEPTED' | 'REFUSED' | 'NOTED';

export interface SiteEntry {
  id: string;
  projectId: string;
  projectName: string;
  kind: EntryKind;
  source: 'web' | 'mobile';
  status: EntryStatus;
  authorName: string;
  reportedBy: string | null;
  capturedAt: string;
  receivedAt: string;
  note: string | null;
  partyName: string | null;
  paperRef: string | null;
  quantity: number | null;
  uom: string | null;
  amount: number | null;
  photos: number;
  warnings: string[];
  canCheck: boolean;
  decidedByName: string | null;
  decidedAt: string | null;
  refuseReason: string | null;
  /** The office said it with its voice too (T141). */
  refuseVoice?: boolean;
  /** T197: it was said, and the delay of the company deleted the sound. */
  refuseVoiceErased?: boolean;
  blId: string | null;
  movementId: string | null;
  resultRef: string | null;
  resultStatus: string | null;
  lot: string | null;
  article: string | null;
  doneQuantity: number | null;
  doneUom: string | null;
  lat: number | null;
  lng: number | null;
  accuracyM: number | null;
  correctsId: string | null;
  correctedById: string | null;
  mine: boolean;
  sameChecker: boolean;
  /** T114: the article said on site, and the subcontractor who did the work (said at the check). */
  askedArticleKey?: string | null;
  madeBy?: string | null;
  /** T129: what the photographed paper is. */
  paperKind?: PaperKind | null;
  /** T148: the invoice this paper became, or was joined to. */
  factureId?: string | null;
  /** T292: this entry takes back the quantity of the one it names; this quantity was taken back. */
  cancels?: boolean;
  cancelled?: boolean;
}

export interface SiteEntryPage { items: SiteEntry[]; total: number; page: number; size: number; totalAmount: number; pending: number }
export interface SiteMedia { id: string; imported: boolean; mimeType: string; url: string; /** T392: the sentence of the server, the same on every page. */ proof?: string }
/** T25: the relevé that holds this bon de caisse (id set), or the box whose relevé would take it (id null). */
export interface EntryBatch { id: string | null; number: string | null; status: 'DRAFT' | 'VALIDATED' | 'CANCELLED' | null; potId: string; potName: string }
export interface SiteEntryDetail { entry: SiteEntry; media: SiteMedia[]; batch?: EntryBatch | null; canCancel?: boolean; checker?: WorkChecker | null; arrival?: Arrival | null }
/** T372: what the site said of a truck, and the order it recognised. A proposal: the office writes what is received. */
export interface Arrival { said: 'ALL' | 'MISSING' | 'DAMAGED' | null; orderId: string | null; order: string | null; problem?: ArrivalProblem }
/** T391: the signalement made from « il manque » or « abîmé ». has: who answers; told: who knows too. */
export interface ArrivalProblem { id: string; open: boolean; has: string | null; told: string | null; answer: string | null }
export const ARRIVED: Record<'ALL' | 'MISSING' | 'DAMAGED', string> = { ALL: 'Tout est là', MISSING: 'Il manque quelque chose', DAMAGED: 'Quelque chose est abîmé' };
/** T315: the one person who checks the work of the chantier. named: chosen by the company, else by HYDRA. me: it is the reader. */
export interface WorkChecker { id: string; name: string; named: boolean; me: boolean }
export interface Choice { id: string; label: string }
export interface OrderLine { id: string; itemId: string; item: string; uom: string; ordered: number; left: number }
export interface EntryOrder { id: string; label: string; partyId: string | null; lines: OrderLine[] }
export interface EntryArticle { key: string; label: string; lot: string; unit: string | null; market: number | null; done: number }

export interface EntryOptions {
  parties: Choice[];
  suggestedPartyId: string | null;
  locations: Choice[];
  orders: EntryOrder[];
  items: { id: string; label: string; uom: string }[];
  pots: Choice[];
  articles: EntryArticle[];
  /** T114: the running subcontracts of the chantier, with their articles. */
  contracts?: { id: string; label: string; articles: string[] }[];
  /** T148: the invoices or the deliveries already typed, which this paper may prove. */
  joins?: Choice[];
  /** T360: where this work is and what is already counted there; else the lines to say it. */
  place?: { words: string; metres: number; held: { articleKey: string; metres: number; by: string }[] } | null;
  lines?: StretchLine[];
  /** T365: what was decided on the quantity that this one corrects. No article: outside the bordereau; no contract: our own team. */
  /** T437: the box that paid and the nature, as on the last ticket of the same payee. */
  ticket?: { potId: string | null; nature: string | null } | null;
  corrected?: { articleKey: string | null; contractId: string | null } | null;
}

/** T148: who handed in the paper of an invoice. */
export interface PaperOrigin { entryId: string; by: string; at: string }

export interface NewEntry {
  id: string;
  projectId: string;
  kind: EntryKind;
  capturedAt: string;
  reportedBy: string | null;
  note: string | null;
  partyName: string | null;
  paperRef: string | null;
  quantity: number | null;
  uom: string | null;
  amount: number | null;
  correctsId: string | null;
  paperKind?: PaperKind | null;
}

export interface AcceptBody {
  /** T148: a new invoice copied from the paper, or the invoice or the delivery it proves. */
  paper?: { invoice?: unknown; factureId?: string; blId?: string };
  reception?: { locationId: string | null; bcId: string | null; partyId: string | null; reference: string | null;
    lines: { bcLineId: string | null; itemId: string; quantity: number; uom: string | null }[]; above?: boolean };
  cash?: { potId: string; amount: number; date: string; partyId: string | null; nature: string; differenceReason: string | null;
    withholding?: { none: boolean } };
  work?: { articleKey: string | null; quantity: number; uom: string | null; contractId?: string | null; stretch?: StretchBody };
  /** Asked by a check of the company. */
  reason?: string | null;
}

export const ENTRY_KINDS: { value: EntryKind; label: string; icon: string; hint: string }[] = [
  { value: 'RECEPTION', label: 'Livraison reçue', icon: 'pi-truck', hint: 'Photo du bon de livraison' },
  { value: 'WORK', label: 'Travaux réalisés', icon: 'pi-wrench', hint: 'Quantité faite sur le chantier' },
  { value: 'CASH', label: 'Bon de caisse', icon: 'pi-wallet', hint: 'Dépense payée en espèces' },
  { value: 'PAPER', label: 'Papier', icon: 'pi-file', hint: 'Facture, bon ou autre papier' },
];

export const ENTRY_STATUSES: { value: EntryStatus; label: string }[] = [
  { value: 'PENDING', label: 'À vérifier' },
  { value: 'ACCEPTED', label: 'Acceptée' },
  { value: 'REFUSED', label: 'Refusée' },
];

/** The filter of the list: the states, and the two questions of the home page (T56). */
export const STATUS_FILTER: { value: string; label: string }[] = [
  ...ENTRY_STATUSES,
  { value: 'NOTED', label: 'Notée, rien à vérifier' },
  { value: 'TO_FIX', label: 'Refusée, à corriger' },
  { value: 'ACCEPTED_MONTH', label: 'Acceptée ce mois-ci' },
];

const LOOKS: Record<string, StatusLook> = {
  PENDING: { label: 'À vérifier', icon: 'pi-hourglass', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  NOTED: { label: 'Notée', icon: 'pi-bookmark', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  ACCEPTED: { label: 'Acceptée', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  REFUSED: { label: 'Refusée', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  CANCELLED: { label: 'Annulée', icon: 'pi-ban', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  CANCELS: { label: 'Annulation', icon: 'pi-ban', color: 'var(--hy-ink-2)', soft: 'var(--hy-info-soft)' },
};

export function entryLook(status: string): StatusLook {
  return LOOKS[status] ?? LOOKS['PENDING'];
}

/** The state that the person reads: a cancelled quantity is no longer « Acceptée » (T292). */
export function stateOf(e: SiteEntry): string { return e.cancels ? 'CANCELS' : e.cancelled ? 'CANCELLED' : e.status; }

export function kindOf(kind: EntryKind): { label: string; icon: string } {
  return ENTRY_KINDS.find(k => k.value === kind) ?? ENTRY_KINDS[0];
}

export const PAPERS: Record<PaperKind, string> = { INVOICE: 'Facture', DELIVERY: 'Bon de livraison', OTHER: 'Autre papier' };

const WARNINGS: Record<string, string> = {
  NO_PHOTO: 'Sans photo',
  FILES_COMING: 'Photos ou voix en route',
  PHOTO_REUSED: 'Photo déjà utilisée dans une autre saisie',
  LATE: 'Reçue plus de 7 jours après',
  CLOCK: 'Heure du téléphone à vérifier',
  NO_POSITION: 'Sans position',
  MOCKED: 'Position simulée',
  MISSING: ARRIVED.MISSING,
  DAMAGED: ARRIVED.DAMAGED,
};

export function warningLabel(code: string): string {
  return WARNINGS[code] ?? code;
}

/** What the accepted entry became, with the state of today (a payment may still wait for its approval). */
export function resultOf(e: SiteEntry): { label: string; link: string[] | null } | null {
  if (e.status !== 'ACCEPTED') return null;
  if (e.blId) {
    return { label: `Bon de livraison ${e.resultRef ?? ''} — ${e.resultStatus === 'CANCELLED' ? 'annulé' : 'reçu en stock'}`.replace('  ', ' '),
      link: ['/stock/receptions', e.blId] };
  }
  if (e.movementId) {
    const state = e.resultStatus === 'POSTED' ? 'payé' : e.resultStatus === 'VOID' ? 'annulé' : 'en attente de validation';
    return { label: `Paiement ${e.resultRef ?? ''} — ${state}`.replace('  ', ' '), link: ['/tresorerie/operations', e.movementId] };
  }
  if (e.factureId) return { label: `Facture n° ${e.resultRef || 'non écrit'}${e.resultStatus === 'DRAFT' ? ' — à valider' : e.resultStatus === 'VALIDATED' ? ' — validée' : ''}`, link: ['/stock/factures', e.factureId] };
  if (e.kind === 'PAPER') return { label: 'Papier classé', link: null };
  if (e.cancels) return { label: `Quantité annulée — ${e.article ?? 'Hors bordereau'} : ${e.note ?? ''}`, link: null };
  return { label: `${(e.doneQuantity ?? 0).toLocaleString('fr-FR')} ${e.doneUom ?? ''} — ${e.article ?? 'Hors bordereau'}`
    + (e.madeBy ? ` (fait par ${e.madeBy})` : '')
    + (e.cancelled ? ' (annulée, ne compte plus)' : e.correctedById ? ' (une correction existe)' : ''), link: null };
}

/** « fait 620 / 500 ML » when the quantity passes the market: said, never blocked. */
export function overMarket(a: EntryArticle | undefined, quantity: number | null): string | null {
  if (!a || a.market == null || !quantity) return null;
  const total = a.done + quantity;
  return total > a.market ? `Cumul ${total.toLocaleString('fr-FR')} ${a.unit ?? ''} pour ${a.market.toLocaleString('fr-FR')} au marché.` : null;
}

export interface DraftLine { bcLineId: string | null; itemId: string | null; uom: string | null; quantity: number | null; left: number | null; item?: string }

/** The lines of the order still to receive. The quantity stays empty: it is read on the paper, never guessed from the order.
 *  all (T372): the site counted and said « tout est là », so what was still to come is proposed. */
export function linesOf(order: EntryOrder | undefined, all = false): DraftLine[] {
  const open = order?.lines.filter(l => l.left > 0) ?? [];
  return open.length ? open.map(l => ({ bcLineId: l.id, itemId: l.itemId, uom: l.uom, quantity: all ? l.left : null, left: l.left, item: l.item }))
    : [{ bcLineId: null, itemId: null, uom: null, quantity: null, left: null }];
}

/** T372: what the site said, above the quantities of the office. Empty when it said nothing. */
export function arrivalHint(a: Arrival | null | undefined, order: string): string {
  if (!a?.said) return a?.orderId && a.orderId !== order ? `Le chantier a reconnu la commande ${a.order}.` : '';
  const said = `Le chantier dit : « ${ARRIVED[a.said]} ».`;
  if (a.said === 'ALL') return a.orderId === order ? `${said} Les quantités attendues sont proposées : comparez avec le bon.` : said;
  return `${said} Écrivez seulement ce que vous gardez : ce qui manque reste attendu sur la commande.`;
}

/** T316: what is above the order, in words; empty when nothing is. */
export function aboveOrder(lines: DraftLine[]): string {
  const n = (v: number) => v.toLocaleString('fr-FR', { maximumFractionDigits: 3 });
  return lines.filter(l => l.bcLineId && l.left != null && (l.quantity ?? 0) > l.left).map(l => `« ${l.item} » : ${n(l.quantity! - l.left!)} ${l.uom ?? ''} de plus que la commande.`).join(' ');
}

/** Lines with a quantity are received; a line at 0 or empty was not delivered. Null = nothing valid to send. */
export function receivedLines(lines: DraftLine[]): { bcLineId: string | null; itemId: string; quantity: number; uom: string | null }[] | null {
  const kept = lines.filter(l => (l.quantity ?? 0) > 0);
  if (!kept.length || kept.some(l => !l.itemId)) return null;
  return kept.map(l => ({ bcLineId: l.bcLineId, itemId: l.itemId!, quantity: l.quantity!, uom: l.uom }));
}

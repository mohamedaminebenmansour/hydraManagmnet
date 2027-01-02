import { StatusLook } from '@app/shared/list/grid.component';
import { moneyText } from '@app/shared/ui/money.component';
import { IconName } from '@app/shared/ui/icons';
import { Tone } from '@app/shared/ui/status.component';
import { AccountState, AdvanceWay, Candidate, ContractRequest, Decision, LineRequest, Source } from './subcontract.api';

/** T24: the words of the screens, the same as tn.hydra.subcontract.SubcontractWords (Excel, PDF). Colour + icon + word, always (DS-02). */
export const STATES: Record<AccountState, { label: string; tone: Tone; look: StatusLook }> = {
  TOO_MUCH_CAP: { label: 'Trop payé', tone: 'bad', look: { label: 'Trop payé', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' } },
  ADVANCE: { label: 'Avance en cours', tone: 'wait', look: { label: 'Avance en cours', icon: 'pi-history', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' } },
  TO_DECIDE: { label: 'À décider', tone: 'wait', look: { label: 'À décider', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' } },
  TO_PAY: { label: 'À payer', tone: 'info', look: { label: 'À payer', icon: 'pi-arrow-circle-up', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' } },
  UP_TO_DATE: { label: 'À jour', tone: 'ok', look: { label: 'À jour', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' } },
};

export const DECISIONS: Record<Decision, { label: string; tone: Tone }> = {
  DEDUCT: { label: 'Déduit', tone: 'info' },
  OFFERED: { label: 'Offert', tone: 'off' },
  ASK: { label: 'À décider', tone: 'wait' },
};

/** What the contract says about what we give him (CS-3). */
export const SUPPLY_RULES: { value: Decision; label: string }[] = [
  { value: 'ASK', label: 'Demander à chaque fois' },
  { value: 'DEDUCT', label: 'Déduire de son décompte' },
  { value: 'OFFERED', label: 'Offert (ne pas déduire)' },
];

/** T167: how an advance is repaid. */
export const ADVANCE_WAYS: { value: AdvanceWay; label: string }[] = [
  { value: 'ONCE', label: 'En une fois, dès le premier travail' },
  { value: 'SHARE', label: 'Une part de chaque situation (%)' },
  { value: 'FIXED', label: 'Un montant fixe par situation' },
];

/** « reprise 10 % de chaque situation »: the same words as the server. */
export function advanceText(w: { way: AdvanceWay; share: number | null; fixed: number | null }): string {
  return w.way === 'SHARE' ? `reprise ${rateText(w.share ?? 0)} de chaque situation` : w.way === 'FIXED' ? `reprise ${moneyText(w.fixed ?? 0)} TND par situation` : 'reprise en une fois';
}

export function advanceError(way: AdvanceWay, value: number | null): string | null {
  if (way === 'SHARE' && (value == null || value <= 0 || value > 100)) return 'Écrivez une part entre 0,01 et 100 %.';
  return way === 'FIXED' && (value == null || value <= 0) ? 'Écrivez le montant repris à chaque situation.' : null;
}

export const SOURCES: Record<Source, string> = { STOCK: 'Fourni par nous', LENT: 'Prêté par nous', PAYMENT: 'Payé à sa place', LATE: 'Retard' };
export const SOURCE_ICONS: Record<Source, IconName> = { STOCK: 'stock', LENT: 'delivery', PAYMENT: 'pay', LATE: 'late' };

/** What we give and deduct needs a price; what his contract says we lend free does not (QA-8). */
export function priceMissing(c: Candidate, price: number | null): boolean {
  if (c.source === 'PAYMENT') return false;
  return price == null ? !(c.source === 'LENT' && c.decision === 'OFFERED') : Number.isNaN(price) || price < 0;
}

/** « 2 sorties de stock, 1 prêt et 1 paiement pour ST-A : pas encore sur son compte. » */
export function handedWords(all: readonly Candidate[], name: string): string {
  const say = (s: Source, one: string, many: string) => { const n = all.filter(c => c.source === s).length; return n ? `${n} ${n === 1 ? one : many}` : ''; };
  const parts = [say('STOCK', 'sortie de stock', 'sorties de stock'), say('LENT', 'prêt', 'prêts'), say('PAYMENT', 'paiement', 'paiements')].filter(Boolean);
  return `${parts.length > 1 ? parts.slice(0, -1).join(', ') + ' et ' + parts[parts.length - 1] : parts[0]} pour ${name} : pas encore sur son compte.`;
}

export function stateLook(s: string): StatusLook {
  return (STATES as Record<string, { look: StatusLook }>)[s]?.look ?? { label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
}

/** A quantity in French: « 1 500 », « 2,5 ». */
export function qtyText(v: number | null | undefined): string {
  return v == null ? '—' : new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 4 }).format(v);
}

/** A calculated quantity, as a person types it: « 12,5 », four decimals at most. */
export function typedQty(v: number): string {
  return String(Math.round(v * 10000) / 10000).replace('.', ',');
}

/** A rate: « 5 % », « 19 % ». */
export function rateText(v: number): string {
  return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 }).format(v) + ' %';
}

/** Pure checks of the contract form, the same as the server (ContractService.check); tested in subcontract.spec.ts. Keys: field or « line-<n>-<field> ». */
export function contractErrors(r: ContractRequest): Record<string, string> {
  const e: Record<string, string> = {};
  const ref = r.reference.trim();
  if (!ref || ref.length > 40) e['reference'] = 'Écrivez la référence du contrat (40 caractères au plus).';
  if (r.title.trim().length < 2) e['title'] = "Écrivez l'objet du contrat.";
  if (!r.projectId) e['projectId'] = 'Choisissez le chantier.';
  if (!r.partyId) e['partyId'] = 'Choisissez le sous-traitant.';
  const rate = (v: number | null, max: number) => v == null || v < 0 || v > max;
  if (r.priceBasis === 'HT' && rate(r.vatRate, 30)) e['vatRate'] = 'La TVA est entre 0 et 30 %.';
  if (rate(r.retentionRate, 20)) e['retentionRate'] = 'La retenue de garantie est entre 0 et 20 %.';
  if (rate(r.advanceCapRate, 50)) e['advanceCapRate'] = 'Le plafond d\'avance est entre 0 et 50 %.';
  if (r.retentionBackDays != null && (r.retentionBackDays < 0 || r.retentionBackDays > 3650 || !Number.isInteger(r.retentionBackDays))) e['retentionBackDays'] = 'Un nombre de jours, de 0 à 3 650.';
  const way = r.advanceWay ?? 'ONCE', wrong = advanceError(way, (way === 'SHARE' ? r.advanceShare : r.advanceFixed) ?? null);
  if (wrong) e['advanceValue'] = wrong;
  // null: an attachement is validated, the lines change by an avenant (ST13).
  if (r.lines) {
    if (!r.lines.length) e['lines'] = 'Ajoutez au moins une ligne de prix.';
    Object.assign(e, lineErrors(r.lines));
  }
  return e;
}

/** The errors of priced lines, keyed `line-<i>-<field>` (contract or new lines of an avenant). */
export function lineErrors(lines: LineRequest[]): Record<string, string> {
  const e: Record<string, string> = {};
  lines.forEach((l, i) => {
    if (l.designation.trim().length < 2) e[`line-${i}-designation`] = 'Désignation ?';
    if (!l.unit.trim()) e[`line-${i}-unit`] = 'Unité ?';
    if (l.quantity == null || l.quantity <= 0) e[`line-${i}-quantity`] = 'Quantité > 0';
    if (l.unitPrice == null || l.unitPrice < 0) e[`line-${i}-unitPrice`] = 'Prix ≥ 0';
  });
  return e;
}

/** Reads a number typed in French (« 1 500,5 ») or with a dot; null when empty or unreadable. */
export function readNumber(text: string): number | null {
  const t = text.replace(/[\s\u00a0\u202f]/g, '').replace(',', '.');
  if (!t) return null;
  const n = Number(t);
  return isFinite(n) ? n : null;
}

/** ST17: « libérée le 21/12/2026 (caution bancaire n° CB-7) », the same words as the relevé PDF. */
export function releasedText(on: string, basis: string | null, ref: string | null, day: (d: string) => string): string {
  const caution = basis === 'CAUTION';
  return `libérée le ${day(on)} (${caution ? 'caution bancaire' : 'réception définitive'}${ref ? (caution ? ' n° ' : ', PV ') + ref : ''})`;
}

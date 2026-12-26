/** V1.7 (D147) — costs by lot: types of /api/costs, French labels and the rules of the key dialog. */
import { StateLook } from './payable.model';

export type CostKind = 'BC' | 'FACTURE' | 'SUBCONTRACT' | 'MOVEMENT';
export type CostPlace = 'LOT' | 'SITE' | 'OUT' | 'COMPANY' | 'TODO' | 'TOTAL';

export interface CostShare {
  projectId: string;
  projectName: string | null;
  place: CostPlace;
  lot: string | null;
  articleKey: string | null;
  article: string | null;
  nature: string;
  percent: number;
}

export interface CostKeyState {
  kind: CostKind;
  id: string;
  projectId: string;
  projectName: string;
  projectKind: 'CHANTIER' | 'SIEGE';
  amount: number | null;
  source: 'OWN' | 'ORDER' | 'NONE';
  follows: boolean;
  nature: string | null;
  shares: CostShare[];
  suggestion: CostShare[];
  canEdit: boolean;
}

export interface CostOptions {
  projectId: string;
  projectKind: 'CHANTIER' | 'SIEGE';
  lots: { name: string; articles: { key: string; label: string; stopped?: boolean }[] }[];
}

export interface LotRow {
  place: CostPlace;
  lot: string | null;
  market: number | null;
  committed: number;
  cost: number;
  paid: number;
  marketLeft: number | null;
  committedPercent: number | null;
  documents: number;
}

export interface CostSummary {
  projectId: string;
  projectName: string;
  projectKind: 'CHANTIER' | 'SIEGE';
  hasBordereau: boolean;
  rows: LotRow[];
  total: LotRow;
  assignedPercent: number | null;
  articlePercent: number | null;
  toAssign: number;
  toAssignAmount: number;
  unpricedOrders: number;
}

export interface CostPart {
  kind: CostKind;
  id: string;
  reference: string | null;
  date: string;
  partyName: string | null;
  projectId: string;
  projectName: string;
  place: CostPlace;
  lot: string | null;
  article: string | null;
  nature: string | null;
  percent: number;
  inherited: boolean;
  committed: number;
  cost: number;
  paid: number;
}

export interface CostPartPage {
  items: CostPart[];
  total: number;
  totalCommitted: number;
  totalCost: number;
  totalPaid: number;
  page: number;
  size: number;
}

export const COST_NATURES: { value: string; label: string }[] = [
  { value: 'MATERIAUX', label: 'Matériaux' },
  { value: 'MATERIEL', label: 'Matériel et engins' },
  { value: 'SOUS_TRAITANCE', label: 'Sous-traitance' },
  { value: 'MAIN_OEUVRE', label: 'Main-d’œuvre' },
  { value: 'TRANSPORT', label: 'Transport' },
  { value: 'LOCATION', label: 'Location' },
  { value: 'CARBURANT', label: 'Carburant et énergie' },
  { value: 'LABO', label: 'Laboratoire' },
  { value: 'FRAIS_GENERAUX', label: 'Frais généraux' },
  { value: 'DIVERS', label: 'Divers' },
];

export const COST_KINDS: { value: CostKind; label: string }[] = [
  { value: 'BC', label: 'Bon de commande' },
  { value: 'FACTURE', label: 'Facture' },
  { value: 'SUBCONTRACT', label: "Travaux d'un sous-traitant" },
  { value: 'MOVEMENT', label: 'Paiement sans facture' },
];

export const COST_PLACES: { value: CostPlace; label: string }[] = [
  { value: 'TODO', label: 'À imputer' },
  { value: 'LOT', label: 'Dans un lot' },
  { value: 'SITE', label: 'Frais de chantier' },
  { value: 'OUT', label: 'Hors bordereau' },
  { value: 'COMPANY', label: 'Siège' },
];

export function natureLabel(code: string | null): string {
  return COST_NATURES.find(n => n.value === code)?.label ?? '—';
}

export function placeLabel(place: CostPlace, lot: string | null): string {
  if (place === 'LOT') return lot ?? '—';
  if (place === 'COMPANY') return 'Siège (frais généraux)';
  if (place === 'TOTAL') return 'Total';
  return COST_PLACES.find(p => p.value === place)?.label ?? 'À imputer';
}

export function costStateLook(state: string): StateLook {
  return state === 'TODO'
    ? { label: 'À imputer', icon: 'pi-exclamation-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' }
    : { label: 'Imputé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' };
}

/** How much of the selling price is already committed: colour, icon and word (never the colour alone). */
export function marketLook(percent: number | null): StateLook | null {
  if (percent == null) return null;
  if (percent > 100) return { label: 'Dépasse le marché', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' };
  if (percent > 85) return { label: 'À surveiller', icon: 'pi-eye', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' };
  return { label: 'Dans le marché', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' };
}

/** One line of the dialog. `where` holds 'SITE', 'OUT' or 'LOT:<name>' so one picker is enough. */
export interface DraftShare {
  projectId: string;
  where: string | null;
  articleKey: string | null;
  nature: string | null;
  percent: number | null;
}

export function toDraft(s: CostShare): DraftShare {
  return {
    projectId: s.projectId, nature: s.nature, percent: s.percent, articleKey: s.articleKey,
    where: s.place === 'LOT' ? `LOT:${s.lot}` : s.place === 'COMPANY' ? null : s.place,
  };
}

/** Percentages with 6 decimals at most, always exactly 100 in total: the last line takes the rest. */
export function splitEqually(count: number): number[] {
  if (count <= 0) return [];
  const unit = 1_000_000;
  const each = Math.floor((100 * unit) / count);
  return Array.from({ length: count }, (_, i) => (i === count - 1 ? 100 * unit - each * (count - 1) : each) / unit);
}

export function sumPercent(lines: readonly DraftShare[]): number {
  return Math.round(lines.reduce((a, l) => a + (l.percent ?? 0), 0) * 1_000_000) / 1_000_000;
}

/** Why the key cannot be saved yet, or null. The server checks again. */
export function keyProblem(lines: readonly DraftShare[], siege: (projectId: string) => boolean): string | null {
  if (lines.length === 0) return 'Ajoutez au moins une ligne.';
  if (lines.some(l => !siege(l.projectId) && !l.where)) return 'Choisissez un lot, « Frais de chantier » ou « Hors bordereau ».';
  if (lines.some(l => !l.nature)) return 'Choisissez la nature de la dépense.';
  if (lines.some(l => !l.percent || l.percent <= 0)) return 'Chaque part doit être supérieure à 0 %.';
  const total = sumPercent(lines);
  return total === 100 ? null : `Le total des parts est de ${total.toLocaleString('fr-FR')} % : il doit être de 100 %.`;
}

export function toRequest(lines: readonly DraftShare[], siege: (projectId: string) => boolean) {
  return lines.map(l => {
    const office = siege(l.projectId);
    const lot = !office && l.where?.startsWith('LOT:') ? l.where.slice(4) : null;
    return {
      projectId: l.projectId, place: office ? 'COMPANY' : lot != null ? 'LOT' : l.where, lot,
      articleKey: lot != null ? l.articleKey : null, nature: l.nature, percent: l.percent,
    };
  });
}

/** The page where the document itself is read. */
export function costDocLink(kind: CostKind, id: string): string {
  return kind === 'BC' ? `/stock/commandes/${id}` : kind === 'FACTURE' ? `/stock/factures/${id}`
    : kind === 'SUBCONTRACT' ? `/sous-traitants/${id}` : `/tresorerie/operations/${id}`;
}

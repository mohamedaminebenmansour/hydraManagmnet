import { StatusLook } from '@app/shared/list/grid.component';
import { Tone } from '@app/shared/ui/status.component';
import { IconName } from '@app/shared/ui/icons';
import { moneyText } from '@app/shared/ui/money.component';
import { Check, Figures, Line, MarketRequest, MarketState, Missing } from './market.api';

/** T27: the words of the screens, the same as tn.hydra.market.MarketWords (Excel). Colour + icon + word, always (DS-02). */
export const STATES: Record<MarketState, { label: string; tone: Tone; look: StatusLook }> = {
  RECEIVED_MORE: { label: 'Reçu en plus', tone: 'wait', look: { label: 'Reçu en plus', icon: 'pi-exclamation-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' } },
  TO_COLLECT: { label: 'À encaisser', tone: 'info', look: { label: 'À encaisser', icon: 'pi-arrow-circle-down', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' } },
  UP_TO_DATE: { label: 'À jour', tone: 'ok', look: { label: 'À jour', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' } },
};

/** T40: the level of a check, by a word, an icon and a colour (DS-02). */
export const CHECK_LOOK: Record<Check['level'], { word: string; icon: IconName }> = {
  URGENT: { word: 'Urgent', icon: 'refused' }, TODO: { word: 'À vérifier', icon: 'late' }, INFO: { word: 'À savoir', icon: 'info' },
};

export function stateLook(s: string): StatusLook {
  return (STATES as Record<string, { look: StatusLook }>)[s]?.look ?? { label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
}

/** One line of the calculation MK1: letter, words, amount, and whether it is taken off. */
export interface FigureLine { letter: string; label: string; amount: number; minus?: boolean; strong?: boolean }

/** rates (T85): those of the last day of the period, written beside the line. */
export function figureLines(f: Figures, rates?: { vat: number; rs: number; vatWithheld: number }): FigureLine[] {
  const at = (v: number | undefined) => (v == null ? '' : ` ${rateText(v)}`);
  return [
    { letter: 'A', label: 'Travaux cumulés HT', amount: f.worksHt },
    { letter: 'B', label: 'Déjà décompté HT', amount: f.previousHt, minus: true },
    { letter: 'C', label: 'Travaux de la période HT', amount: f.periodHt, strong: true },
    { letter: 'D', label: 'TVA' + at(rates?.vat), amount: f.vat },
    { letter: 'E', label: 'TTC de la période', amount: f.periodTtc, strong: true },
    { letter: 'F', label: 'Retenue de garantie', amount: f.retention, minus: true },
    { letter: 'G', label: 'Remboursement de l\'avance', amount: f.advanceRepaid, minus: true },
    { letter: 'H', label: 'Retenue à la source' + at(rates?.rs), amount: f.rs, minus: true },
    { letter: 'I', label: 'Retenue de TVA' + at(rates?.vatWithheld), amount: f.vatWithheld, minus: true },
    { letter: 'J', label: 'Net à payer', amount: f.net, strong: true },
  ];
}

/** A quantity in French: « 1 500 », « 2,5 ». */
export function qtyText(v: number | null | undefined): string {
  return v == null ? '—' : new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 4 }).format(v);
}

/** A calculated quantity, as a person types it: « 12,5 », four decimals at most. */
export function typedQty(v: number): string {
  return String(Math.round(v * 10000) / 10000).replace('.', ',');
}

/** Under a cumul: its share of the market, the draft, and what was billed at an older price (T86, MK11). */
export function doneText(l: Line): string {
  const old = (l.parts ?? []).filter(p => p.price !== l.unitPrice);
  return [l.quantity ? `${String(Math.round((l.done / l.quantity) * 1000) / 10).replace('.', ',')} %` : '', l.draft ? `${qtyText(l.draft)} en brouillon` : '',
    ...old.map(p => `${qtyText(p.quantity)} à ${moneyText(p.price)}`)].filter(Boolean).join(' · ');
}

/** A rate: « 19 % ». */
export function rateText(v: number): string {
  return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 2 }).format(v) + ' %';
}

/** « 12,5 » or « 12.5 » → 12.5; empty → null; not a number → NaN. */
export function readNumber(text: string): number | null {
  const t = (text ?? '').trim().replace(/\s/g, '').replace(',', '.');
  if (!t) return null;
  return /^-?\d+(\.\d+)?$/.test(t) ? Number(t) : NaN;
}

/** The checks of the market form, said before the server (the server checks again). key → French message. */
export function marketErrors(r: MarketRequest): Record<string, string> {
  const e: Record<string, string> = {};
  if (!r.projectId) e['projectId'] = 'Choisissez le chantier.';
  if (!r.partyId) e['partyId'] = 'Choisissez le client.';
  if (!r.reference.trim()) e['reference'] = 'Indiquez la référence du marché.';
  const rate = (key: keyof MarketRequest, max: number, what: string) => {
    const v = r[key] as number | null;
    if (v != null && (Number.isNaN(v) || v < 0 || v > max)) e[key] = `${what} est un pourcentage entre 0 et ${max}.`;
  };
  rate('vatRate', 30, 'La TVA');
  rate('retentionRate', 20, 'La retenue de garantie');
  rate('rsRate', 15, 'La retenue à la source');
  rate('vatWithholdingRate', 100, 'La retenue de TVA');
  rate('advanceRecoveryRate', 100, 'Le remboursement de l\'avance');
  if (r.advanceAmount != null && (Number.isNaN(r.advanceAmount) || r.advanceAmount < 0)) e['advanceAmount'] = 'L\'avance est un montant positif.';
  return e;
}

/** T35 S1 (IF7): one sentence for the client, one for the company; the link only for who may complete it. */
export function missingLines(missing: Missing[], partyId: string, mayClient: boolean, mayCompany: boolean) {
  const names = (w: Missing['where']) => missing.filter(m => m.where === w).map(m => m.label).join(', ');
  const client = names('CLIENT'), company = names('COMPANY');
  return [
    ...(client ? [{ where: 'CLIENT', text: `Pour facturer, il manque sur la fiche du client : ${client}.`, action: 'Compléter la fiche',
      link: mayClient ? '/tresorerie/parties/' + partyId : null }] : []),
    ...(company ? [{ where: 'COMPANY', text: `Pour facturer, il manque sur la fiche de votre société : ${company}.`, action: 'Compléter la société',
      link: mayCompany ? '/entreprise' : null }] : []),
  ];
}

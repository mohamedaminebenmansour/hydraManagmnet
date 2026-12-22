import { Tone } from '@app/shared/ui/status.component';
import { SourceCode } from './source.api';

/** The words of the source of a payment (T57), the same on every page. Tested in source.spec.ts. */
const LOOKS: Record<SourceCode, { label: string; tone: Tone }> = {
  INVOICE: { label: 'Facture', tone: 'ok' }, TICKET: { label: 'Ticket de caisse', tone: 'ok' }, GAP: { label: 'Comptage de caisse', tone: 'ok' },
  SUBCONTRACT: { label: 'Compte du sous-traitant', tone: 'ok' }, DELIVERY: { label: 'Bon de livraison', tone: 'ok' }, ORDER: { label: 'Commande', tone: 'ok' },
  PAPER: { label: 'Document joint', tone: 'ok' }, REASON: { label: 'Sans document, raison écrite', tone: 'off' }, NONE: { label: 'Sans document', tone: 'wait' },
};

export const sourceLook = (code: SourceCode): { label: string; tone: Tone } => LOOKS[code];

/** One click for the usual reasons; anything else is typed. */
export const REASONS = ['Salaire ou journée', 'Impôt ou CNSS', 'Frais de banque', 'Petit achat sans ticket', 'Document à venir'];

export interface PaidSources { percent: number | null; before: number | null; sourced: number; explained: number; missing: number; count: number }

/** « 1 paiement n'a ni document ni raison » : what is left to do, or that nothing is. */
export function leftText(s: PaidSources): string {
  if (s.count === 0) return s.explained > 0 ? 'Le reste a une raison écrite.' : 'Tout a un document.';
  return s.count === 1 ? "1 paiement n'a ni document ni raison" : `${s.count} paiements n'ont ni document ni raison`;
}

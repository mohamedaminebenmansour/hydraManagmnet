import type { Decision, LookCode } from '@app/core/services/decisions.service';
import { roleLabel } from '@app/core/models/process.model';
import { moneyText } from '@app/shared/ui/money.component';

/** T69: the words of a decision. Tested in decisions.spec.ts. */
export const LOOKS: Record<LookCode, string> = {
  PROOF: 'Sans justificatif',
  SOURCE: 'Aucun document lié',
  INVOICE_GAP: 'Facture validée avec un écart',
  TWICE: 'Peut-être payé deux fois',
  RIB: 'RIB nouveau ou à vérifier',
  DELIVERY: 'Bon de livraison déjà vu',
  ADVANCE: 'Avance pas encore justifiée',
  BOX: 'Tient encore une caisse',
  OWN: 'C\'est votre demande',
  VISAS: 'Plusieurs validations',
  LIMIT: 'Montant à décider seul',
};
/** A fact about the circuit, not something wrong with the paper. */
const CALM: LookCode[] = ['OWN', 'VISAS', 'LIMIT'];

const SOURCES: Record<string, string> = {
  INVOICE: 'Facture liée', TICKET: 'Ticket du chantier', GAP: 'Écart de caisse décidé', SUBCONTRACT: 'Sur le contrat du sous-traitant',
  DELIVERY: 'Bon de livraison donné', ORDER: 'Commande liée', PAPER: 'Justificatif joint',
};

export interface Rule { tone: 'ok' | 'wait' | 'info'; text: string }

/** The line « rule » of a decision: what is wrong first, then what the circuit asks, else what the payment pays. */
export function rulesOf(d: Decision): Rule[] {
  // Without a paper nothing is linked either: said once.
  const looks = d.looks.filter(l => l !== 'SOURCE' || !d.looks.includes('PROOF'));
  const rules: Rule[] = looks.map(l => ({ tone: CALM.includes(l) ? 'info' : 'wait', text: LOOKS[l] ?? 'À vérifier' }));
  if (!rules.some(r => r.tone === 'wait') && d.source && SOURCES[d.source]) rules.unshift({ tone: 'ok', text: SOURCES[d.source] });
  if (d.insteadOf) rules.unshift({ tone: 'info', text: `À faire par : ${roleLabel(d.insteadOf)}` });
  return rules;
}

export function sinceText(iso: string | null, now = new Date()): string {
  if (!iso) return '';
  const day = (x: Date) => new Date(x.getFullYear(), x.getMonth(), x.getDate()).getTime();
  const days = Math.round((day(now) - day(new Date(iso))) / 86_400_000);
  return days <= 0 ? 'depuis aujourd\'hui' : days === 1 ? 'depuis hier' : `depuis ${days} jours`;
}

export const ACT: Record<Decision['act'], { button: string; done: string }> = {
  APPROVE: { button: 'Valider', done: 'Validé' },
  SEND: { button: 'Envoyer', done: 'Envoyé au valideur' },
  EXECUTE: { button: 'Exécuter', done: 'Exécuté' },
  SERVICE: { button: 'Travail fait', done: 'Travail dit fait' },
};

export const REASONS = ['Papier manquant', 'Montant à revoir', 'Déjà payé'];
export const NEED_REASONS = ['Pas nécessaire maintenant', 'Déjà commandé', 'Trop'];

export function nameOf(d: Decision): string { return d.who ?? d.what ?? 'Sans bénéficiaire'; }

export function sumText(list: Decision[]): string {
  return moneyText(list.reduce((millimes, d) => millimes + Math.round((d.amount ?? 0) * 1000), 0) / 1000) + '\u00a0TND';
}

/** What a sentence says of a decision: with its amount when it has one. */
export function said(d: Decision): string { return d.amount == null ? nameOf(d) : `${nameOf(d)}, ${sumText([d])}`; }

/** Where the whole file is: every detail, the same buttons, and the address of the e-mails. */
export function fileLink(d: Decision): string {
  if (d.subjectType === 'SITE_REQUEST') return '/besoins';
  return d.subjectType === 'CASH_MOVEMENT' ? `/processus/etapes/${d.stepInstanceId}/validation` : `/processes/${d.instanceId}`;
}

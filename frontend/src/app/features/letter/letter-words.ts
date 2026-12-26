import { dateText } from '@app/shared/forms/date-text';
import type { StatusLook } from '@app/shared/list/grid.component';
import type { Tone } from '@app/shared/ui/status.component';
import { Channel, Letter, LetterFile, LetterState, RemindKind } from './letter.api';

/** T95: the words of the register, the same as LetterWords of the server. Pure, tested in letter.spec.ts. */
export const tunisToday = () => new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' });

const look = (label: string, icon: string, c: 'ok' | 'wait' | 'bad' | 'info', tone: Tone = c): StatusLook & { tone: Tone } => ({ label, icon, color: `var(--hy-${c})`, soft: `var(--hy-${c}-soft)`, tone });
const off = (label: string, icon: string): StatusLook & { tone: Tone } => ({ label, icon, color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', tone: 'off' });

export const STATES: Record<LetterState | 'CANCELLED', StatusLook & { tone: Tone }> = {
  DRAFT: off('Brouillon', 'pi-pencil'), TO_SEND: look('À envoyer', 'pi-send', 'wait'), TO_PROVE: look('À faire tamponner', 'pi-send', 'wait'), WAITING: look('Réponse attendue', 'pi-clock', 'info'), TO_ANSWER: look('À répondre', 'pi-exclamation-triangle', 'wait'),
  DONE: look('Terminé', 'pi-check-circle', 'ok'), CANCELLED: off('Annulé', 'pi-times-circle'),
};
export const stateOf = (l: Letter) => STATES[l.cancelReason ? 'CANCELLED' : l.state];
export const letterLook = (s: string): StatusLook => STATES[s as LetterState] ?? off(s, 'pi-circle');

export const CHANNELS: Record<Channel, string> = { HAND: 'Remis en main propre', POST: 'Poste, avec accusé', EMAIL: 'E-mail', TUNEPS: 'TUNEPS', WHATSAPP: 'WhatsApp' };
export const FILES: Record<LetterFile['kind'], string> = { STAMPED: 'Copie avec cachet', SCAN: 'Courrier reçu', ANNEX: 'Annexe', SENT: 'La lettre envoyée' };

/** The next step, in one sentence. */
export function letterNext(l: Letter): string {
  if (l.cancelReason) return `Annulé : ${l.cancelReason}. Son numéro reste dans le registre.`;
  if (l.closeNote) return `Terminé : ${l.closeNote}.`;
  switch (l.state) {
    case 'DRAFT': return 'Relisez le texte, puis donnez-lui son numéro. Ensuite il ne change plus.';
    case 'TO_SEND': return `Relance du ${dateText(l.datedOn)} : envoyez-la, puis dites sur la page « ${l.link?.replace('Relance : ', '') ?? 'concernée'} » qu'elle est partie.`;
    case 'TO_PROVE': return `Imprimez, faites tamponner la copie, puis joignez-la${l.late ? `. C'était à faire avant le ${dateText(l.due)}` : ` avant le ${dateText(l.due)}`}. Sans cachet, rien n'est prouvé.`;
    case 'WAITING': return l.late ? `Reçu le ${dateText(l.receivedOn)}, réponse attendue le ${dateText(l.due)} : relancez.` : `Reçu le ${dateText(l.receivedOn)}. Réponse attendue avant le ${dateText(l.due)}.`;
    case 'TO_ANSWER': return l.late ? `Il fallait répondre avant le ${dateText(l.due)} : répondez maintenant.` : `À répondre avant le ${dateText(l.due)}.`;
    default: return l.aboutKind && l.sentOn ? `Relance envoyée le ${dateText(l.sentOn)}.` : l.replies ? `Réponse : ${l.replies}.` : l.direction === 'OUT' ? 'Prouvé par le cachet. Aucune réponse attendue.' : 'Aucune réponse demandée.';
  }
}

/** « 15 » → 15, « » → null, anything else → NaN. */
export function typedDays(t: string): number | null {
  const s = t.trim();
  return !s ? null : /^\d{1,3}$/.test(s) && Number(s) <= 365 ? Number(s) : NaN;
}

/** A place the server could not fill: the letter takes no number while there is one. */
export const holes = (t: string): number => (t.match(/\[à compléter : [^\]]*\]/g) ?? []).length;

/** The words a model may use between braces. */
export const PLACES = ['{chantier}', '{marché}', '{marché signé le}', '{client}', '{société}', '{date}', '{cause}', '{premier jour}', '{dernier jour}', '{période}', '{jours}', '{lieu}', '{mesure}', '{ordre}', '{ordre reçu le}', '{montant}', '{motif}', '{détail}',
  '{décompte}', '{commande}', '{commandé le}', '{contrat}', '{attente}', '{attendu le}', '{dernier travail}', '{reste}', '{dépôt}', '{rappel}'];

/** T191: the page of the thing a reminder is about, where « Relancer » is. */
export function remindPlace(kind: string | null, id: string | null, market: string | null): [string, Record<string, string>] | null {
  if (!id) return null;
  switch (kind as RemindKind) {
    case 'SUPPLIER_ORDER': return ['/stock/commandes/' + id, {}];
    case 'SUB_CONTRACT': return ['/sous-traitants/' + id, {}];
    case 'CLIENT_BILL': return market ? ['/marches/' + market, { onglet: 'decomptes', voir: id }] : null;
    default: return null;
  }
}

import { dateText } from '@app/shared/forms/date-text';
import type { StatusLook } from '@app/shared/list/grid.component';
import type { Tone } from '@app/shared/ui/status.component';
import { Claim, ClaimKind, ClaimState } from './claim.api';

/** R-54-12: the words of the claims, the same as ClaimWords of the server. Pure, tested in claim.spec.ts. */
export const KINDS: Record<ClaimKind, string> = { ADVANCE: 'Avance', PRICE_UPDATE: 'Actualisation des prix', LATE_INTEREST: 'Intérêts de retard', INDEMNITY: 'Indemnité d\'arrêt', EXTRA_WORK: 'Travaux en plus' };

const look = (label: string, icon: string, c: 'ok' | 'wait' | 'bad' | 'info'): StatusLook & { tone: Tone } => ({ label, icon, color: `var(--hy-${c})`, soft: `var(--hy-${c}-soft)`, tone: c });

export const STATES: Record<ClaimState, StatusLook & { tone: Tone }> = {
  FOUND: look('À réclamer', 'pi-wallet', 'wait'), TO_ASK: look('Lettre à envoyer', 'pi-send', 'wait'), WAITING: look('Sans réponse du client', 'pi-clock', 'info'), ACCEPTED: look('Accepté', 'pi-check-circle', 'ok'),
  REFUSED: look('Refusé', 'pi-times-circle', 'bad'), DROPPED: { label: 'Pas réclamé', icon: 'pi-minus-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', tone: 'off' },
};
export const claimLook = (s: string): StatusLook => STATES[s as ClaimState] ?? { label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };

/** A line HYDRA proposes has no id: this one stays the same between two readings. */
export const claimKey = (c: Claim) => c.id ?? `${c.marketId}/${c.kind}/${c.stopId ?? ''}`;

/** The next step, in one sentence. */
export function claimNext(c: Claim): string {
  switch (c.state) {
    case 'FOUND': return c.missing ? `${c.missing}.` : 'Vérifiez le montant, puis décidez : réclamer ou non.';
    case 'TO_ASK': return c.letter ? `Lettre : ${c.letter}. Dès qu'elle est tamponnée, la demande est faite.` : 'La lettre est à envoyer. Le modèle contient déjà le montant et le motif.';
    case 'WAITING': return `Demandé le ${dateText(c.askedOn)}${c.askRef ? ` (${c.askRef})` : ''}. ` + (c.late ? `Réponse attendue le ${dateText(c.due)} : relancez le client.` : `Réponse attendue avant le ${dateText(c.due)}.`);
    case 'ACCEPTED': return `Accepté le ${dateText(c.answeredOn)}. Ajoutez la somme au prochain décompte, ou attendez le virement.`;
    case 'REFUSED': return `Refusé le ${dateText(c.answeredOn)}${c.answerNote ? ` : ${c.answerNote}` : ''}.`;
    case 'DROPPED': return `La société a choisi de ne pas réclamer : ${c.dropReason}.`;
  }
}

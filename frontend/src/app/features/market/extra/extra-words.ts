import { dateText } from '@app/shared/forms/date-text';
import type { StatusLook } from '@app/shared/list/grid.component';
import type { Tone } from '@app/shared/ui/status.component';
import { Extra, ExtraState } from './extra.api';

const look = (label: string, icon: string, c: 'ok' | 'wait' | 'bad' | 'info'): StatusLook & { tone: Tone } => ({ label, icon, color: `var(--hy-${c})`, soft: `var(--hy-${c}-soft)`, tone: c });
const off = (label: string, icon: string): StatusLook & { tone: Tone } => ({ label, icon, color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', tone: 'off' });

/** T122: the words of a work in addition, the same as ExtraRules of the server. Pure, tested in extra.spec.ts. */
export const STATES: Record<ExtraState, StatusLook & { tone: Tone }> = {
  TO_PRICE: look('Prix à fixer', 'pi-calculator', 'wait'), TO_ASK: look('À demander au client', 'pi-wallet', 'wait'), LETTER: look('Lettre à envoyer', 'pi-send', 'wait'),
  WAITING: look('Sans réponse du client', 'pi-clock', 'info'), ACCEPTED: look('Accepté', 'pi-check-circle', 'ok'), REFUSED: look('Refusé', 'pi-times-circle', 'bad'),
  DROPPED: off('Pas demandé', 'pi-minus-circle'), CANCELLED: off('Annulé', 'pi-replay'),
};
export const extraLook = (s: string): StatusLook => STATES[s as ExtraState] ?? { label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };
export const isOpen = (e: Extra) => e.state === 'TO_PRICE' || e.state === 'TO_ASK';

/** The next step, in one sentence, for who reads it. */
export function extraNext(e: Extra): string {
  const when = e.late ? `Le client devait le savoir avant le ${dateText(e.due)}.` : `À demander avant le ${dateText(e.due)}.`;
  switch (e.state) {
    case 'TO_PRICE': return e.canFollow ? `Ce travail n'a pas de prix : fixez-le pour pouvoir le demander. ${when}` : `Le bureau doit fixer le prix. ${when}`;
    case 'TO_ASK':
      if (!e.canFollow) return `Le bureau doit le demander au client. ${when}`;
      return e.marketId ? `Il est compté dans « Argent à réclamer ». ${when}` : `Ce chantier n'a pas encore de marché client dans HYDRA : créez-le pour demander ce travail. ${when}`;
    case 'LETTER': return `La demande est prête, le client ne l'a pas encore reçue. ${when}`;
    case 'WAITING': return 'Le client a reçu la demande. Sa réponse est attendue.';
    case 'ACCEPTED': return 'Le client a accepté.';
    case 'REFUSED': return `Le client a refusé${e.reason ? ` : ${e.reason}` : ''}.`;
    case 'DROPPED': return `La société a choisi de ne pas le demander : ${e.reason}.`;
    case 'CANCELLED': return `Annulé : ${e.reason}.`;
  }
}

/** Written days after the work: the client asks why. */
export function lateNote(e: Extra): string {
  const days = Math.round((Date.parse(e.notedOn) - Date.parse(e.day)) / 86_400_000);
  return days < 1 ? '' : days === 1 ? 'Noté le lendemain' : `Noté ${days} jours après`;
}

import type { StatusLook } from '@app/shared/list/grid.component';
import { dateText } from '@app/shared/forms/date-text';
import type { Tone } from '@app/shared/ui/status.component';
import { Clock, ClockState, OrderKind, OrderRow, Stop, StopState } from './delay.api';

/** T94: the words of the screens. The same as Words and DelayClocks.Line of the server. Pure, tested in delay.spec.ts. */
export const days = (n: number) => `${n} ${n > 1 ? 'jours' : 'jour'}`;

export const CLOCK_TONE: Record<ClockState, Tone> = {
  NO_DELAY: 'wait', NOT_STARTED: 'info', RUNNING: 'ok', SOON: 'wait', URGENT: 'bad', STOPPED: 'info', LATE: 'bad', CAPPED: 'bad', FINISHED: 'ok',
};

export function clockText(state: ClockState, daysLeft: number | null): string {
  switch (state) {
    case 'NO_DELAY': return 'Délai à saisir';
    case 'NOT_STARTED': return 'Pas commencé';
    case 'FINISHED': return 'Terminé';
    case 'LATE': case 'CAPPED': return `En retard de ${days(-(daysLeft ?? 0))}`;
    case 'STOPPED': return `Arrêté, reste ${days(daysLeft ?? 0)}`;
    default: return daysLeft ? `Reste ${days(daysLeft)}` : 'Dernier jour';
  }
}

/** Where the end comes from, in one line that a person can check with the papers. */
export function clockWhy(c: Clock): string {
  if (!c.start || !c.end) return '';
  const parts = [`Début le ${dateText(c.start)}`, `fin prévue le ${dateText(c.firstEnd)}`];
  if (c.stoppedDays) parts.push(`+ ${days(c.stoppedDays)} d'arrêt par ordre de service`);
  if (c.addedDays) parts.push(`+ ${days(c.addedDays)} de prolongation`);
  return parts.join(' · ') + '.';
}

export const ORDERS: Record<OrderKind, { label: string; day: string }> = {
  START: { label: 'Commencement', day: 'Les travaux commencent le' }, STOP: { label: 'Arrêt', day: 'Premier jour d\'arrêt' }, RESTART: { label: 'Reprise', day: 'Premier jour de travail' },
  EXTENSION: { label: 'Prolongation', day: '' }, OTHER: { label: 'Autre ordre', day: '' },
};

export function orderText(o: OrderRow): string {
  return `${o.paper === 'AVENANT' ? 'Avenant' : 'OS'}${o.number ? ' n° ' + o.number : ''} du ${dateText(o.datedOn)}`;
}

export function orderEffect(o: OrderRow): string {
  switch (o.kind) {
    case 'START': return `Commence le ${dateText(o.effectiveOn)}`;
    case 'STOP': return `Arrête à partir du ${dateText(o.effectiveOn)}`;
    case 'RESTART': return `Reprend le ${dateText(o.effectiveOn)}`;
    case 'EXTENSION': return `Ajoute ${days(o.days ?? 0)}`;
    default: return o.subject ?? 'Ne change pas le délai';
  }
}

const look = (label: string, icon: string, c: 'ok' | 'wait' | 'bad' | 'info'): StatusLook => ({ label, icon, color: `var(--hy-${c})`, soft: `var(--hy-${c}-soft)` });
export const STOP_STATES: Record<StopState, StatusLook & { tone: Tone }> = {
  TO_REQUEST: { ...look('À demander au client', 'pi-send', 'wait'), tone: 'wait' }, WAITING: { ...look('Sans réponse du client', 'pi-clock', 'info'), tone: 'info' },
  ACCEPTED: { ...look('Accepté', 'pi-check-circle', 'ok'), tone: 'ok' }, REFUSED: { ...look('Refusé par le client', 'pi-times-circle', 'bad'), tone: 'bad' },
  OURS: { label: 'À notre charge', icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)', tone: 'off' },
};
export const stopLook = (s: string): StatusLook => STOP_STATES[s as StopState] ?? { label: s, icon: 'pi-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' };

export const FILE_KINDS: Record<Stop['files'][number]['kind'], string> = { PROOF: 'Preuve', REQUEST: 'Demande au client', ANSWER: 'Réponse du client' };

export function stopPeriod(s: Pick<Stop, 'startedOn' | 'endedOn' | 'days'>): string {
  if (!s.endedOn) return `Arrêté depuis le ${dateText(s.startedOn)}, ${days(s.days)}`;
  return s.endedOn === s.startedOn ? `Le ${dateText(s.startedOn)}, 1 jour` : `Du ${dateText(s.startedOn)} au ${dateText(s.endedOn)}, ${days(s.days)}`;
}

/** The next thing to do for this stop, or why nothing is left. */
export function stopNext(s: Stop): string {
  switch (s.state) {
    case 'TO_REQUEST': return s.late ? `Le délai de demande est passé depuis le ${dateText(s.due)}. Demandez quand même : le client peut accepter.` : `À demander au client avant le ${dateText(s.due)}.`;
    case 'WAITING': return `Demandé le ${dateText(s.requestedOn)}${s.requestRef ? ' (' + s.requestRef + ')' : ''}. ` + (s.late ? `Réponse attendue le ${dateText(s.due)} : relancez le client.` : `Réponse attendue avant le ${dateText(s.due)}.`);
    case 'ACCEPTED': return `Accepté par ${s.answer}.`;
    case 'REFUSED': return `Refusé le ${dateText(s.refusedOn)}${s.refuseNote ? ' : ' + s.refuseNote : ''}.`;
    default: return 'Cette cause ne donne pas de jours : l\'arrêt reste ici pour l\'histoire du chantier.';
  }
}

/** A positive number typed in French, or null when empty; NaN when it is not one. */
export function typed(text: string, max: number, decimals = 0): number | null {
  const t = text.trim().replace(/\s/g, '').replace(',', '.');
  if (!t) return null;
  const ok = new RegExp(decimals ? `^\\d+(\\.\\d{1,${decimals}})?$` : '^\\d+$').test(t);
  return ok && Number(t) <= max ? Number(t) : NaN;
}

export const shown = (v: number | null | undefined) => (v == null ? '' : String(v).replace('.', ','));
export const tunisToday = () => new Date().toLocaleDateString('sv-SE', { timeZone: 'Africa/Tunis' });

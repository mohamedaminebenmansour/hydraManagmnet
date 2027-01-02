import { dateText } from '@app/shared/forms/date-text';
import { StatusLook } from '@app/shared/list/grid.component';
import { ChainLink } from '@app/shared/ui/chain.component';
import { moneyText } from '@app/shared/ui/money.component';
import { Tone } from '@app/shared/ui/status.component';
import { Bill, BillState, ClientDelay, PlacedReceipt, StepKind } from './market.api';

/** T88: the words of the life of a client bill (docs/modules/market/vie-du-decompte.md §2). Colour + icon + word, always (DS-02). */
export const BILL_STATES: Record<BillState, { label: string; tone: Tone; look: StatusLook }> = {
  TO_FILE: { label: 'À déposer', tone: 'wait', look: { label: 'À déposer', icon: 'pi-send', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' } },
  FILED: { label: 'Déposé', tone: 'info', look: { label: 'Déposé', icon: 'pi-inbox', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' } },
  RETURNED: { label: 'Renvoyé', tone: 'bad', look: { label: 'Renvoyé', icon: 'pi-times-circle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' } },
  ACCEPTED: { label: 'Accepté', tone: 'info', look: { label: 'Accepté', icon: 'pi-check', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' } },
  SENT: { label: 'Envoyé au paiement', tone: 'info', look: { label: 'Envoyé au paiement', icon: 'pi-wallet', color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' } },
  PART_PAID: { label: 'Payé en partie', tone: 'wait', look: { label: 'Payé en partie', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' } },
  PAID: { label: 'Payé', tone: 'ok', look: { label: 'Payé', icon: 'pi-check-circle', color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' } },
  ADVANCE: { label: 'Avance attendue', tone: 'wait', look: { label: 'Avance attendue', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' } },
};

/** What the button says, and what the step is called once said. */
export const STEP_WORDS: Record<StepKind, { button: string; done: string }> = {
  FILED: { button: 'Déposé chez le client', done: 'Déposé' }, RETURNED: { button: 'Renvoyé par le client', done: 'Renvoyé' },
  ACCEPTED: { button: 'Accepté par le client', done: 'Accepté' }, SENT: { button: 'Envoyé au paiement', done: 'Envoyé au paiement' },
  SHORT: { button: 'Dire pourquoi il manque', done: 'Payé en partie' },
};

/** T451: the reason of a part payment says nothing about where the paper is. */
const lastOf = (b: Bill) => b.steps.filter(s => s.kind !== 'SHORT').at(-1)?.kind;

const days = (n: number) => (n === 1 ? '1 jour' : `${n} jours`);

/** « en retard de 12 jours », « réponse attendue le 18/06/2026 », or nothing. */
export function awaited(b: Bill): string {
  if (b.paidOn || !b.state.due) return '';
  const what = lastOf(b) === 'FILED' ? 'Réponse' : 'Paiement';
  return b.state.lateDays > 0 ? `${what} en retard de ${days(b.state.lateDays)}` : `${what} attendu${what === 'Réponse' ? 'e' : ''} le ${dateText(b.state.due)}`;
}

/** The chain of one bill: what was said, what is awaited, the payment. */
export function billChain(b: Bill): ChainLink[] {
  const seen: Partial<Record<StepKind, number>> = {};
  const out: ChainLink[] = b.steps.map(s => {
    const n = (seen[s.kind] = (seen[s.kind] ?? 0) + 1);
    return { title: STEP_WORDS[s.kind].done + (n > 1 ? ` (${n})` : ''), tone: s.kind === 'RETURNED' ? 'bad' as const : s.kind === 'SHORT' ? 'wait' as const : 'ok' as const,
      detail: [dateText(s.day), s.note, s.by ? `dit par ${s.by}` : ''].filter(Boolean).join(' · ') };
  });
  const last = lastOf(b);
  if (!b.paidOn) {
    if (!last || last === 'RETURNED') out.push({ title: last ? 'À déposer de nouveau' : 'À déposer', detail: 'Date de dépôt non saisie', tone: 'wait' });
    if (last === 'FILED') out.push({ title: 'Réponse du client', detail: awaited(b), tone: b.state.lateDays > 0 ? 'bad' : 'wait' });
  }
  const waits = last === 'ACCEPTED' || last === 'SENT';
  out.push(b.paidOn ? { title: 'Payé', detail: dateText(b.paidOn) + (b.daysToPay == null ? '' : ` · ${days(b.daysToPay)} après le dépôt`), tone: 'ok' }
    : { title: b.paid > 0 ? 'Payé en partie' : 'Paiement', detail: waits ? awaited(b) : b.paid > 0 ? `reste ${moneyText(b.left)} TND` : 'pas encore',
      tone: waits ? (b.state.lateDays > 0 ? 'bad' : 'wait') : b.paid > 0 ? 'wait' : 'none' });
  return out;
}

/** CB8: the real delay, with the number of bills behind it; or that it is unknown, and why. */
export function delayText(d: ClientDelay): string {
  if (d.days == null) return 'Délai de ce client inconnu : il faut un décompte payé dont la date de dépôt est saisie.';
  const from = d.bills === 1 ? '1 décompte payé' : `${d.bills} derniers décomptes payés`;
  const parts = d.toAccept != null && d.toPay != null ? `, dont ${days(d.toAccept)} pour accepter et ${days(d.toPay)} pour payer` : '';
  return `Ce client paie en ${days(d.days)} après le dépôt${parts} (${d.bills === 1 ? from : 'médiane des ' + from}).`;
}

export const billName = (number: number | null) => (number == null ? 'Avance de démarrage' : `Décompte n°${number}`);

/** « n°1 : 150,850 · n°2 : 4 849,150 ». */
export function placesText(r: PlacedReceipt | undefined): string {
  if (!r) return '';
  const list = r.places.map(p => `${p.number == null ? 'avance' : 'n°' + p.number} : ${moneyText(p.amount)}`);
  if (r.unplaced > 0) list.push(`non placé : ${moneyText(r.unplaced)}`);
  return list.join(' · ') + (r.chosen ? ' (choisi)' : '');
}

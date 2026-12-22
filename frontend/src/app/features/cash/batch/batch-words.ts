import { NATURE_LABEL, MovementNature } from '@app/core/models/cash.model';
import { StatusLook } from '@app/shared/list/grid.component';
import { ICONS } from '@app/shared/ui/icons';
import { moneyText } from '@app/shared/ui/money.component';
import { AdvanceMove, BatchLine, BatchStatus, Mark, NewLine, RefillState } from './batch.api';

/** T25: the words of the relevés de caisse. Icon and word always beside the colour (DS-07). Tested in batch.spec.ts. */
export const day = (iso: string | null | undefined) => { if (!iso) return '—'; const [y, m, d] = iso.slice(0, 10).split('-'); return `${d}/${m}/${y}`; };

export const STATUS_LOOK: Record<BatchStatus, StatusLook> = {
  DRAFT: { label: 'En préparation', icon: ICONS.waiting, color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  VALIDATED: { label: 'Validé', icon: ICONS.ok, color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  CANCELLED: { label: 'Abandonné', icon: ICONS.refused, color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

export const REFILL_LOOK: Record<RefillState, StatusLook> = {
  NONE: { label: '—', icon: 'pi-minus', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  SKIPPED: { label: 'Pas de recharge', icon: 'pi-minus-circle', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
  TO_SEND: { label: 'Recharge à envoyer', icon: ICONS.send, color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  ROAD: { label: 'Recharge en route', icon: ICONS.transfer, color: 'var(--hy-info)', soft: 'var(--hy-info-soft)' },
  RECEIVED: { label: 'Recharge reçue', icon: ICONS.ok, color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' },
  CANCELLED: { label: 'Recharge annulée', icon: ICONS.refused, color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
};

/** A grid shows one status column: the state of the relevé, then the state of its refill once validated. */
export function rowState(status: BatchStatus, refill: RefillState): string {
  return status === 'VALIDATED' && refill !== 'NONE' ? `R_${refill}` : status;
}

export function stateLook(code: string): StatusLook {
  if (code.startsWith('R_')) return REFILL_LOOK[code.slice(2) as RefillState] ?? REFILL_LOOK.NONE;
  return STATUS_LOOK[code as BatchStatus] ?? REFILL_LOOK.NONE;
}

export const MARK_TEXT: Record<Mark, string> = {
  CAP: 'Au-dessus du plafond', NO_PHOTO: 'Sans photo', SAME_PHOTO: 'Photo déjà utilisée', TYPED: 'Saisi au bureau', NO_AMOUNT: 'Montant à lire',
};

/** The marks that ask the person to look (the others only say where the ticket comes from). */
export const MARK_BAD: ReadonlySet<Mark> = new Set<Mark>(['CAP', 'SAME_PHOTO', 'NO_AMOUNT']);

export function natureText(code: string | null): string {
  return code ? NATURE_LABEL[code as MovementNature] ?? code : 'Nature à choisir';
}

/** « Station ST-2 · par CHEF-1 » : to whom, by whom (a typed ticket says it with its mark « Saisi au bureau »). */
export function lineWho(l: BatchLine): string {
  return [l.partyName && l.partyName !== l.label ? l.partyName : null, !l.typed && l.author ? `par ${l.author}` : null]
    .filter(Boolean).join(' · ');
}

/** BL2, BL7: these are proved by a delivery note. On a ticket the number is asked, never required. */
export const hasDelivery = (nature: string | null) => nature === 'MATERIEL' || nature === 'LOCATION';

/** CB3: a refused line, or a lower amount, needs its reason; a retained line needs its nature and its amount. */
export function lineProblem(l: BatchLine): string | null {
  if (!l.retained) return l.reason ? null : 'Dites pourquoi : le porteur le verra.';
  if (l.counted == null) return 'Lisez le montant sur la photo.';
  if (!l.nature) return 'Choisissez la nature.';
  if (l.amount != null && l.retainedAmount != null && l.retainedAmount < l.amount && !l.reason) return 'Dites pourquoi le montant est réduit.';
  return null;
}

/** Checks of « Ajouter un ticket », the same as the server (BatchService.addLine). */
export function newLineErrors(l: NewLine, today: string, cap: number): Record<string, string> {
  const e: Record<string, string> = {};
  if (!l.date) e['date'] = 'Écrivez la date du ticket (jj/mm/aaaa).';
  else if (l.date > today) e['date'] = 'La date du ticket est dans le futur.';
  if (!l.label.trim()) e['label'] = 'Écrivez ce qui a été payé.';
  if (l.amount == null || l.amount <= 0) e['amount'] = 'Écrivez le montant du ticket.';
  else if (l.amount > cap) e['amount'] = `Au-dessus du plafond de ${moneyText(cap)} TND : passez par un bon pour paiement.`;
  return e;
}

/** CB7: the tickets go out and the same amount comes back: after the refill the box holds what it holds today, said against its fixed float. */
export function afterRefill(balance: number, floatAmount: number | null): string {
  const after = balance;
  if (floatAmount == null) return `Après la recharge, la caisse revient à ${moneyText(after)} TND.`;
  const gap = Math.round((after - floatAmount) * 1000) / 1000;
  return gap === 0 ? `Après la recharge, la caisse revient à son fonds fixe : ${moneyText(floatAmount)} TND.`
    : `Après la recharge, la caisse aura ${moneyText(after)} TND pour un fonds fixe de ${moneyText(floatAmount)} TND (${gap > 0 ? '+' : ''}${moneyText(gap)}).`;
}

export const MOVE_TEXT: Record<AdvanceMove['kind'], string> = { GIVEN: 'Avance donnée', RETURNED: 'Argent rendu', JUSTIFIED: 'Justifié par des tickets' };

export function lateLook(late: boolean, open: number): StatusLook {
  if (open <= 0) return { label: 'Soldée', icon: ICONS.ok, color: 'var(--hy-ok)', soft: 'var(--hy-ok-soft)' };
  return late ? { label: 'En retard', icon: ICONS.late, color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' }
    : { label: 'Ouverte', icon: ICONS.waiting, color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' };
}

export function sinceText(since: string | null, days: number | null): string {
  if (!since) return '—';
  return days === 0 ? `${day(since)} · aujourd'hui` : `${day(since)} · ${days} j`;
}

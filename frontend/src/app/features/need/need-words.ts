import { StatusLook } from '@app/shared/list/grid.component';
import { ICONS } from '@app/shared/ui/icons';
import { PictureName } from '@app/shared/ui/picture.component';
import { Tone } from '@app/shared/ui/status.component';
import { NeedKind, NeedRow, NeedStage, NeedState } from './need.api';

/** The five things a chantier asks for, each with its drawing: it can be chosen without reading. */
export const NEED_KINDS: { value: NeedKind; label: string; picture: PictureName; ask: string }[] = [
  { value: 'MATERIAL', label: 'Matériel', picture: 'layPipe', ask: 'Quel matériel ?' },
  { value: 'MACHINE', label: 'Engin', picture: 'digger', ask: 'Quel engin ?' },
  { value: 'PEOPLE', label: 'Personnes', picture: 'labour', ask: 'Quel métier ?' },
  { value: 'MONEY', label: 'Argent', picture: 'money', ask: 'Pour quoi ?' },
  { value: 'OTHER', label: 'Autre chose', picture: 'site', ask: 'De quoi avez-vous besoin ?' },
];

const STATES: Record<NeedState | NeedStage | 'LATE', { label: string; tone: Tone }> = {
  LATE: { label: 'En retard', tone: 'bad' }, DECIDE: { label: 'À décider', tone: 'wait' }, SERVE: { label: 'Acceptée', tone: 'info' },
  ORDER_VISA: { label: 'Commande à valider', tone: 'wait' }, ORDERED: { label: 'Commandé', tone: 'info' }, DONE: { label: 'Terminée', tone: 'ok' },
  REFUSED: { label: 'Refusée', tone: 'bad' }, CANCELLED: { label: 'Retirée', tone: 'off' },
};
export const NEED_STATES = STATES;
const ICON: Record<Tone, string> = { ok: ICONS.ok, wait: ICONS.waiting, bad: ICONS.late, info: ICONS.approve, off: ICONS.history };
const COLOR: Record<Tone, [string, string]> = {
  ok: ['var(--hy-ok)', 'var(--hy-ok-soft)'], wait: ['var(--hy-wait)', 'var(--hy-wait-soft)'], bad: ['var(--hy-bad)', 'var(--hy-bad-soft)'], info: ['var(--hy-info)', 'var(--hy-info-soft)'],
  off: ['var(--hy-ink-2)', 'var(--hy-ground)'],
};
export function needLook(state: string): StatusLook {
  const s = STATES[state as NeedState | NeedStage] ?? { label: state, tone: 'off' as Tone };
  return { label: s.label, icon: ICON[s.tone], color: COLOR[s.tone][0], soft: COLOR[s.tone][1] };
}

const NUM = new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 3 });
export function count(v: number | null | undefined): string { return v == null ? '' : NUM.format(v); }
/** « 20 u Manchon 63 », « 2 × Soudeur », « Pelle 20 t ». */
export function needTitle(r: Pick<NeedRow, 'quantity' | 'unit' | 'what'>): string {
  return r.quantity == null ? r.what : r.unit ? `${count(r.quantity)} ${r.unit} ${r.what}` : `${count(r.quantity)} × ${r.what}`;
}

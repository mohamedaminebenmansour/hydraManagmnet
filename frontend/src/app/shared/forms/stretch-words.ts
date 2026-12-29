import { decimalText, readDecimal } from './number-text';

/** T360 (docs/modules/place/lignes.md): a place on a line in the words of the site, points and metres after them. Pure. */
export interface StretchPoint { label: string; pk: number }
/** What is sent: the same four facts for the sheet of the day, « Jusqu'où ? » and « Mesurer ». */
export interface StretchBody { lineId: string; step: string; fromPk: number; toPk: number }
export interface StretchLine { id: string; name: string; points: StretchPoint[]; steps: string[]; seen: StretchBody[] }

/** « 0+352 » */
export function pkSay(pk: number): string { const m = Math.round(pk); return `${Math.floor(m / 1000)}+${String(m % 1000).padStart(3, '0')}`; }

/** « P12 », « P12 + 8 m »: people speak in points. */
export function placeSay(points: readonly StretchPoint[], pk: number): string {
  const before = points.filter(p => p.pk <= pk + 0.5).at(-1);
  if (!before) return pkSay(pk);
  const more = Math.round(pk - before.pk);
  return more ? `${before.label} + ${more} m` : before.label;
}

/** « T1 — Pose : de P1 à P2 + 40 m (140 m) » */
export function stretchSay(lines: readonly StretchLine[], s: StretchBody): string {
  const l = lines.find(x => x.id === s.lineId);
  return l ? `${l.name} — ${s.step} : de ${placeSay(l.points, s.fromPk)} à ${placeSay(l.points, s.toPk)} (${decimalText(s.toPk - s.fromPk, 0)} m)` : '';
}

/** A point and the metres after it. null: cannot be read. */
export function pkOf(points: readonly StretchPoint[], label: string, more: string): number | null {
  const p = points.find(x => x.label === label), add = readDecimal(more, 2);
  return !p || add === undefined ? null : Math.min(p.pk + (add ?? 0), points.at(-1)!.pk);
}

/** LI9: the share of a quantity that is not counted yet. Nothing to take out: the quantity as it was said. */
export function newPart(quantity: number | null, metres: number, held: number): number | null {
  return quantity == null || !held || !metres ? quantity : Math.round(quantity * Math.max(0, metres - held) / metres * 100) / 100;
}

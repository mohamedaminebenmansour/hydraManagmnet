import { qty } from '../field/site-day-words';
import { RockCostPage, RockDay, RockDayKind, RockSide } from './rock-cost.api';

export const KINDS: Record<RockDayKind, { title: string; of: string; tip: string }> = {
  ROCK: { title: 'Rocher', of: 'jours de rocher', tip: '' },
  EARTH: { title: 'Terre', of: 'jours de terre', tip: '' },
  MIXED: { title: 'Rocher et terre', of: 'jours de rocher et de terre', tip: 'Les deux le même jour : HYDRA ne partage pas les heures.' },
  UNSAID: { title: 'Terrain pas dit', of: 'jours au terrain pas dit', tip: 'Le chantier n\'a pas dit si c\'était de la terre ou du rocher, sur toute la longueur.' },
  NO_METRES: { title: 'Aucun mètre dit', of: 'jours sans mètre', tip: 'Les engins ont travaillé à la tranchée, mais personne n\'a dit de mètres ce jour-là.' },
};

export type FigureKey = 'days' | 'metres' | 'hours' | 'fuel';
export interface Figure { key: FigureKey; label: string; value: string; more: string }

export const PAS_DIT = 'pas dit';
const days = (n: number) => `${n} jour${n > 1 ? 's' : ''}`, or = (v: number | null, unit: string) => v === null ? PAS_DIT : `${qty(v)} ${unit}`;
/** « dit 3 jours sur 5 »: nothing when it was said every day. */
const on = (said: number, all: number) => said > 0 && said < all ? `dit ${days(said)} sur ${all}` : '';

/** Four figures for one kind of day; each opens its days. */
export function figures(s: RockSide): Figure[] {
  const metres = s.kind !== 'NO_METRES';
  return [
    { key: 'days', label: 'Jours', value: days(s.days), more: '' },
    ...(metres ? [{ key: 'metres', label: 'Mètres', value: `${qty(s.metres)} m`, more: s.perDay === null ? '' : `${qty(s.perDay)} m par jour` } as Figure] : []),
    { key: 'hours', label: 'Heures d\'engins', value: or(s.hours, 'h'), more: join(metres && s.hoursPerMetre !== null ? `${qty(s.hoursPerMetre)} h par mètre` : '', on(s.hoursDays, s.days)) },
    { key: 'fuel', label: 'Gasoil', value: s.fuel === null ? PAS_DIT : `${s.fuelDays < s.days ? 'au moins ' : ''}${qty(s.fuel)} L`, more: join(metres && s.litresPerMetre !== null ? `${qty(s.litresPerMetre)} L par mètre` : '', s.fuel === null ? '' : s.fuelDays === 0 ? 'jamais dit pour tous les engins' : on(s.fuelDays, s.days)) },
  ];
}

function join(...all: string[]): string { return all.filter(Boolean).join(', '); }

/** What one day says for the figure that was opened. */
export function dayValue(d: RockDay, key: FigureKey): string {
  const metres = d.rock + d.earth + d.unsaid;
  return key === 'hours' ? or(d.hours, 'h') : key === 'fuel' ? (d.fuel !== null && d.noFuel ? 'au moins ' : '') + or(d.fuel, 'L') : d.kind === 'NO_METRES' ? PAS_DIT : `${qty(Math.round(metres * 100) / 100)} m`;
}

/** Why something is not said that day. */
export function lacks(d: RockDay): string {
  if (!d.sheet) return 'Pas de fiche du jour.';
  if (d.hours === null) return d.machines.length ? 'Les engins de la fiche faisaient un autre travail.' : 'Aucun engin sur la fiche.';
  return d.noFuel ? `${d.noFuel} engin${d.noFuel > 1 ? 's' : ''} sans gasoil dit.` : '';
}

/** One sentence, only when both were seen on whole days. */
export function beside(p: RockCostPage): string {
  const rock = p.sides.find(s => s.kind === 'ROCK'), earth = p.sides.find(s => s.kind === 'EARTH');
  if (!rock?.days || !earth?.days || rock.perDay === null || earth.perDay === null) return '';
  return `Un jour de rocher avance de ${qty(rock.perDay)} m, un jour de terre de ${qty(earth.perDay)} m.`;
}

export function noDayText(n: NonNullable<RockCostPage['noDay']>): string {
  const all = [n.rock ? `${qty(n.rock)} m de rocher` : '', n.earth ? `${qty(n.earth)} m de terre` : '', n.unsaid ? `${qty(n.unsaid)} m de terrain pas dit` : ''].filter(Boolean);
  return `Ouverts sans jour connu, donc dans aucun chiffre : ${all.join(', ')}.`;
}

/** « décembre 2026 » */
export function monthText(month: string): string { return new Intl.DateTimeFormat('fr-FR', { month: 'long', year: 'numeric', timeZone: 'UTC' }).format(new Date(month + '-15T12:00:00Z')); }

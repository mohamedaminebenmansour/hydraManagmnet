import { IconName } from '@app/shared/ui/icons';
import type { Tone } from '@app/shared/ui/status.component';
import { count, placeSay } from './place-words';
import { EventKind, Hole, LinePoint, Look, MapVoice, Missing, Problem, Special } from './place.api';
import { num, qty } from '../field/site-day-words';

/** The words of the problems, the holes and the difficult places (docs/modules/place/problemes.md, suite.md). Facts and durations, never whose fault. */

const metres = (m: number) => `${qty(Math.round(m))} m`;

/** « 45 min » is too exact for a chantier: under one hour, then hours, then days. */
export function lasts(hours: number): string {
  if (hours < 1) return 'moins d\'une heure';
  if (hours < 48) return `${qty(Math.round(hours))} h`;
  return count(Math.round(hours / 24), 'jour', 'jours');
}

export function stretchSay(points: readonly LinePoint[], from: number, to: number): string { return to - from < 0.5 ? `à ${placeSay(points, from)}` : `de ${placeSay(points, from)} à ${placeSay(points, to)}`; }

export function problemTone(p: Problem): Tone { return !p.open ? 'ok' : p.urgent ? 'bad' : 'wait'; }
export function problemState(p: Problem): string { return p.open ? `Ouvert depuis ${lasts(p.hours)}` : `Réglé en ${lasts(p.hours)}`; }

/** « 12 h perdues », nothing when nobody knows: an empty field is not zero (PB5). */
export function lostSay(p: { lostHours: number | null; cost: number | null }): string {
  return [p.lostHours !== null ? `${qty(p.lostHours)} h perdues` : '', p.cost !== null ? `environ ${qty(p.cost)} TND` : ''].filter(Boolean).join(', ');
}

/** SQ3: said once, for all the steps before. */
export function beforeSay(l: Look): string { return l.before.map(m => `${m.step} ${m.where} (${metres(m.metres)})`).join(' ; '); }
export function coverSay(l: Look): string[] {
  const one = (m: Missing, what: string) => `${what} ${m.where} (${metres(m.metres)})`;
  return [...l.tests.map(m => one(m, `« ${m.step} » pas encore noté`)), ...l.photos.map(m => one(m, `Pas de photo de l'étape « ${m.step} »`))];
}
export function holeSay(points: readonly LinePoint[], h: Hole): string { return `${metres(h.metres)} laissés ${stretchSay(points, h.from, h.to)}`; }

/** VC3: listened, never « agreed ». */
export function heardSay(v: MapVoice): string { return v.heard.length ? `Écouté par ${v.heard.join(', ')}` : 'Personne ne l\'a encore écouté'; }

export function arrivalSay(s: Special): string {
  if (s.pieceId) return s.state === 'THERE' ? s.ready < s.needs.length ? 'Le travail a commencé ici, et tout n\'est pas prêt' : 'Le travail a commencé ici' : s.state === 'SOON' ? 'Le travail peut arriver ici maintenant' : 'Rien n\'a commencé juste dessous';
  if (s.state === 'THERE') return s.ready < s.needs.length ? 'Le travail y est, et tout n\'est pas prêt' : 'Le travail y est arrivé';
  if (s.metres === null) return 'Le travail n\'a pas commencé sur cette ligne';
  return `Le travail est à ${metres(s.metres)}` + (s.days !== null ? `, environ ${s.days < 1 ? 'aujourd\'hui' : 'dans ' + count(s.days, 'jour', 'jours') + ' de travail'} (${metres(s.perDay ?? 0)} par jour)` : '');
}
export function specialTone(s: Special): Tone { return s.ready === s.needs.length ? 'ok' : s.state === 'THERE' ? 'bad' : s.state === 'SOON' ? 'wait' : 'info'; }
export function specialState(s: Special): string { return s.ready === s.needs.length ? 'Prêt' : `${s.ready} prêt${s.ready > 1 ? 's' : ''} sur ${s.needs.length}`; }

export const EVENTS: Record<EventKind, { icon: IconName; say: string }> = {
  SEEN: { icon: 'read', say: 'Dit fait' }, DEDUCED: { icon: 'link', say: 'Déduit de l\'étape d\'après' }, MEASURE: { icon: 'count', say: 'Mesuré' }, PHOTO: { icon: 'photo', say: 'Photo' }, PROBLEM: { icon: 'problem', say: 'Problème' },
  SOLVED: { icon: 'ok', say: 'Réglé' }, SPECIAL: { icon: 'start', say: 'Endroit difficile prévu' }, READY: { icon: 'approve', say: 'Préparé' },
};

/** Text of a number field: null when empty, NaN when it cannot be read. */
export function numberOf(text: string): number | null { return num(text); }

/** « 2026-12-27 » and « 14:30 » in Tunis (UTC+1 all year) as an instant. No hour: noon. */
export function instant(day: string, hour: string): string | null {
  const h = /^(\d{1,2})[:h ]?(\d{2})?$/.exec(hour.trim() || '12:00');
  if (!day || !h || Number(h[1]) > 23 || Number(h[2] ?? 0) > 59) return null;
  return new Date(`${day}T${h[1].padStart(2, '0')}:${h[2] ?? '00'}:00+01:00`).toISOString();
}

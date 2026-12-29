import { placeSay } from '@app/shared/forms/stretch-words';
import { qty } from '../field/site-day-words';
import { LinePoint } from './place.api';

/** T369 (docs/modules/place/lignes.md LI16): earth, rock and sand of a trench, by stretch. Metres only: no volume. The phone cuts the same way (hydra_v0 `core/form/ground.dart`). */
export type GroundKind = 'EARTH' | 'ROCK' | 'SAND';
export type GroundMode = 'EARTH' | 'ROCK' | 'BOTH';
export interface Ground { kind: GroundKind; from: number; to: number }
export interface GroundSaid { earth: number; rock: number; sand: number; pieces: Ground[] }

export const GROUND_MODES: { mode: GroundMode; label: string }[] = [{ mode: 'EARTH', label: 'Terre' }, { mode: 'ROCK', label: 'Rocher' }, { mode: 'BOTH', label: 'Les deux' }];

const cm = (n: number) => Math.round(n * 100) / 100;

/** Five pieces, cut at whole metres: nobody measures, a person presses those in rock. A short stretch has fewer. */
export function fifths(from: number, to: number): { from: number; to: number }[] {
  const n = Math.max(1, Math.min(5, Math.floor(to - from))), cuts = Array.from({ length: n + 1 }, (_, i) => i === 0 ? cm(from) : i === n ? cm(to) : Math.round(from + (to - from) * i / n));
  return cuts.slice(1).map((c, i) => ({ from: cuts[i], to: c }));
}

/** What is sent. « Les deux »: the pieces pressed are rock, the others earth, and the sand is where the rock is. */
export function groundsOf(mode: GroundMode, from: number, to: number, rock: ReadonlySet<number>, sand: boolean): Ground[] {
  if (!(to > from)) return [];
  if (mode !== 'BOTH') return [{ kind: mode, from: cm(from), to: cm(to) }, ...sand ? [{ kind: 'SAND' as const, from: cm(from), to: cm(to) }] : []];
  const pieces = fifths(from, to);
  return [...pieces.map((p, i): Ground => ({ kind: rock.has(i) ? 'ROCK' : 'EARTH', ...p })), ...sand ? pieces.filter((_, i) => rock.has(i)).map((p): Ground => ({ kind: 'SAND', ...p })) : []];
}

/** « Terre 80 m · Rocher 20 m (de P1 + 40 m à P1 + 60 m) · Sable 20 m ». Metres that nobody qualified are said too. */
export function groundSay(g: GroundSaid | null | undefined, seen: number, points: LinePoint[]): string {
  if (!g) return '';
  const m = (n: number) => `${qty(Math.round(n))} m`, rocks = g.pieces.filter(p => p.kind === 'ROCK').slice(0, 3).map(p => `de ${placeSay(points, p.from)} à ${placeSay(points, p.to)}`).join(', ');
  const unsaid = seen - g.earth - g.rock;
  return [g.earth ? `Terre ${m(g.earth)}` : '', g.rock ? `Rocher ${m(g.rock)} (${rocks})` : '', g.sand ? `Sable ${m(g.sand)}` : '', unsaid >= 1 ? `${m(unsaid)} sans terre ni rocher dit` : ''].filter(Boolean).join(' · ');
}

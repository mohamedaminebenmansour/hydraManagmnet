import { dateText } from '@app/shared/forms/date-text';
import type { Tone } from '@app/shared/ui/status.component';
import { qty } from '../field/site-day-words';
import { PlacePage, RockPiece, RockState } from './place.api';

/** T399 (docs/modules/place/rocher.md RC8): four states, never added together: the site says, the office measures, the agent of the client accepts or refuses. The same colour and the same pattern on the map, on the line and in the list. */
export const ROCK_STATES: RockState[] = ['SAID', 'MEASURED', 'ACCEPTED', 'REFUSED'];
export const ROCK: Record<RockState, { label: string; look: 'rock-said' | 'rock-measured' | 'rock-accepted' | 'rock-refused'; tone: Tone }> = {
  SAID: { label: 'Dit', look: 'rock-said', tone: 'off' }, MEASURED: { label: 'Mesuré', look: 'rock-measured', tone: 'wait' },
  ACCEPTED: { label: 'Accepté', look: 'rock-accepted', tone: 'ok' }, REFUSED: { label: 'Refusé', look: 'rock-refused', tone: 'bad' },
};

export interface RockTotal { state: RockState; label: string; look: string; metres: number; pieces: number }
/** Only the states that exist here. */
export function rockTotals(p: Pick<PlacePage, 'rockPieces'>): RockTotal[] {
  return ROCK_STATES.map(state => { const all = (p.rockPieces ?? []).filter(r => r.state === state); return { state, label: ROCK[state].label, look: ROCK[state].look, metres: Math.round(all.reduce((n, r) => n + r.metres, 0) * 100) / 100, pieces: all.length }; }).filter(t => t.pieces);
}

/** Who, one line for each of the three: nothing is said for who did nothing yet. */
export function rockStory(r: RockPiece): string[] {
  return [
    r.saidBy ? `Dit par ${r.saidBy}${r.saidOn ? ', le ' + dateText(r.saidOn) : ''}${r.said !== null && r.state !== 'SAID' ? ` : environ ${qty(r.said)} m` : ''}` : 'Personne ne l\'avait dit au téléphone',
    r.measuredBy ? `Mesuré par ${r.measuredBy}, le ${dateText(r.measuredOn!)}` : '',
    r.agent ? `${r.state === 'REFUSED' ? 'Refusé' : 'Accepté'} par ${r.agent} pour le client, le ${dateText(r.answeredOn!)}` : '',
    r.reason ? `Pourquoi : ${r.reason}` : '',
  ].filter(Boolean);
}

/** The Mondays, this week first. */
export function mondays(today: string, n: number): string[] {
  const d = new Date(today + 'T12:00:00Z'), monday = d.getTime() - ((d.getUTCDay() + 6) % 7) * 86_400_000;
  return Array.from({ length: n }, (_, i) => new Date(monday - i * 7 * 86_400_000).toISOString().slice(0, 10));
}

import { qty, todayInTunis } from '../site-day-words';
import { CrewCell, CrewDay, CrewRow } from './crew.api';

const DAYS = ['dim.', 'lun.', 'mar.', 'mer.', 'jeu.', 'ven.', 'sam.'];
const weekday = (iso: string) => new Date(iso + 'T12:00:00Z').getUTCDay();

export function isSunday(iso: string): boolean { return weekday(iso) === 0; }
/** « L », « M »: the head of a narrow column. */
export function dayLetter(iso: string): string { return DAYS[weekday(iso)][0].toUpperCase(); }
export function dayNumber(iso: string): string { return String(Number(iso.slice(8))); }
/** « mar. 3 » */
export function dayShort(iso: string): string { return `${DAYS[weekday(iso)]} ${dayNumber(iso)}`; }

export function people(n: number): string { return `${qty(n)} personne${n > 1 ? 's' : ''}`; }

/** What a cell shows, and what it says to who hovers or listens. */
export function cellText(c: CrewCell | undefined): string { return !c ? '' : c.people ? qty(c.people) : '0'; }
export function cellSay(row: CrewRow, d: CrewDay, c: CrewCell | undefined): string {
  if (!c) return `${dayShort(d.day)} : personne`;
  return `${dayShort(d.day)}, ${row.name} : ${people(c.people)}, ${qty(c.hours)} h` + (c.idle ? `, ${qty(c.idle)} sans travail` : '');
}

/** On a phone the month is a list of days: those already passed, the newest first. A Sunday without work is not said. */
export function phoneDays(days: readonly CrewDay[], today = todayInTunis()): CrewDay[] {
  return days.filter(d => d.day <= today && (d.sheets > 0 || d.missing || d.day === today)).reverse();
}

/** « 4 poseurs, 2 maçons »: who was there one day. */
export function daySay(rows: readonly CrewRow[], day: string): string {
  return rows.flatMap(r => { const c = r.cells.find(x => x.day === day); return c?.people ? [`${qty(c.people)} ${r.name.toLowerCase()}${r.team ? ` (${r.team})` : ''}`] : []; }).join(', ');
}

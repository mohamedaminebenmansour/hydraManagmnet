import { Idle } from '../site-day.api';
import { DraftRow, idleText, num, qty, todayInTunis } from '../site-day-words';
import { CrewCell, CrewDay, CrewMark, CrewPersonRow, CrewRow, CrewWeek, CrewWorker, CrewYesterdaySite, OtherTeam } from './crew.api';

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

// ---- T216: the names on a sheet ----

export interface DraftWorker { name: string; trade: string; mark: CrewMark; hours: string; idle?: Idle | ''; more?: boolean }
export const ERASED = 'Nom effacé';
const USUAL: Record<CrewMark, string> = { PRESENT: '8', HALF: '4', ABSENT: '' };
export const MARKS: { value: CrewMark; label: string }[] = [{ value: 'PRESENT', label: 'Présent' }, { value: 'HALF', label: 'Demi-journée' }, { value: 'ABSENT', label: 'Absent' }];

export function draftWorkers(all: readonly CrewWorker[]): DraftWorker[] {
  return all.filter(w => w.name !== ERASED).map(w => ({ name: w.name, trade: w.trade, mark: w.mark, hours: w.mark === 'ABSENT' ? '' : qty(w.hours), ...(w.idleReason ? { idle: w.idleReason } : {}) }));
}
/** One touch: the mark, with its usual hours. */
export function marked(w: DraftWorker, mark: CrewMark): DraftWorker { return { ...w, mark, hours: USUAL[mark], idle: '' }; }
/** PT-4b: there, and nobody worked. Who is absent stays absent. */
export function rained(w: DraftWorker): DraftWorker { return w.mark === 'ABSENT' ? w : { ...w, mark: 'PRESENT', hours: '0', idle: 'RAIN' }; }

/** « 4 présents, 1 demi-journée, 1 absent » */
export function crewSay(all: readonly DraftWorker[]): string {
  const n = (m: CrewMark) => all.filter(w => w.mark === m).length, s = (k: number) => k > 1 ? 's' : '';
  const here = n('PRESENT'), half = n('HALF'), gone = n('ABSENT');
  const none = all.filter(w => w.mark !== 'ABSENT' && num(w.hours) === 0).length;
  return [`${here} présent${s(here)}${none ? ` (${none} sans travail)` : ''}`, half ? `${half} demi-journée${s(half)}` : '', gone ? `${gone} absent${s(gone)}` : ''].filter(Boolean).join(', ');
}

/** The first thing wrong, in one sentence; '' when all is well. */
export function workersProblem(all: readonly DraftWorker[]): string {
  const seen = new Set<string>();
  for (const w of all) {
    const key = w.name.trim().toLowerCase(), h = num(w.hours);
    if (seen.has(key)) return `« ${w.name} » est deux fois sur la fiche. Ajoutez un surnom, ou retirez une ligne.`;
    seen.add(key);
    if (w.mark !== 'ABSENT' && (h == null || Number.isNaN(h) || h < 0 || h > 24)) return `« ${w.name} » : indiquez ses heures (24 au plus).`;
    if (w.mark !== 'ABSENT' && h === 0 && !w.idle) return `« ${w.name} » était là et n'a pas travaillé : choisissez pourquoi.`;
  }
  return '';
}

export function workersBody(all: readonly DraftWorker[], article: string): { name: string; trade: string; mark: string; hours: number | null; articleId: string | null; idleReason: Idle | null }[] {
  return all.map(w => ({ name: w.name, trade: w.trade, mark: w.mark, hours: w.mark === 'ABSENT' ? null : num(w.hours), articleId: article || null, idleReason: w.mark !== 'ABSENT' && w.idle ? w.idle : null }));
}

/** Somebody gets a name: one less in the number typed for the same trade, so nobody is counted twice. */
export function oneLess(rows: readonly DraftRow[], trade: string): DraftRow[] {
  const i = rows.findIndex(r => r.name.trim().toLowerCase() === trade.trim().toLowerCase() && !r.team && !r.idle);
  if (i < 0) return [...rows];
  const left = (num(rows[i].quantity) || 0) - 1;
  return left > 0 ? rows.map((r, x) => x === i ? { ...r, quantity: qty(left) } : r) : rows.filter((_, x) => x !== i);
}

/** « Ali, Sami (4 h). Absent : Adel. » */
export function crewNames(all: readonly CrewWorker[]): string {
  const here = all.filter(w => w.mark !== 'ABSENT').map(w => w.hours === 8 ? w.name : `${w.name} (${qty(w.hours)} h${w.idleReason ? ', ' + idleText(w.idleReason).toLowerCase() : ''})`), gone = all.filter(w => w.mark === 'ABSENT').map(w => w.name);
  return [here.join(', '), gone.length ? `Absent${gone.length > 1 ? 's' : ''} : ${gone.join(', ')}` : ''].filter(Boolean).join('. ');
}

// ---- T217, T218: the month of each person, the week that somebody checked ----

export function markText(p: CrewPersonRow, day: string): string {
  const m = p.marks.find(x => x.day === day);
  return !m ? '' : m.came ? '0' : m.days === 0 ? 'A' : m.days === 0.5 ? '½' : qty(m.days);
}
export function markSay(p: CrewPersonRow, day: string): string {
  const m = p.marks.find(x => x.day === day);
  return `${dayShort(day)}, ${p.name} : ` + (!m ? 'pas sur la fiche' : m.came ? 'là, sans travail' : m.days === 0 ? 'absent' : `${qty(m.hours)} h`);
}
/** « 18 journées, 2 demi-journées, 1 absence, 152 h » */
export function personSay(p: CrewPersonRow): string {
  const s = (n: number) => n > 1 ? 's' : '';
  return [`${qty(p.days)} journée${s(p.days)}`, p.halves ? `dont ${p.halves} demi-journée${s(p.halves)}` : '', p.absences ? `${p.absences} absence${s(p.absences)}` : '', p.came ? `${p.came} jour${s(p.came)} là sans travail` : '', `${qty(p.hours)} h`].filter(Boolean).join(', ');
}
export function weekSay(w: CrewWeek): string {
  const s = (n: number) => n > 1 ? 's' : '', by = w.checkedAt ? `par ${w.checkedBy}, le ${w.checkedAt.slice(8, 10)}/${w.checkedAt.slice(5, 7)}` : '';
  return [`${w.sheets} jour${s(w.sheets)} écrit${s(w.sheets)}`, w.missing ? `${w.missing} sans fiche` : '', by && `vérifiée ${by}`, w.changed.length ? `changé depuis : ${w.changed.map(dayShort).join(', ')}` : ''].filter(Boolean).join(', ');
}

// ---- T219: the last working day, on « Accueil » ----

/** On Monday the last working day is Saturday, and it is named. */
/** T353: « ST-A : 6 personnes, 48 h, 1 engin »; planned and not written is a fact to check, never « absent ». */
export function otherTeamSay(t: OtherTeam): string {
  if (t.unseen) return `${t.name} : prévu, personne vu`;
  return `${t.name} : ` + ([t.people ? `${people(t.people)}, ${qty(t.hours)} h` : '', t.machines ? `${qty(t.machines)} engin${t.machines > 1 ? 's' : ''}` : ''].filter(Boolean).join(', ') || 'sur la fiche, sans heures');
}
/** Ours alone. « Nous » is said only when somebody else is written too. */
export function oursSay(s: { people: number; hours: number; teams?: OtherTeam[] }): string {
  const said = s.people ? `${people(s.people)}, ${qty(s.hours)} h` : 'personne';
  return s.teams?.length ? `Nous : ${said}` : s.people ? said : 'Personne';
}
export function yesterdayTitle(day: string, today = todayInTunis()): string {
  const before = new Date(Date.parse(today + 'T12:00:00Z') - 86_400_000).toISOString().slice(0, 10);
  return (day === before ? 'Hier' : 'Samedi') + ' sur vos chantiers';
}
export interface YesterdayLine { id: string; title: string; detail: string; late: string; link: string; params?: Record<string, string> }
export function yesterdayLine(s: CrewYesterdaySite, day: string, writes: boolean): YesterdayLine {
  if (!s.written) return { id: s.projectId, title: s.name, detail: writes ? 'Ouvrir pour l\'écrire' : '', late: 'Pas de fiche', link: writes ? '/fiches' : '/pointage', params: writes ? { nouveau: '1', jour: day, chantier: s.projectId } : { chantier: s.projectId } };
  const work = s.quantity == null ? '' : `${qty(s.quantity)} ${s.uom ?? ''} : ${s.article}`.replace('  ', ' ') + (s.others ? `, et ${s.others} autre${s.others > 1 ? 's' : ''}` : '');
  return { id: s.projectId, title: s.name, detail: [oursSay(s), ...(s.teams ?? []).map(otherTeamSay), work].filter(Boolean).join('. '), late: '', link: `/fiches/${s.projectId}/${day}` };
}

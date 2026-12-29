import { dateText } from '@app/shared/forms/date-text';
import { pkSay, placeSay } from '@app/shared/forms/stretch-words';
import { IconName } from '@app/shared/ui/icons';
import type { Tone } from '@app/shared/ui/status.component';
import { otherTeamSay, oursSay } from '../field/crew/crew-words';
import { num, qty } from '../field/site-day-words';
import { AlertKind, Evening, EveningAlert, EveningSite, EveningWait, EveningWork, LinePoint, LineStep, Piece, PieceStep, Spot, Structure, WorkLine } from './place.api';

/** The words of « Ce soir » and « Avancement ». « Environ » is always said for what was only seen: nobody may take it for a measure. */

export { pkSay, placeSay };

const days = (n: number) => n <= 1 ? `${n} jour` : `${n} jours`;
export const count = (n: number, one: string, many: string) => `${qty(n)} ${n > 1 ? many : one}`;
const metres = (m: number) => `${qty(Math.round(m))} m`;

// ---- « Ce soir » ----

export function newsSay(s: EveningSite, today: string): string {
  if (s.news) return '';
  if (!s.lastNews) return 'Aucune nouvelle pour l\'instant';
  const last = new Intl.DateTimeFormat('fr-CA', { timeZone: 'Africa/Tunis' }).format(new Date(s.lastNews)), n = Math.round((Date.parse(today) - Date.parse(last)) / 86_400_000);
  return n <= 0 ? 'Aucune nouvelle ce jour-là' : n === 1 ? 'Aucune nouvelle. La dernière : hier' : `Aucune nouvelle depuis ${days(n)}`;
}

/** T374: « Fin de journée », said on the phone of the chantier. */
export function closedSay(s: EveningSite): string {
  return s.closed ? `Journée fermée par ${s.closed.by} à ${new Date(s.closed.at).toLocaleTimeString('fr-FR', { timeZone: 'Africa/Tunis', hour: '2-digit', minute: '2-digit' })}` : '';
}

export function workSay(w: EveningWork): string {
  return w.quantity == null ? w.what : `${w.what} : ${w.exact ? '' : 'environ '}${qty(w.quantity)} ${w.unit ?? ''}`.trim();
}

export function peopleSay(s: EveningSite): string { return !s.sheet ? '' : s.teams?.length ? oursSay(s) : `${count(s.people, 'personne', 'personnes')}, ${qty(s.hours)} h`; }

const ALERTS: Record<AlertKind, { icon: IconName; link: string; say: (a: EveningAlert) => string }> = {
  PROBLEM: { icon: 'problem', link: '/tickets', say: a => a.days ? `signalé il y a ${days(a.days)}` : 'signalé aujourd\'hui' },
  MACHINE: { icon: 'work', link: '/engins', say: a => a.days ? `en panne depuis ${days(a.days)}` : 'en panne depuis aujourd\'hui' },
  STOP: { icon: 'stop', link: '/arrets', say: a => a.days ? `arrêt depuis ${days(a.days)}` : 'arrêt depuis aujourd\'hui' },
  STOCK: { icon: 'stock', link: '/stock/stocks', say: a => !a.days ? 'il reste moins d\'un jour' : `il reste environ ${days(a.days)}` },
  DELIVERY: { icon: 'delivery', link: '/stock/commandes', say: a => a.days ? `livraison en retard de ${days(a.days)}` : 'livraison attendue' },
  HOLE: { icon: 'line', link: '/avancement', say: a => a.days ? `depuis ${days(a.days)}` : 'depuis aujourd\'hui' },
  SPECIAL: { icon: 'start', link: '/avancement', say: a => a.late ? 'le travail y est' : a.days == null ? 'le travail approche' : a.days ? `le travail arrive dans environ ${days(a.days)}` : 'le travail arrive aujourd\'hui' },
  ROCK: { icon: 'line', link: '/avancement', say: a => a.days ? `depuis ${days(a.days)}` : 'depuis aujourd\'hui' },
  REQUEST: { icon: 'todo', link: '/besoins', say: a => a.days ? `attend depuis ${days(a.days)}` : 'attend' },
};
export interface AlertLine { icon: IconName; title: string; say: string; link: string; bad: boolean }
export function alertLine(a: EveningAlert): AlertLine {
  const k = ALERTS[a.kind];
  return { icon: k.icon, title: a.what, say: k.say(a), link: a.kind === 'PROBLEM' ? '/tickets/' + a.id : a.kind === 'MACHINE' ? '/engins/' + a.id : k.link, bad: a.late || a.kind === 'PROBLEM' };
}

/** Facts and days, the same for both sides: never who is wrong. */
export function waitSay(w: EveningWait): string {
  const asked = `demandé le ${dateText(w.asked)}`;
  return w.turn === 'DECIDE' ? `${asked}, sans réponse depuis ${days(w.days)}` : `${asked}, accepté${w.answered ? ' le ' + dateText(w.answered) : ''}, pas encore livré (${days(w.days)})`;
}

/** The text a person pastes in WhatsApp. Nothing leaves HYDRA alone. */
export function siteText(s: EveningSite, today: string): string {
  const out = [`*${s.name}*`], say = newsSay(s, today), people = peopleSay(s);
  if (say) out.push(say + '.');
  if (s.closed) out.push(closedSay(s) + '.');
  if (people) out.push(`Présents : ${people}`);
  s.teams?.forEach(t => out.push(otherTeamSay(t)));
  s.works.forEach(w => out.push('• ' + workSay(w)));
  if (s.deliveries.length) out.push(`Reçu : ${s.deliveries.join(', ')}`);
  s.alerts.map(alertLine).forEach(a => out.push(`! ${a.title}, ${a.say}`));
  s.waiting.forEach(w => out.push(`? ${w.who} attend : ${w.what}, ${waitSay(w)}`));
  return out.join('\n');
}
export function eveningText(e: Evening): string { return [`Chantiers, ${dateText(e.day)}`, ...e.sites.map(s => siteText(s, e.day))].join('\n\n'); }

export function eveningSay(e: Evening): string {
  const alerts = e.sites.filter(s => s.alerts.length || s.waiting.length).length;
  const parts = [e.silent ? `${count(e.silent, 'chantier', 'chantiers')} sur ${e.total} sans nouvelle` : e.total ? 'Tous les chantiers ont donné des nouvelles' : ''];
  if (alerts) parts.push(`${count(alerts, 'chantier', 'chantiers')} à regarder`);
  return parts.filter(Boolean).join(', ');
}

// ---- Lines ----

export function stepSay(s: LineStep, l: WorkLine): string {
  const all = l.to - l.from, seen = s.seen ? `environ ${metres(s.seen)} sur ${metres(all)}` : 'pas commencé';
  const more = [s.today ? `dont ${metres(s.today)} aujourd'hui` : '', s.accepted ? `${metres(s.accepted)} mesurés et acceptés` : '', s.pending ? `${metres(s.pending)} mesurés, à vérifier` : ''].filter(Boolean);
  return [seen, ...more].join(' · ');
}

/** Where a part is on the strip, in percent of the line. */
export function span(l: Pick<WorkLine, 'from' | 'to'>, from: number, to: number): { left: number; width: number } {
  const all = Math.max(l.to - l.from, 0.01), left = Math.max(0, (from - l.from) / all * 100);
  return { left, width: Math.max(0.6, Math.min(100, (to - l.from) / all * 100) - left) };
}

/** Points written under the strip: never more than fit, the first and the last always. */
export function ticks(l: WorkLine, room: number): { label: string; left: number }[] {
  const every = Math.max(1, Math.ceil(l.points.length / room)), last = l.points.length - 1;
  return l.points.filter((_, i) => i === last || i % every === 0 && last - i >= every / 2).map(p => ({ label: p.label, left: span(l, p.pk, p.pk).left }));
}

// ---- Pieces ----

export const STEPS: { code: PieceStep; label: string; act: string }[] = [
  { code: 'STEEL', label: 'Ferraillage', act: 'Ferraillage fini' }, { code: 'FORM', label: 'Coffrage', act: 'Coffrage fini' }, { code: 'POUR', label: 'Béton', act: 'Béton coulé' }, { code: 'DONE', label: 'Fini', act: 'Morceau fini' },
];
export const doneStep = (p: Piece, s: PieceStep) => p.steps.find(x => x.step === s);
/** The furthest step finished, or null. */
export function reached(p: Piece): PieceStep | null { return [...STEPS].reverse().find(s => doneStep(p, s.code))?.code ?? null; }
/** The first step not finished after the furthest one; a step jumped stays reachable from the panel. */
export function nextStep(p: Piece): PieceStep | null { const r = reached(p); return STEPS[r ? STEPS.findIndex(s => s.code === r) + 1 : 0]?.code ?? null; }

export function sizeSay(p: { steelKg: number | null; formM2: number | null; concreteM3: number | null }): string {
  return [p.steelKg ? `${qty(Math.round(p.steelKg))} kg d'acier` : '', p.formM2 ? `${qty(p.formM2)} m² de coffrage` : '', p.concreteM3 ? `${qty(p.concreteM3)} m³ de béton` : ''].filter(Boolean).join(', ');
}

/** From the plan, for the pieces finished: a help to read, not a quantity to pay. */
export function structureSay(s: Structure): string {
  const sum = (step: PieceStep, of: 'steelKg' | 'formM2' | 'concreteM3') => [s.pieces.filter(p => doneStep(p, step)), s.pieces].map(l => l.reduce((n, p) => n + (p[of] ?? 0), 0));
  const [steel, allSteel] = sum('STEEL', 'steelKg'), [m3, all] = sum('POUR', 'concreteM3'), poured = s.pieces.filter(p => doneStep(p, 'POUR')).length;
  return [`${poured} sur ${count(s.pieces.length, 'morceau coulé', 'morceaux coulés')}`, all ? `${qty(Math.round(m3 * 10) / 10)} m³ de béton sur ${qty(Math.round(all * 10) / 10)}` : '',
    allSteel ? `${qty(Math.round(steel))} kg d'acier posés sur ${qty(Math.round(allSteel))}` : ''].filter(Boolean).join(' · ');
}

export interface RingPart { piece: Piece; path: string; x: number; y: number }
/** A round reservoir seen from above: the slab in the middle, then one ring for each lift. */
export function ring(s: Structure): RingPart[] {
  const walls = s.pieces.filter(p => p.kind === 'WALL'), levels = [...new Set(walls.map(p => p.level))].sort((a, b) => a - b), base = s.pieces.find(p => p.kind === 'BASE');
  const thick = levels.length ? 42 / levels.length : 0, out: RingPart[] = [];
  if (base) out.push({ piece: base, path: 'M100 52a48 48 0 1 0 0.01 0Z', x: 100, y: 100 });
  levels.forEach((level, k) => {
    const row = walls.filter(p => p.level === level), r1 = 52 + k * thick, r2 = r1 + thick - 1.5;
    row.forEach((piece, i) => {
      const a = (i / row.length) * 2 * Math.PI - Math.PI / 2, b = ((i + 1) / row.length) * 2 * Math.PI - Math.PI / 2 - (row.length > 1 ? 0.03 : 0.001), big = b - a > Math.PI ? 1 : 0, mid = (a + b) / 2, r = (r1 + r2) / 2;
      const at = (radius: number, angle: number) => `${(100 + radius * Math.cos(angle)).toFixed(2)} ${(100 + radius * Math.sin(angle)).toFixed(2)}`;
      out.push({ piece, path: `M${at(r2, a)}A${r2} ${r2} 0 ${big} 1 ${at(r2, b)}L${at(r1, b)}A${r1} ${r1} 0 ${big} 0 ${at(r1, a)}Z`, x: 100 + r * Math.cos(mid), y: 100 + r * Math.sin(mid) });
    });
  });
  return out;
}

// ---- Map ----

/** « 36.80, 10.18 », « 36,80 ; 10,18 », as copied from any map. */
export function readSpot(text: string): Spot | null {
  const parts = /[;\t]/.test(text) ? text.split(/[;\t]/) : /,\s/.test(text) ? text.split(/,\s+/) : text.includes('.') ? text.split(/[,\s]+/) : text.trim().split(/\s+/);
  const n = parts.map(p => p.trim()).filter(Boolean).map(p => Number(p.replace(',', '.')));
  return n.length === 2 && n.every(Number.isFinite) && Math.abs(n[0]) <= 90 && Math.abs(n[1]) <= 180 ? { lat: n[0], lng: n[1] } : null;
}

/** How old is what we see: a photo of last month does not say where the work is. */
export function freshness(at: string, now = Date.now()): 'new' | 'week' | 'old' { const d = (now - Date.parse(at)) / 86_400_000; return d < 2 ? 'new' : d < 8 ? 'week' : 'old'; }

export function ticketTone(m: { open: boolean; type: string }): Tone { return !m.open ? 'ok' : m.type === 'PROBLEME' || m.type === 'RESERVE' ? 'bad' : 'info'; }

export { num, qty };

/** T253: the place chosen is not further than the start. Said twice is the usual case, and no fault of the person. */
export function nothingNew(startChosen: boolean): string {
  return startChosen ? 'La fin est avant le début : changez « depuis ».' : "Rien de nouveau : cette étape est déjà notée jusqu'ici.";
}

/** T361: the points as they are pasted: what is known comes back in the box, so that saving again loses nothing. With levels, the titles say which column is which. */
export function pointsText(points: readonly LinePoint[]): string {
  const cells = (p: LinePoint) => [p.label, p.pk, p.lat ?? '', p.lng ?? ''];
  if (!points.some(levelled)) return points.map(p => cells(p).join('\t').trimEnd()).join('\n');
  return ['Point\tDistance\tLatitude\tLongitude\tTN\tFil d\'eau\tProfondeur\tDiamètre', ...points.map(p => [...cells(p), p.ground ?? '', p.pipe ?? '', p.depth ?? '', p.diameter ?? ''].join('\t'))].join('\n');
}
const levelled = (p: LinePoint) => [p.ground, p.pipe, p.depth, p.diameter].some(v => v != null);

/** « Niveaux de 3 points sur 4 : profondeur de 1,30 à 1,75 m. » Empty: the plan gave none. */
export function levelsSay(points: readonly LinePoint[]): string {
  const known = points.filter(levelled);
  if (!known.length) return '';
  const deep = known.map(p => p.depth ?? (p.ground != null && p.pipe != null ? p.ground - p.pipe : null)).filter((d): d is number => d !== null);
  const say = (d: number) => d.toLocaleString('fr-FR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });
  return `Niveaux de ${known.length === points.length ? 'tous les points' : `${known.length} points sur ${points.length}`}${deep.length ? ` : profondeur de ${say(Math.min(...deep))} à ${say(Math.max(...deep))} m` : ''}.`;
}

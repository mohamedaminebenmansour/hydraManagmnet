import { Tone } from '@app/shared/ui/status.component';
import { IconName } from '@app/shared/ui/icons';
import { dateText } from '@app/shared/forms/date-text';
import { qty } from '../site-day-words';
import { WeekBlock, WeekPage, WeekResult, WeekTask } from './week.api';

export const DAYS = ['lundi', 'mardi', 'mercredi', 'jeudi', 'vendredi', 'samedi', 'dimanche'];
/** Monday to Saturday: what a new work proposes. */
export const USUAL_DAYS = 63;
export const RESULTS: Record<WeekResult, { label: string; tone: Tone }> = { DONE: { label: 'Fait', tone: 'ok' }, PART: { label: 'En partie', tone: 'wait' }, NOT: { label: 'Pas fait', tone: 'bad' } };
const BLOCKS: Record<WeekBlock['kind'], { icon: IconName; label: string; link: string }> = {
  MACHINE: { icon: 'work', label: 'Engin en panne', link: '/engins/' }, STOP: { icon: 'stop', label: 'Arrêt en cours', link: '/arrets' },
  REQUEST: { icon: 'todo', label: 'Demande sans réponse', link: '/besoins' }, DELIVERY: { icon: 'delivery', label: 'Livraison attendue', link: '/stock/commandes/' },
};

export function hasDay(days: number, i: number): boolean { return (days & (1 << i)) !== 0; }
export function daysSay(days: number): string {
  if (days === 127) return 'toute la semaine';
  const on = DAYS.filter((_, i) => hasDay(days, i));
  return days === USUAL_DAYS ? 'lundi à samedi' : on.join(', ');
}

/** The Monday of a day, and n weeks later. Dates are texts: no time zone can move them. */
export function mondayOf(iso: string, weeks = 0): string {
  const d = new Date(iso + 'T12:00:00Z');
  d.setUTCDate(d.getUTCDate() - ((d.getUTCDay() + 6) % 7) + 7 * weeks);
  return d.toISOString().slice(0, 10);
}
export function weekName(week: string, today: string): string {
  const now = mondayOf(today);
  return week === now ? 'Cette semaine' : week === mondayOf(today, 1) ? 'Semaine prochaine' : week === mondayOf(today, -1) ? 'Semaine dernière' : 'Semaine du ' + dateText(week);
}

export interface Group { who: string; tasks: WeekTask[] }
/** By team or subcontractor; the work that nobody has is said last. */
export function byWho(tasks: readonly WeekTask[]): Group[] {
  const all = new Map<string, WeekTask[]>();
  for (const t of tasks) all.set(t.who ?? '', [...(all.get(t.who ?? '') ?? []), t]);
  return [...all].sort(([a], [b]) => Number(!a) - Number(!b) || a.localeCompare(b, 'fr')).map(([who, list]) => ({ who: who || 'Personne n\'est choisi', tasks: list }));
}

export function quantitySay(t: WeekTask): string {
  const u = t.uom ? ' ' + t.uom : '';
  if (t.quantity == null) return t.written ? `${qty(t.written)}${u} dans les saisies` : '';
  return t.written ? `${qty(t.written)} sur ${qty(t.quantity)}${u}` : `${qty(t.quantity)}${u} prévu${t.quantity > 1 ? 's' : ''}`;
}

export interface BlockLine { id: string; icon: IconName; title: string; detail: string; late: string; link: string }
export function blockLine(b: WeekBlock): BlockLine {
  const k = BLOCKS[b.kind], when = !b.since ? '' : b.kind === 'REQUEST' ? 'pour le ' + dateText(b.since) : b.kind === 'DELIVERY' ? 'prévue le ' + dateText(b.since) : 'depuis le ' + dateText(b.since);
  return { id: b.kind + b.id, icon: k.icon, title: b.what, detail: [k.label, when].filter(Boolean).join(', '), late: b.late && (b.kind === 'REQUEST' || b.kind === 'DELIVERY') ? 'En retard' : '',
    link: k.link.endsWith('/') ? k.link + b.id : k.link };
}

/** « 5 travaux, 3 faits, 1 à répondre ». */
export function weekSay(tasks: readonly WeekTask[]): string {
  const done = tasks.filter(t => t.result === 'DONE').length, open = tasks.filter(t => !t.result).length, block = tasks.filter(t => !t.result && t.missing).length;
  const parts = [`${tasks.length} ${tasks.length > 1 ? 'travaux' : 'travail'}`];
  if (done) parts.push(`${done} fait${done > 1 ? 's' : ''}`);
  if (open && open < tasks.length) parts.push(`${open} sans réponse`);
  if (block) parts.push(`${block} à débloquer`);
  return parts.join(', ');
}

/** Nothing before a first answer. Promises kept, never a mark for a person. */
export function keptSay(p: Pick<WeekPage, 'kept' | 'causes'>): string {
  const n = p.kept.reduce((s, k) => s + k.promised, 0), done = p.kept.reduce((s, k) => s + k.kept, 0);
  if (!n) return '';
  const many = p.kept.length > 1 ? `Sur ${p.kept.length} semaines` : 'Sur une semaine';
  return `${many} : ${done} travaux faits sur ${n} promis (${Math.round(100 * done / n)} %).`;
}

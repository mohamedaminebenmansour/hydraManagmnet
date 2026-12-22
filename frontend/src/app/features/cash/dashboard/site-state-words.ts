import type { IconName } from '@app/shared/ui/icons';
import { ProblemCode, SiteProblem, SiteProgress } from './dashboard.api';
import { day, flowLink } from './dashboard-words';

/** T72: words of the progress and of the problems of a chantier. Pure; tested in site-state.spec.ts against the routes. */
export interface ProblemLine { code: ProblemCode; icon: IconName; title: string; detail: string; late: string; link?: string; params?: Record<string, string> }

/** One bar. percent null: nothing to draw, `note` says what is missing. */
export interface ProgressBar { label: string; value: string; percent: number | null; note: string }

const LOOKED: Record<ProblemCode, string> = { DELAY: 'date de fin', MONEY: 'argent', OVER: 'quantités', TICKETS: 'signalements', ENTRIES: 'saisies de terrain' };

const many = (n: number, one: string, more: string) => (n === 1 ? `1 ${one}` : `${n} ${more}`);

/** entries: this person may open « Saisies de terrain ». Without it the line is said, not linked. */
export function problemLine(p: SiteProblem, siteId: string, today: string, entries: boolean): ProblemLine {
  const names = p.names.join(' · ') + (p.count > p.names.length ? ' …' : '');
  const terrain = (params: Record<string, string>) => (entries ? { link: '/terrain', params: { projectId: siteId, ...params } } : {});
  switch (p.code) {
    case 'DELAY': return { code: p.code, icon: 'month', title: `Fin prévue dépassée de ${many(p.count, 'jour', 'jours')}`, detail: `Elle était prévue le ${day(p.since!)}`, late: '' };
    case 'MONEY': return { code: p.code, icon: 'money', title: 'Payé plus qu\'encaissé', detail: 'Le chantier vit de l\'argent de la société', late: '',
      ...flowLink(null, today, undefined, siteId) };
    case 'OVER': return { code: p.code, icon: 'work', title: many(p.count, 'article au-delà de la quantité du marché', 'articles au-delà de la quantité du marché'), detail: names, late: '',
      ...terrain({ kind: 'WORK', status: 'ACCEPTED' }) };
    case 'TICKETS': return { code: p.code, icon: 'problem', title: many(p.count, 'signalement ouvert', 'signalements ouverts'), detail: names, late: p.late ? `${p.late} en retard` : '',
      link: '/tickets', params: { projectId: siteId } };
    case 'ENTRIES': return { code: p.code, icon: 'photo', title: many(p.count, 'saisie de terrain à vérifier', 'saisies de terrain à vérifier'),
      detail: p.since ? `La plus ancienne : ${day(p.since)}` : '', late: '', ...terrain({ status: 'PENDING' }) };
  }
}

/** « Vérifié : argent, signalements » — never « no problem » about something nobody looked at (PC2). */
export function lookedText(looked: ProblemCode[]): string {
  return 'Vérifié : ' + looked.map(c => LOOKED[c]).join(', ');
}

/** The time first, then the works: read one above the other, they say if the chantier is late. */
export function progressBars(p: SiteProgress): ProgressBar[] {
  const out: ProgressBar[] = [];
  const dates = p.start && p.end ? `Du ${day(p.start)} au ${day(p.end)}` : p.end ? `Fin prévue le ${day(p.end)}` : '';
  out.push({ label: 'Temps écoulé', value: p.timePercent == null ? '—' : `${p.timePercent} %`, percent: p.timePercent, note: dates || 'Dates de début et de fin à remplir' });
  if (p.worksPercent != null) out.push({ label: 'Travaux décomptés', value: `${p.worksPercent} %`, percent: p.worksPercent, note: `Du marché HT, au ${day(p.worksAsOf!)}` });
  if (p.articles != null) {
    out.push({ label: 'Articles commencés', value: `${p.started} sur ${p.articles}`, percent: Math.round(((p.started ?? 0) * 100) / p.articles),
      note: p.lastWork ? `Dernier travail accepté : ${day(p.lastWork)}` : 'Aucun travail accepté' });
  }
  return out;
}

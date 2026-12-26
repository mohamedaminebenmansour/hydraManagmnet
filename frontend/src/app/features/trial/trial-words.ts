import { Tone } from '@app/shared/ui/status.component';
import { Measure, MeasureCode, TroubleKind } from './trial.api';

export const MEASURES: Record<MeasureCode, { title: string; none: string; watch: string }> = {
  DAYS: { title: 'Jours de travail avec au moins une saisie', none: 'Aucun jour de travail entre ces deux dates.', watch: "Demandez pourquoi, sur place, avant d'ajouter quoi que ce soit." },
  HEARD: { title: 'Messages écoutés à temps', none: 'Aucun message du chantier.', watch: "Le souci est au bureau, pas au chantier : voir « Qui écoute ? »." },
  ANSWERED: { title: 'Demandes répondues avant la fin du jour ouvré suivant', none: 'Aucune demande du chantier.', watch: "Le souci est au bureau, pas au chantier." },
  DECIDED: { title: 'Saisies lues par le bureau avant la fin du jour ouvré suivant', none: 'Aucune saisie à lire.', watch: "Le souci est au bureau, pas au chantier." },
  REFUSED: { title: 'Saisies refusées', none: 'Aucune saisie décidée.', watch: "La page n'est pas assez claire : voyez la raison qui revient." },
  TROUBLE: { title: 'Soucis ouverts, dans toute la société', none: '', watch: 'Lisez-les, le plus grave en premier.' },
};

export const TONE: Record<Measure['state'], [Tone, string]> = { OK: ['ok', 'Bien'], WATCH: ['wait', 'À regarder'], NONE: ['off', 'Rien à mesurer'] };

/** « 7 sur 10 », or one number when there is nothing to divide. */
export function figure(m: Measure): string { return m.code === 'TROUBLE' ? String(m.done) : m.total ? `${m.done} sur ${m.total}` : '—'; }

export function limit(m: Measure): string {
  if (m.code === 'TROUBLE') return 'Limite : 0';
  const parts = m.limit % 10 ? `${m.limit} sur 100` : `${m.limit / 10} sur 10`;
  return m.atMost ? `Limite : ${parts} au plus` : `Limite : ${parts} au moins`;
}

export const KINDS: { value: TroubleKind; label: string; tone: Tone }[] = [
  { value: 'STOPS', label: 'Arrête le travail', tone: 'bad' }, { value: 'WRONG', label: 'Montant faux', tone: 'bad' }, { value: 'SLOW', label: 'Lent', tone: 'wait' },
  { value: 'UNCLEAR', label: 'Pas clair', tone: 'wait' }, { value: 'IDEA', label: 'Idée', tone: 'info' },
];

/** TR7: the address without its numbers and its filters. The server does it again: what leaves is what is shown. */
export function plainAddress(url: string): string {
  return '/' + url.split(/[?#]/)[0].split('/').filter(Boolean).map(p => (/^[a-z-]{1,40}$/.test(p) ? p : '…')).join('/');
}

/** The version of the pages is the name of their first file. */
export function frontVersion(doc: Document): string | null {
  const src = Array.from(doc.querySelectorAll('script[src]')).map(s => s.getAttribute('src') ?? '').find(s => /main[-.]/.test(s));
  return src ? src.replace(/^.*\//, '').replace(/\.js$/, '').slice(0, 40) : null;
}

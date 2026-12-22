import { PERM } from '@app/core/permissions';
import { StatusLook } from '@app/shared/list/grid.component';
import { ICONS, IconName } from '@app/shared/ui/icons';
import { moneyText } from '@app/shared/ui/money.component';
import { Account, AlertCode, MoneyAlert } from './state.api';

/** The words, the icon and the action of each money alert (T29, AL5). Pure; tested against the routes in state.spec.ts. */
export interface Action { label: string; link?: string; params?: Record<string, string> }
type Can = (perm: string) => boolean;

interface Kind {
  icon: IconName;
  /** In a table, in a setting. */
  short: string;
  title: (a: MoneyAlert) => string;
  /** What the setting means. */
  rule: string;
  unit?: 'jours' | 'TND';
  action: (a: MoneyAlert, can: Can) => Action;
}

const many = (n: number, one: string, more: string) => n === 1 ? `1 ${one}` : `${n} ${more}`;
const lines = (a: MoneyAlert, more: Record<string, string> = {}): Record<string, string> =>
  ({ view: 'LINES', period: a.upTo ? 'DATES' : 'ALL', ...(a.upTo ? { to: a.upTo } : {}), potId: a.subject, ...more });

export const ALERTS: Record<AlertCode, Kind> = {
  GAP: { icon: 'bank', short: 'Écart de banque', title: () => 'Écart avec la banque sans explication',
    rule: 'Le relevé et HYDRA ne donnent pas le même solde, même après les opérations non vues et les lignes à expliquer.',
    action: () => ({ label: "Voir l'écart" }) },
  NEGATIVE: { icon: 'money', short: 'Caisse négative', title: () => 'Caisse en dessous de zéro',
    rule: 'Une caisse ne peut pas être négative : une entrée est oubliée, ou une dépense est en double.',
    action: a => ({ label: "Chercher l'erreur", link: '/tresorerie/ou-va-argent', params: lines(a) }) },
  LOW: { icon: 'money', short: 'Sous le minimum', title: () => 'Solde sous le minimum',
    rule: "Le solde descend sous le minimum du compte. Sans minimum, pas d'alerte.",
    action: a => ({ label: 'Ouvrir le compte', link: '/tresorerie/caisses/' + a.subject }) },
  FORECAST_LOW: { icon: 'forecast', short: 'Prévision sous le minimum', title: () => 'Prévision sous le minimum',
    rule: "Sur les 13 prochaines semaines, l'argent prévu descend sous la somme des minimums des comptes. Sans minimum, pas d'alerte.",
    action: () => ({ label: 'Voir la prévision', link: '/tresorerie/prevision' }) },
  STATEMENT: { icon: 'document', short: 'Relevé à importer', title: a => a.since ? 'Relevé de banque trop ancien' : 'Aucun relevé de banque importé',
    rule: 'Le dernier relevé importé est plus ancien que ce nombre de jours.', unit: 'jours',
    action: a => ({ label: 'Importer un relevé', link: '/tresorerie/caisses/' + a.subject }) },
  UNSEEN: { icon: 'bank', short: 'Non vu en banque', title: a => many(a.operations, 'opération non vue en banque', 'opérations non vues en banque'),
    rule: 'Payé dans HYDRA, absent du relevé après ce nombre de jours ouvrés (sans samedi ni dimanche).', unit: 'jours',
    action: (a, can) => can(PERM.BANK_RECONCILE) ? { label: 'Voir les opérations', link: '/tresorerie/non-vues', params: { potId: a.subject, ...(a.upTo ? { to: a.upTo } : {}) } }
      : { label: 'Voir les opérations', link: '/tresorerie/ou-va-argent', params: lines(a) } },
  NOT_COUNTED: { icon: 'count', short: 'Caisse à compter', title: a => a.since ? 'Caisse à compter' : 'Caisse jamais comptée',
    rule: 'Pas de comptage depuis ce nombre de jours. Le rythme choisi sur une caisse passe avant.', unit: 'jours',
    action: a => ({ label: 'Compter la caisse', link: '/tresorerie/caisses/' + a.subject, params: { compter: '1' } }) },
  NO_PAPER: { icon: 'photo', short: 'Sans pièce', title: a => many(a.operations, 'opération sans pièce', 'opérations sans pièce'),
    rule: 'Espèces sans reçu, bon signé ni photo après ce nombre de jours.', unit: 'jours',
    action: a => ({ label: 'Voir les opérations', link: '/tresorerie/ou-va-argent', params: lines(a, { todo: 'paper' }) }) },
  ADVANCE: { icon: 'person', short: 'Avance non rendue', title: () => 'Avance non rendue',
    rule: "Une avance n'est ni rendue ni justifiée après ce nombre de jours.", unit: 'jours',
    action: a => ({ label: 'Ouvrir le tiers', link: '/tresorerie/parties/' + a.subject }) },
  SUB_ADVANCE: { icon: 'work', short: 'Avance sous-traitant', title: () => 'Avance d\'un sous-traitant au-dessus du plafond',
    rule: "Un sous-traitant est payé en avance sur ses travaux, plus que le plafond écrit dans son contrat.",
    action: a => ({ label: 'Voir son compte', link: '/sous-traitants/' + a.subject }) },
  SITE_CASH: { icon: 'site', short: "Chantier : payé plus qu'encaissé", title: () => "Chantier : payé plus qu'encaissé",
    rule: "Un chantier a payé plus qu'il n'a encaissé, au-delà de ce montant : il vit de l'argent de la société.", unit: 'TND',
    action: a => ({ label: 'Voir le chantier', link: '/projects/' + a.subject + '/tableau' }) },
  TAX_DUE: { icon: 'taxes', short: 'Déclaration à préparer', title: () => 'Déclaration ou cotisation bientôt due',
    rule: "Une date du calendrier fiscal de la société arrive dans ce nombre de jours. Seulement quand la société a enregistré son calendrier.", unit: 'jours',
    action: () => ({ label: 'Voir les échéances', link: '/tresorerie/prevision', params: { source: 'TAX' } }) },
  CASH_LIMIT: { icon: 'pay', short: 'Limite en espèces', title: () => 'Limite en espèces',
    rule: 'Le formulaire avertit, avant de payer, quand les espèces sur une même facture atteignent ce montant.', unit: 'TND', action: () => ({ label: '' }) },
};

export const day = (iso: string) => new Date(iso + 'T00:00:00').toLocaleDateString('fr-FR');

/** « il y a 12 jours » */
export function ago(iso: string, today = new Date()): string {
  const midnight = new Date(today.getFullYear(), today.getMonth(), today.getDate());
  const days = Math.round((midnight.getTime() - new Date(iso + 'T00:00:00').getTime()) / 86_400_000);
  return days <= 0 ? "aujourd'hui" : days === 1 ? 'hier' : `il y a ${days} jours`;
}

/** Under the title: which account, since when. */
export function detail(a: MoneyAlert): string {
  if (!a.since) return a.name;
  const on = day(a.since);
  const since: Partial<Record<AlertCode, string>> = {
    GAP: `au relevé du ${on}`, STATEMENT: `dernier relevé le ${on}`, NOT_COUNTED: `dernier comptage le ${on}`, ADVANCE: `donnée le ${on}`, SUB_ADVANCE: `dernier paiement le ${on}`,
    FORECAST_LOW: `semaine du ${on}`, TAX_DUE: `le ${on}`,
  };
  return `${a.name} · ${since[a.code] ?? `depuis le ${on}`}`;
}

/** An amount as words: a bare minus sign says nothing to most people. */
export function amountText(code: AlertCode, amount: number | null): string {
  if (amount == null) return '';
  const value = moneyText(code === 'NEGATIVE' ? amount : Math.abs(amount)) + ' TND';
  return code === 'LOW' || code === 'FORECAST_LOW' ? 'Il manque ' + value : code === 'SITE_CASH' ? 'Payé en plus : ' + value : code === 'SUB_ADVANCE' ? 'Au-dessus du plafond : ' + value : value;
}

/** The state of one account for the table: its most serious alert and how many others, or « En ordre ». */
export function accountState(a: Account, alerts: MoneyAlert[]): { state: string; tone: 'ok' | 'wait' | 'bad' } {
  if (a.countFirst) return { state: "wait|Comptez d'abord", tone: 'wait' };
  const own = alerts.filter(x => x.subject === a.id && !x.snoozed);
  if (!own.length) return { state: 'ok|En ordre', tone: 'ok' };
  const tone = own[0].red ? 'bad' : 'wait';
  return { state: `${tone}|${ALERTS[own[0].code].short}${own.length > 1 ? ` + ${own.length - 1}` : ''}`, tone };
}

const LOOK = { ok: ICONS.ok, wait: ICONS.waiting, bad: ICONS.late };

/** « tone|words » → colour, icon and word of the shared table. */
export function stateLook(state: string): StatusLook {
  const [tone, label] = state.split('|') as [keyof typeof LOOK, string];
  return { label, icon: LOOK[tone], color: `var(--hy-${tone})`, soft: `var(--hy-${tone}-soft)` };
}

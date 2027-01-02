import { actionLink, actionQuery } from '@app/core/services/my-actions.service';
import { StatusLook } from '@app/shared/list/grid.component';
import { ICONS } from '@app/shared/ui/icons';
import { moneyText } from '@app/shared/ui/money.component';
import { Decision, DashSite } from './dashboard.api';

/** T30 (docs/modules/cash/tableaux-de-bord.md): words and links of the dashboards. Pure; tested in dashboard.spec.ts against the routes. */
export type Target = { link: string; params?: Record<string, string> };

const MONTHS = ['janvier', 'février', 'mars', 'avril', 'mai', 'juin', 'juillet', 'août', 'septembre', 'octobre', 'novembre', 'décembre'];

const parts = (iso: string) => iso.split('-').map(Number) as [number, number, number];

/** « 2026-12 » → « décembre 2026 » */
export function monthName(ym: string): string {
  const [y, m] = parts(ym + '-01');
  return `${MONTHS[m - 1]} ${y}`;
}

/** « du 1er au 20 novembre » (TB3: the same days of the month before). */
export function daysText(from: string, to: string): string {
  const [, m, a] = parts(from), [, , b] = parts(to);
  return `du ${a === 1 ? '1er' : a} au ${b} ${MONTHS[m - 1]}`;
}

/** Under a figure of this month: what the same days of last month gave, and the difference, said with words. */
export function compareText(now: number | null, before: number | null, from: string, to: string): string {
  if (now == null || before == null) return '';
  const diff = now - before;
  const change = Math.abs(diff) < 0.0005 ? 'pareil' : (diff > 0 ? '+' : '−') + moneyText(Math.abs(diff));
  return `${daysText(from, to)} : ${moneyText(before)} (${change})`;
}

export function day(iso: string | null): string {
  if (!iso) return '';
  const [y, m, d] = parts(iso.slice(0, 10));
  return `${String(d).padStart(2, '0')}/${String(m).padStart(2, '0')}/${y}`;
}

/** « Où va l'argent » on the same dates, the same chantier, the same branch: the « Dépenses » or « Entrées réelles » node gives the same total. */
export function flowLink(from: string | null, to: string, branch?: 'IN' | 'OUT', projectId?: string): Target {
  return { link: '/tresorerie/ou-va-argent', params: {
    view: 'PROJECT', period: 'DATES', ...(from ? { from } : {}), to, ...(branch ? { branch } : {}), ...(projectId ? { projectId } : {}) } };
}

/** T57: the payments of the month without a document nor a reason, as a list. */
export function sourceLink(from: string, to: string): Target {
  return { link: '/tresorerie/ou-va-argent', params: { view: 'LINES', period: 'DATES', from, to, todo: 'source' } };
}

/** A decision opens like its line in « Mes actions ». */
export function decisionLink(d: Decision): Target {
  const a = { subjectType: d.type, stepInstanceId: d.stepInstanceId ?? '', instanceId: d.instanceId ?? '', subjectId: d.subjectId ?? '' };
  return { link: actionLink(a).join('/'), params: actionQuery(a) };
}

const KINDS: Record<string, string> = {
  CASH_MOVEMENT: 'Paiement à valider', PURCHASE_ORDER: 'Commande à valider', BANK_APPROVAL: 'Ligne de banque à valider',
  MONEY_CHECK: 'Argent à valider', MONEY_REQUEST: 'Argent demandé', PARTY_RIB: 'RIB à valider', PAY_ACCOUNT: 'Compte de virement à vérifier', CASH_GAP: 'Écart de caisse à décider',
};

export function decisionTitle(d: Decision): string {
  return d.label ? `${KINDS[d.type] ?? 'À décider'} : ${d.label}` : KINDS[d.type] ?? 'À décider';
}

/** An instant (« 2026-12-20T23:45:00Z ») as the day it is in Tunisia, like the PDF. */
export function dayOfInstant(iso: string): string {
  return new Date(iso).toLocaleDateString('fr-FR', { timeZone: 'Africa/Tunis' });
}

export function decisionDetail(d: Decision): string {
  return [d.project, d.amount != null ? moneyText(d.amount) + ' TND' : null, d.since ? 'depuis le ' + dayOfInstant(d.since) : null].filter(Boolean).join(' · ');
}

/** The state of a chantier line: A12 or not (TB8). « tone|words » like the other grids. */
export function siteState(s: DashSite): string {
  if (s.alert && !s.snoozed) return "wait|Payé plus qu'encaissé";
  if (s.alert) return 'wait|Reportée';
  return s.balance < 0 ? 'info|Vit de la société' : 'ok|Vit de son argent';
}

const LOOK = { ok: ICONS.ok, wait: ICONS.waiting, info: ICONS.info, bad: ICONS.late };

export function siteLook(state: string): StatusLook {
  const [tone, label] = state.split('|') as [keyof typeof LOOK, string];
  return { label, icon: LOOK[tone], color: `var(--hy-${tone})`, soft: `var(--hy-${tone}-soft)` };
}

/** The statement date under « Argent disponible ». */
export function statementText(bank: string | null, last: string | null, today: string): string {
  if (!bank) return 'Aucun compte en banque';
  if (!last) return `${bank} : aucun relevé, solde non prouvé`;
  const days = Math.round((Date.parse(today) - Date.parse(last)) / 86_400_000);
  return `Relevé le plus ancien : ${bank}, ${days <= 0 ? "aujourd'hui" : days === 1 ? 'hier' : `il y a ${days} jours`}`;
}

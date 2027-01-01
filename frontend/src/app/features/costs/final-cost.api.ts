import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { StatusLook } from '@app/shared/list/grid.component';

/** T413 (docs/modules/cost/cout-a-la-fin.md): the cost of a chantier at its end, in four parts. Every figure is the server's. */
export interface CostPaper { kind: 'ORDER' | 'CONTRACT' | 'EXTRA'; id: string; reference: string; who: string | null; day: string; worth: number | null; amount: number | null; why: 'NO_PRICE' | 'NOT_SIGNED' | null }
export interface CostMonth {
  month: string; spent: number; ordered: number; left: number; extra: number; total: number; works: number | null; margin: number | null; ruleCost: number | null;
  note: string | null; why: string | null; by: string; on: string;
}
export interface FinalCostPage {
  projectId: string; projectName: string; today: string; marketId: string | null; opened: string | null; spent: number; ordered: number; left: number | null; extra: number; total: number; works: number | null;
  margin: number | null; percent: number | null; said: CostMonth | null; toSayAgain: boolean; since: number; rule: { amount: number; percent: number; works: number; cost: number; done: number } | null;
  orders: CostPaper[]; extras: CostPaper[]; months: CostMonth[]; whyFrom: number | null; canSay: boolean;
}

/** What a paper is, in the column « Quoi »; the address it opens. */
export const PAPER_LOOK: Record<CostPaper['kind'], StatusLook> = {
  ORDER: { label: 'Commande', icon: 'pi-shopping-cart', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)' },
  CONTRACT: { label: 'Contrat signé', icon: 'pi-users', color: 'var(--hy-brand)', soft: 'var(--hy-brand-soft)' },
  EXTRA: { label: 'Travail en plus', icon: 'pi-plus-circle', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
};

export function paperLink(p: CostPaper): { link: string[]; params?: Record<string, string> } {
  if (p.kind === 'ORDER') return { link: ['/stock/commandes', p.id] };
  return p.kind === 'CONTRACT' ? { link: ['/sous-traitants', p.id] } : { link: ['/travaux-en-plus'], params: { travail: p.id } };
}

/** « 2 commandes sans prix et 1 contrat pas signé ne sont pas comptés. » Empty when every paper counts. */
export function notCounted(papers: readonly CostPaper[]): string {
  const many = (n: number, one: string, more: string) => n ? [n === 1 ? `1 ${one}` : `${n} ${more}`] : [];
  const of = (kind: CostPaper['kind'], why: CostPaper['why']) => papers.filter(p => p.kind === kind && p.why === why).length;
  const words = [...many(of('ORDER', 'NO_PRICE'), 'commande a un prix qui manque', 'commandes ont un prix qui manque'), ...many(of('CONTRACT', 'NOT_SIGNED'), 'contrat n\'est pas signé', 'contrats ne sont pas signés'),
    ...many(of('EXTRA', 'NO_PRICE'), 'travail en plus n\'a pas de prix', 'travaux en plus n\'ont pas de prix')];
  return words.length ? `Pas compté ici : ${words.join(', ')}.` : '';
}

@Injectable({ providedIn: 'root' })
export class FinalCostApi {
  private readonly http = inject(HttpClient);

  page(project: string): Observable<FinalCostPage> { return this.http.get<FinalCostPage>(`/api/projects/${project}/final-cost`); }
  say(project: string, word: { amount: number; note: string | null; why: string | null }): Observable<FinalCostPage> { return this.http.post<FinalCostPage>(`/api/projects/${project}/final-cost/word`, word); }
  export(project: string): Observable<Blob> { return this.http.get(`/api/projects/${project}/final-cost/export`, { responseType: 'blob' }); }
}

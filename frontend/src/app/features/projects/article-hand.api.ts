import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** T91 (docs/modules/project/articles-a-la-main.md): mirrors tn.hydra.project.article.ArticleHand*. */
export interface ArticleSection { path: string[]; articles: number; nextNo: string | null }
export interface ArticleMark {
  lineId: string; articleId: string; provisional: boolean; stoppedOn: string | null; stopReason: string | null;
  uses: { used: boolean; billed: number; laid: number; expenses: number; contracts: number };
}
/** The money HT of the version, without the provisional prices. before: the active version when this one is a draft. The amounts are null for who does not see the prices of the client. */
export interface MarketChange {
  amount: number | null; before: number | null; initial: number | null; percent: number | null; limit: number | null; over: boolean; provisional: number;
  provisionalAmount: number | null; added: number; removed: number; changed: number;
}
/** draftLabel: the draft that will receive a change asked on the active version; null when HYDRA will prepare one. */
export interface HandPage { versionId: string; status: string; draftId: string | null; draftLabel: string | null; sections: ArticleSection[]; marks: ArticleMark[]; change: MarketChange }
export interface TypedArticle { articleNo: string | null; designation: string; unit: string | null; quantity: number | null; unitPrice: number | null }
export interface PastedArticle extends TypedArticle { problem: string | null }
export type AddReason = 'FORGOTTEN' | 'AMENDMENT' | 'NEW_PRICE';
export interface AddArticles { versionId: string | null; section: string[]; lines: TypedArticle[]; reason: AddReason; provisional: boolean }
/** The version that received the change; prepared: HYDRA has just made this draft. */
export interface HandResult { versionId: string; label: string; prepared: boolean; lineIds: string[] }

@Injectable({ providedIn: 'root' })
export class ArticleHandApi {
  private readonly http = inject(HttpClient);

  page(project: string, version: string): Observable<HandPage> { return this.http.get<HandPage>(`${base(project)}/versions/${version}/hand`); }
  read(project: string, text: string): Observable<PastedArticle[]> { return this.http.post<PastedArticle[]>(`${base(project)}/hand/read`, { text }); }
  add(project: string, body: AddArticles): Observable<HandResult> { return this.http.post<HandResult>(`${base(project)}/hand/add`, body); }
  remove(project: string, versionId: string, lineId: string): Observable<HandResult> { return this.http.post<HandResult>(`${base(project)}/hand/remove`, { versionId, lineId }); }
  price(project: string, body: { versionId: string; lineId: string; unitPrice: number; provisional: boolean }): Observable<HandResult> {
    return this.http.post<HandResult>(`${base(project)}/hand/price`, body);
  }
  stop(project: string, article: string, reason: string): Observable<void> { return this.http.post<void>(`${base(project)}/articles/${article}/stop`, { reason }); }
  resume(project: string, article: string): Observable<void> { return this.http.post<void>(`${base(project)}/articles/${article}/resume`, {}); }
  limit(project: string, percent: number | null): Observable<void> { return this.http.put<void>(`${base(project)}/limit`, { percent }); }
}

function base(project: string): string { return `/api/projects/${project}/bordereau`; }

export function qtyText(n: number): string { return new Intl.NumberFormat('fr-FR', { maximumFractionDigits: 4 }).format(n); }

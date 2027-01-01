import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T401 (docs/modules/line/prix-du-rocher.md): what each contract of a chantier says about the rock. Never an amount: the price is the one of the article. */
export type RockWay = 'FULL' | 'SUPPLEMENT';
export interface RockArticle { id: string; label: string; unit: 'M' | 'M3' | null }
export interface RockBook {
  id: string; client: boolean; name: string; said: { article: RockArticle; dig: RockArticle | null; way: RockWay } | null;
  /** Some of this rock is on an issued paper: the price stays. */
  used: boolean; canChange: boolean; choices: RockArticle[];
  /** What is missing or waits, in words. */
  notes: string[];
}
/** Metres of the chantier, each in one state. */
export interface RockPricePage { said: number; measured: number; accepted: number; refused: number; books: RockBook[] }
/** articleId null: this contract says nothing. */
export interface RockPriceWrite { projectId: string; book: string; articleId: string | null; digArticleId: string | null; way: RockWay | null }

@Injectable({ providedIn: 'root' })
export class RockPriceApi {
  private readonly http = inject(HttpClient);
  page(projectId: string): Observable<RockPricePage> { return this.http.get<RockPricePage>('/api/rock-prices', { params: { projectId } }); }
  write(body: RockPriceWrite): Observable<RockPricePage> { return this.http.put<RockPricePage>('/api/rock-prices', body); }
}

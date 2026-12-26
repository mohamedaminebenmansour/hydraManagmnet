import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T209: the lists « En stock » and « Mouvements », filtered and paged by the server. */
export type StockLevel = 'OK' | 'LOW' | 'NEGATIVE';
export interface StockRow {
  itemId: string; item: string; code: string | null; unit: string; locationId: string; location: string; central: boolean; projectName: string | null; quantity: number; level: StockLevel;
}
/** articles, places: how many different ones in all the lines found. */
export interface StockPage { items: StockRow[]; total: number; page: number; size: number; articles: number; places: number }
export type MoveKind = 'IN' | 'OUT' | 'TRANSFER' | 'ADJUST' | 'DIRECT_USE';
/** cancelled: taken back since by an opposite move. delivery: written by a reception. */
export interface MoveRow {
  id: string; day: string | null; kind: MoveKind; item: string; quantity: number; unit: string; fromPlace: string | null; toPlace: string | null; projectId: string | null; projectName: string | null;
  author: string | null; note: string | null; papers: number; delivery: boolean; cancelled: boolean;
}
export interface MoveList { items: MoveRow[]; total: number; page: number; size: number }
/** T222: articles = different articles in this store now. */
export interface PlaceRow { id: string; name: string; code: string | null; central: boolean; projectName: string | null; active: boolean; articles: number }
export interface PlaceList { items: PlaceRow[]; total: number; page: number; size: number }
type Params = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class StockListApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/stock/lists';

  stock(params: Params): Observable<StockPage> { return this.http.get<StockPage>(`${this.base}/stock`, { params }); }
  moves(params: Params): Observable<MoveList> { return this.http.get<MoveList>(`${this.base}/moves`, { params }); }
  places(params: Params): Observable<PlaceList> { return this.http.get<PlaceList>(`${this.base}/places`, { params }); }
  excel(list: 'stock' | 'moves' | 'places', params: Params): Observable<Blob> { return this.http.get(`${this.base}/${list}/export`, { params, responseType: 'blob' }); }
}

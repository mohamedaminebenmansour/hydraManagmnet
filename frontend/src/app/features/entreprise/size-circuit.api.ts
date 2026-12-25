import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

export type SizeCode = 'PETITE' | 'MOYENNE' | 'STRUCTUREE';
export type WayCode = 'HYBRID' | 'MANUAL';
/** upTo null: decides without limit. Only the last level has none. */
export interface Level { role: string; upTo: number | null }
export interface SizeModel { code: SizeCode; label: string; help: string; freeUpTo: number; levels: Level[]; /** Who decides of « J'ai besoin de… » (T164). */ requests: Level[] }
export interface SizePage { size: SizeCode | null; way: WayCode | null; freeUpTo: number | null; levels: Level[]; requests: Level[]; models: SizeModel[]; roles: { code: string; label: string }[]; own: string[] }
export interface SizeChoice { size: SizeCode | null; way?: WayCode; freeUpTo?: number | null; levels?: Level[]; requests?: Level[] }
export interface SizeEffect { orders: number; direct: number; owner: number; empty: { roleLabel: string; sites: number }[] }

/** state: WAITS (says yes and it goes on), DECIDES (it ends here), PASSED (nobody, or the person who asks), NOT_ASKED. */
export interface TryStop { role: string; label: string; upTo: number | null; people: string[]; state: 'WAITS' | 'DECIDES' | 'PASSED' | 'NOT_ASKED'; why: string | null }
export interface TryAnswer { direct: boolean; stops: TryStop[] }
export interface TryAsk { circuit: SizeChoice; projectId: string; askerId: string | null; amount: number; doubt: boolean }

/** T163: « Qui décide d'une commande ». The server knows the sizes and plays the invented request with the engine itself; the screen only shows it. */
@Injectable({ providedIn: 'root' })
export class SizeCircuitApi {
  private readonly http = inject(HttpClient);
  private readonly url = '/api/size-circuit';

  page(): Observable<SizePage> { return this.http.get<SizePage>(this.url); }
  effect(choice: SizeChoice): Observable<SizeEffect> { return this.http.post<SizeEffect>(`${this.url}/effect`, choice); }
  choose(choice: SizeChoice): Observable<SizePage> { return this.http.put<SizePage>(this.url, choice); }
  people(projectId: string): Observable<{ id: string; name: string }[]> { return this.http.get<{ id: string; name: string }[]>(`${this.url}/people`, { params: { projectId } }); }
  play(ask: TryAsk): Observable<TryAnswer> { return this.http.post<TryAnswer>(`${this.url}/try`, ask); }
}

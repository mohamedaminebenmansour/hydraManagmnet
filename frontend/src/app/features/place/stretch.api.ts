import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import type { ControlPoint } from '@app/core/services/control.service';

/** T379, /api/places/stretches (docs/modules/line/verifier.md): a stretch said by the site and all its articles. Quantities, never an amount. */
export type Measure = 'TRENCH' | 'PIPE' | 'SAND' | 'FILL';
export interface WaitingStretch { entryId: string; lineId: string; line: string; step: string; where: string; metres: number; article: string | null; quantity: number | null; uom: string | null; at: string; who: string; photo: string | null; mine: boolean; correction: boolean }
/** counts: false when it was cancelled or corrected since. */
export interface CountedArticle { entryId: string; label: string; said: number | null; planned: number | null; quantity: number; unit: string | null; counts: boolean }
export interface DoneStretch { entryId: string; line: string; step: string; where: string; metres: number; said: number; by: string; at: string; team: string | null; articles: CountedArticle[]; reason: string | null }
export interface StretchPage { waiting: WaitingStretch[]; done: DoneStretch[]; mayCheck: boolean }

export interface AskLine { articleId: string; measure: Measure; quantity: number | null }
/** lines null: the articles of the last time. quantity null: the one proposed. */
export interface StretchAsk { fromPk?: number; toPk?: number; team?: string | null; lines?: AskLine[] | null; reason?: string | null }
/** said: by the site; planned: from the plan; held: metres already counted for this article. full: nothing new is left. outside: not in the contract of the team chosen. */
export interface StretchRow { articleId: string; label: string; unit: string | null; measure: Measure; said: number | null; planned: number | null; formula: string | null; quantity: number | null; held: number | null; heldBy: string | null; full: boolean; outside: boolean }
export interface Stretch {
  entryId: string; projectId: string; lineId: string; line: string; step: string; where: string; points: { label: string; pk: number }[]; saidFrom: number; saidTo: number; fromPk: number; toPk: number; metres: number; at: string; who: string; note: string | null; photos: string[];
  rows: StretchRow[]; rock: { metres: number; volume: number | null; where: string[] } | null; missing: string[]; team: string | null; teamAgain: boolean; teamAsked: boolean; teams: { id: string; name: string }[];
  articles: { id: string; label: string; unit: string | null }[]; kinds: { key: Measure; label: string }[]; controls: ControlPoint[]; next: string | null;
}

/** T436: a stretch without a difference, and why another one stays apart. */
export interface StretchPart { articleId: string; label: string; unit: string | null; measure: Measure; said: number | null; planned: number | null; quantity: number }
export interface SimpleStretch { entryId: string; line: string; step: string; where: string; metres: number; at: string; who: string; photos: string[]; team: string | null; teamName: string | null; parts: StretchPart[] }
export interface ApartStretch { entryId: string; why: string }
export interface StretchGroup { simple: SimpleStretch[]; apart: ApartStretch[] }

@Injectable({ providedIn: 'root' })
export class StretchApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/places/stretches';
  page(projectId: string): Observable<StretchPage> { return this.http.get<StretchPage>(this.base, { params: { projectId } }); }
  group(projectId: string): Observable<StretchGroup> { return this.http.get<StretchGroup>(`${this.base}/group`, { params: { projectId } }); }
  /** What was on the screen goes with the press: the server refuses a figure that changed since. */
  acceptGroup(all: SimpleStretch[]): Observable<{ accepted: number; apart: ApartStretch[] }> {
    return this.http.post<{ accepted: number; apart: ApartStretch[] }>(`${this.base}/group`, { seen: all.map(s => ({ entryId: s.entryId, team: s.team, lines: s.parts.map(p => ({ articleId: p.articleId, measure: p.measure, quantity: p.quantity })) })) });
  }
  look(entry: string, ask: StretchAsk): Observable<Stretch> { return this.http.post<Stretch>(`${this.base}/${entry}/look`, ask); }
  accept(entry: string, ask: StretchAsk): Observable<{ next: string | null }> { return this.http.post<{ next: string | null }>(`${this.base}/${entry}/accept`, ask); }
  cancel(entry: string, reason: string): Observable<void> { return this.http.post<void>(`${this.base}/${entry}/cancel`, { reason }); }
}

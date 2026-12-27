import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** « Ce soir » and « Avancement », /api/places (docs/modules/place/README.md). Metres, pieces and days; never an amount. */
export interface Choice { id: string; name: string }
export interface Spot { lat: number; lng: number }
export interface LinePoint { label: string; pk: number; lat: number | null; lng: number | null }
export type PartState = 'SEEN' | 'PENDING' | 'ACCEPTED';
export interface Part { id: string; state: PartState; from: number; to: number; day: string; who: string; photo: string | null; mine: boolean }
export interface LineStep { label: string; seen: number; today: number; pending: number; accepted: number; next: number; parts: Part[] }
export interface WorkLine { id: string; name: string; from: number; to: number; points: LinePoint[]; steps: LineStep[]; started: boolean; version: number }

export type PieceStep = 'STEEL' | 'FORM' | 'POUR' | 'DONE';
export type PieceKind = 'BASE' | 'WALL' | 'ROOF' | 'OTHER';
export type Shape = 'ROUND' | 'SQUARE' | 'FREE';
export interface StepDone { id: string; step: PieceStep; day: string; who: string; photo: string | null; why: string | null; mine: boolean }
export interface PieceSize { label: string; kind: PieceKind; level: number; steelKg: number | null; formM2: number | null; concreteM3: number | null }
export interface Piece extends PieceSize { id: string; steps: StepDone[]; below: string[] }
export interface Structure { id: string; ouvrageId: string; name: string; shape: Shape; version: number; pieces: Piece[] }

export interface MapPhoto extends Spot { entryId: string; url: string; title: string; who: string; at: string; accuracy: number | null }
export interface MapMessage extends Spot { ticketId: string; title: string; type: string; status: string; open: boolean; forWhom: string | null; at: string }
export interface MapSetting { background: boolean; stockDays: number; canSwitch: boolean }
export interface PlacePage {
  sites: Choice[]; projectId: string | null; position: Spot | null; proposed: Spot | null; photos: MapPhoto[]; unplaced: number; spots: MapMessage[] | null; readers: Choice[] | null; lines: WorkLine[]; steps: string[];
  structures: Structure[]; free: Choice[]; setting: MapSetting; mayPlan: boolean; maySay: boolean; mayMessage: boolean;
}
export interface PointsRead { points: LinePoint[]; problems: string[]; calculated: boolean }
export interface Near { entryId: string | null; at: string; photo: string | null; note: string | null; pk: number; away: number; accuracy: number | null; words: string }
export interface Seen { id: string; step: string; fromPk: number | null; toPk: number; day?: string; entryId: string | null; lat: number | null; lng: number | null; accuracyM: number | null }
export interface Measure { id: string; step: string; fromPk: number; toPk: number; articleId: string; quantity: number; note: string | null }
export interface ModelAsk { shape: Shape; length: number | null; width: number | null; height: number | null; wall: number | null; slab: number | null; roof: number | null; walls: number | null; lifts: number | null; steel: number | null }

export type AlertKind = 'PROBLEM' | 'MACHINE' | 'STOP' | 'STOCK' | 'DELIVERY' | 'REQUEST';
export interface EveningAlert { kind: AlertKind; id: string; what: string; days: number | null; late: boolean }
export interface EveningWork { what: string; quantity: number | null; unit: string | null; exact: boolean }
export interface EveningWait { id: string; who: string; what: string; asked: string; answered: string | null; needed: string | null; turn: 'DECIDE' | 'SERVE'; days: number }
export interface EveningSite {
  projectId: string; name: string; news: boolean; lastNews: string | null; sheet: boolean; people: number; hours: number; works: EveningWork[]; photos: number; deliveries: string[]; voices: number | null;
  alerts: EveningAlert[]; more: number; waiting: EveningWait[];
}
export interface Evening { day: string; today: boolean; total: number; silent: number; sites: EveningSite[] }

@Injectable({ providedIn: 'root' })
export class PlaceApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/places';

  evening(day?: string): Observable<Evening> { return this.http.get<Evening>(`${this.base}/evening`, { params: day ? { day } : {} }); }
  page(projectId: string): Observable<PlacePage> { return this.http.get<PlacePage>(this.base, { params: projectId ? { projectId } : {} }); }
  settings(body: { background?: boolean; stockDays?: number }): Observable<void> { return this.http.put<void>(`${this.base}/settings`, body); }
  place(projectId: string, spot: Spot): Observable<void> { return this.http.put<void>(`${this.base}/sites/${projectId}/position`, spot); }
  message(body: Spot & { id: string; projectId: string; text: string; assignedToId: string | null; problem: boolean; urgent: boolean }): Observable<{ id: string }> { return this.http.post<{ id: string }>(`${this.base}/messages`, body); }

  read(text: string): Observable<PointsRead> { return this.http.post<PointsRead>(`${this.base}/lines/read`, { text }); }
  line(body: { id: string; projectId: string; name: string; text: string | null; version: number | null }): Observable<void> { return this.http.put<void>(`${this.base}/lines`, body); }
  removeLine(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/lines/${id}`); }
  near(line: string, at?: Spot): Observable<Near[]> { return this.http.get<Near[]>(`${this.base}/lines/${line}/near`, { params: at ? { lat: at.lat, lng: at.lng } : {} }); }
  seen(line: string, body: Seen, photo: File | null): Observable<{ added: number }> { return this.http.post<{ added: number }>(`${this.base}/lines/${line}/seen`, form('seen', body, photo)); }
  unsee(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/seen/${id}`); }
  measure(line: string, body: Measure): Observable<{ entryId: string }> { return this.http.post<{ entryId: string }>(`${this.base}/lines/${line}/measures`, body); }

  model(ask: ModelAsk): Observable<PieceSize[]> { return this.http.post<PieceSize[]>(`${this.base}/pieces/model`, ask); }
  structure(body: { id: string; ouvrageId: string; shape: Shape; version: number | null; pieces: (PieceSize & { id: string })[] }): Observable<void> { return this.http.put<void>(`${this.base}/pieces`, body); }
  finish(piece: string, body: { id: string; step: PieceStep; day?: string; why: string | null }, photo: File | null): Observable<void> { return this.http.post<void>(`${this.base}/pieces/${piece}/steps`, form('done', body, photo)); }
  undo(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/steps/${id}`); }

  /** The articles of the bordereau, as the sheet of the day offers them. */
  articles(projectId: string, day: string): Observable<{ articles: { key: string; label: string }[] }> { return this.http.get<{ articles: { key: string; label: string }[] }>('/api/site-days/start', { params: { projectId, day } }); }
}

function form(name: string, body: unknown, photo: File | null): FormData {
  const f = new FormData();
  f.append(name, new Blob([JSON.stringify(body)], { type: 'application/json' }));
  if (photo) f.append('photo', photo);
  return f;
}

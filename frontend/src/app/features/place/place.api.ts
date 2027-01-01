import { OtherTeam } from '../field/crew/crew.api';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import type { Ground, GroundSaid } from './ground-words';

/** « Ce soir » and « Avancement », /api/places (docs/modules/place/README.md). Metres, pieces and days; never an amount. */
export interface Choice { id: string; name: string }
export interface Spot { lat: number; lng: number }
export interface LinePoint { label: string; pk: number; lat: number | null; lng: number | null; ground?: number; pipe?: number; depth?: number; diameter?: number }
export type PartState = 'SEEN' | 'PENDING' | 'ACCEPTED';
export interface Part { id: string; state: PartState; from: number; to: number; day: string; who: string; photo: string | null; mine: boolean; implied?: boolean; pictured?: boolean; why?: string | null }
/** A piece left behind, between two parts said. */
export interface Hole { from: number; to: number; metres: number; since: string; why: string | null }
export type StepNature = 'WORK' | 'PROOF' | 'COVER';
export interface LineStep { label: string; nature?: StepNature; holes?: Hole[]; seen: number; today: number; pending: number; accepted: number; next: number; parts: Part[]; asksGround?: boolean; ground?: GroundSaid }
export interface WorkLine { id: string; name: string; from: number; to: number; points: LinePoint[]; steps: LineStep[]; started: boolean; version: number }

/** What follows from « done from here to there », before « Enregistrer ». */
export interface Missing { step: string; metres: number; where: string }
export interface Look { from: number; to: number; added: number; before: Missing[]; tests: Missing[]; photos: Missing[]; hole: Hole | null; rule: 'WARN' | 'REASON' | null; /** T400: rock that nobody measured and that this hides: a reason is asked. */ rock?: Missing[] }

export interface Need { id: string; label: string; ready: boolean; who: string | null }
/** On a line (lineId, from, to) or on a piece of a structure (pieceId). */
export interface Special { id: string; lineId: string | null; pieceId?: string | null; kind: string; from: number | null; to: number | null; where: string; note: string | null; needs: Need[]; ready: number; state: 'FAR' | 'SOON' | 'THERE'; metres: number | null; days: number | null; perDay: number | null; mine: boolean }
export interface SpecialAsk { id: string; kind: string; fromPk: number | null; toPk: number | null; note: string | null; needs: string[] }

export type EventKind = 'SEEN' | 'DEDUCED' | 'MEASURE' | 'PHOTO' | 'PROBLEM' | 'SOLVED' | 'SPECIAL' | 'READY';
export interface PlaceEvent { kind: EventKind; at: string; dayOnly: boolean; title: string; detail: string | null; where: string; who: string; photo: string | null; link: string | null; accuracy: number | null; proof?: string | null }
export interface PlaceStory { line: string; where: string; events: PlaceEvent[]; left: number }

/** cost null: nobody wrote it, or this person does not see the costs. */
export interface Problem {
  id: string; title: string; text: string | null; kind: string; projectId: string; project: string; lineId: string | null; line: string | null; step: string | null; from: number | null; to: number | null; pieceId?: string | null; piece?: string | null; party: string | null; status: string; open: boolean;
  urgent: boolean; happenedAt: string; saidAt: string; solvedAt: string | null; hours: number; solution: string | null; lostHours: number | null; cost: number | null; who: string; forWhom: string | null; mine: boolean; photos: number; photo: string | null; maySolve: boolean; mayGive: boolean;
}
export interface ProblemCount { kind: string; all: number; open: number; solved: number; usualHours: number | null; lostHours: number | null; cost: number | null }
export interface ProblemPage { items: Problem[]; total: number; page: number; size: number; counts: ProblemCount[]; seesCost: boolean }
export interface ProblemFilter { projectId: string; state: string; kind: string; months: number }
export interface ProblemSay {
  id: string; projectId: string; kind: string; text: string | null; lineId: string | null; step: string | null; fromPk: number | null; toPk: number | null; pieceId: string | null; lat: number | null; lng: number | null; partyId: string | null; happenedAt: string | null;
  assignedToId: string | null; urgent: boolean;
}
export interface ProblemSolve { solution: string | null; solvedAt: string | null; lostHours: number | null; cost: number | null }
/** What the company wrote in its lists. */
export interface PlaceWords { jumps: string[]; problems: string[]; specials: { label: string; words: string | null }[]; parties: Choice[] }

export type BigWork = 'PIPE' | 'TANK' | 'STATION' | 'OTHER';
export interface FreeWork { entryId: string; kind: BigWork; ouvrageId: string | null; name: string; step: string; at: string; who: string; photo: string | null; proof: string | null; note: string | null }

export type PieceStep = 'STEEL' | 'FORM' | 'POUR' | 'DONE';
export type PieceKind = 'BASE' | 'WALL' | 'ROOF' | 'OTHER';
export type Shape = 'ROUND' | 'SQUARE' | 'FREE';
export interface StepDone { id: string; step: PieceStep; day: string; who: string; photo: string | null; why: string | null; mine: boolean }
export interface PieceSize { label: string; kind: PieceKind; level: number; steelKg: number | null; formM2: number | null; concreteM3: number | null }
export interface Piece extends PieceSize { id: string; steps: StepDone[]; below: string[] }
export interface Structure { id: string; ouvrageId: string; name: string; shape: Shape; version: number; pieces: Piece[] }

export interface MapPhoto extends Spot { entryId: string; url: string; title: string; who: string; at: string; accuracy: number | null; proof?: string }
export interface MapMessage extends Spot { ticketId: string; title: string; type: string; status: string; open: boolean; forWhom: string | null; at: string; kind?: string | null; voice?: MapVoice | null; photo?: string | null }
/** T276. heard: who played it. */
export interface MapVoice { erased: boolean; heard: string[] }
export type CoverRule = 'OFF' | 'WARN' | 'REASON';
export interface MapSetting { background: boolean; stockDays: number; coverRule: CoverRule; holeDays: number; warnDays: number; warnMetres: number; canSwitch: boolean }
export interface PlacePage {
  sites: Choice[]; projectId: string | null; position: Spot | null; proposed: Spot | null; photos: MapPhoto[]; unplaced: number; spots: MapMessage[] | null; readers: Choice[] | null; lines: WorkLine[]; steps: string[];
  structures: Structure[]; free: Choice[]; setting: MapSetting; mayPlan: boolean; maySay: boolean; mayMessage: boolean;
  specials: Special[]; words: PlaceWords;
  /** How many problems are open on each piece. */
  stuck?: Record<string, number>;
  /** T395: said on site without a plan, no place yet; and the works that nobody drew. */
  waiting?: FreeWork[];
  works?: (Choice & { kind: BigWork })[];
  /** T398: begun and not ended, or an end alone. */
  rocks?: RockMark[];
  /** T399: the rock from where to where, each piece in one state. */
  rockPieces?: RockPiece[];
}
export type RockState = 'SAID' | 'MEASURED' | 'ACCEPTED' | 'REFUSED';
/** what: « Début », « Fin » or null. */
export interface RockPhoto { url: string; what: string | null; proof: string }
/** said: the metres said by the site, null when nobody had. covered: the pipe is said over it and the client has not signed. */
export interface RockPiece {
  id: string; seenId: string | null; lineId: string; line: string; state: RockState; from: number; to: number; metres: number; where: string; said: number | null; saidBy: string | null; saidOn: string | null; measuredBy: string | null; measuredOn: string | null;
  agent: string | null; answeredOn: string | null; reason: string | null; paper: string | null; covered: boolean; why: string | null; photos: RockPhoto[];
}
export interface RockMark { id: string; lineId: string; line: string; state: 'OPEN' | 'ALONE'; pk: number; where: string; at: string; who: string; photo: string | null; proof: string | null; mine: boolean }
/** T378: what was dug on a line. volume null: the plan does not give it. unit null: the one of the article. */
export type TrenchWhat = 'PLAN' | 'SAID' | 'ACCEPTED' | 'PART';
export interface TrenchRow { key: string; label: string; metres: number; volume: number | null; formula: string | null; unit: string | null }
export interface TrenchCutting { from: number; to: number; where: string; rock: boolean; sand: boolean; digFrom: number | null; digTo: number | null; volume: number | null; formula: string | null }
export interface TrenchSizes { widthMin: number; sideSpace: number; bed: number; bedWhere: string; cover: number; sandWhere: string; slope: number; swelling: number; digUnit: string | null; rockUnit: string | null; sandUnit: string | null; fillUnit: string | null }
export interface Trench { lineId: string; line: string; what: TrenchWhat; where: string; metres: number; bookId: string | null; book: string; sizes: TrenchSizes; rows: TrenchRow[]; cuttings: TrenchCutting[]; missing: string[] }
/** marketId, contractId: both null = the company. */
export interface TrenchBook { marketId: string | null; contractId: string | null; name: string; sizes: TrenchSizes; changed: boolean; canChange: boolean }
export interface TrenchAsk { what: TrenchWhat; from: number; to: number; book: string }
export interface PointsRead { points: LinePoint[]; problems: string[]; notes: string[]; calculated: boolean }
export interface Near { entryId: string | null; at: string; photo: string | null; note: string | null; pk: number; away: number; accuracy: number | null; words: string }
export interface Seen { id: string; step: string; fromPk: number | null; toPk: number; day?: string; entryId: string | null; lat: number | null; lng: number | null; accuracyM: number | null; withBefore?: boolean; why?: string | null; grounds?: Ground[] }
export interface Measure { id: string; step: string; fromPk: number; toPk: number; articleId: string; quantity: number; note: string | null }
export interface ModelAsk { shape: Shape; length: number | null; width: number | null; height: number | null; wall: number | null; slab: number | null; roof: number | null; walls: number | null; lifts: number | null; steel: number | null }

export type AlertKind = 'PROBLEM' | 'MACHINE' | 'STOP' | 'STOCK' | 'DELIVERY' | 'REQUEST' | 'HOLE' | 'SPECIAL' | 'ROCK';
export interface EveningAlert { kind: AlertKind; id: string; what: string; days: number | null; late: boolean }
export interface EveningWork { what: string; quantity: number | null; unit: string | null; exact: boolean }
export interface EveningWait { id: string; who: string; what: string; asked: string; answered: string | null; needed: string | null; turn: 'DECIDE' | 'SERVE'; days: number }
export interface EveningSite {
  projectId: string; name: string; news: boolean; lastNews: string | null; sheet: boolean; people: number; hours: number; teams?: OtherTeam[]; works: EveningWork[]; photos: number; deliveries: string[]; voices: number | null;
  alerts: EveningAlert[]; more: number; waiting: EveningWait[]; lat?: number | null; lng?: number | null;
  /** T374: who said « Fin de journée » on the phone, and when. */
  closed?: { by: string; at: string } | null;
}
export interface Evening { day: string; today: boolean; total: number; silent: number; background?: boolean; sites: EveningSite[] }

@Injectable({ providedIn: 'root' })
export class PlaceApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/places';

  evening(day?: string): Observable<Evening> { return this.http.get<Evening>(`${this.base}/evening`, { params: day ? { day } : {} }); }
  page(projectId: string): Observable<PlacePage> { return this.http.get<PlacePage>(this.base, { params: projectId ? { projectId } : {} }); }
  settings(body: Partial<Omit<MapSetting, 'canSwitch'>>): Observable<void> { return this.http.put<void>(`${this.base}/settings`, body); }
  place(projectId: string, spot: Spot): Observable<void> { return this.http.put<void>(`${this.base}/sites/${projectId}/position`, spot); }
  message(body: Spot & { id: string; projectId: string; text: string | null; voice: string | null; assignedToId: string | null; problem: boolean; urgent: boolean }): Observable<{ id: string }> { return this.http.post<{ id: string }>(`${this.base}/messages`, body); }

  read(text: string): Observable<PointsRead> { return this.http.post<PointsRead>(`${this.base}/lines/read`, { text }); }
  line(body: { id: string; projectId: string; name: string; text: string | null; version: number | null }): Observable<void> { return this.http.put<void>(`${this.base}/lines`, body); }
  removeLine(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/lines/${id}`); }
  near(line: string, at?: Spot): Observable<Near[]> { return this.http.get<Near[]>(`${this.base}/lines/${line}/near`, { params: at ? { lat: at.lat, lng: at.lng } : {} }); }
  seen(line: string, body: Seen, photo: File | null): Observable<{ added: number }> { return this.http.post<{ added: number }>(`${this.base}/lines/${line}/seen`, form('seen', body, photo)); }
  unsee(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/seen/${id}`); }
  measure(line: string, body: Measure): Observable<{ entryId: string }> { return this.http.post<{ entryId: string }>(`${this.base}/lines/${line}/measures`, body); }

  ahead(line: string, step: string, from: number, to: number): Observable<Look> { return this.http.get<Look>(`${this.base}/lines/${line}/ahead`, { params: { step, from, to } }); }
  story(line: string, from: number, to: number): Observable<PlaceStory> { return this.http.get<PlaceStory>(`${this.base}/lines/${line}/story`, { params: { from, to } }); }
  pieceStory(piece: string): Observable<PlaceStory> { return this.http.get<PlaceStory>(`${this.base}/pieces/${piece}/story`); }
  pieceSpecial(piece: string, body: SpecialAsk): Observable<void> { return this.http.put<void>(`${this.base}/pieces/${piece}/specials`, body); }
  special(line: string, body: SpecialAsk): Observable<void> { return this.http.put<void>(`${this.base}/lines/${line}/specials`, body); }
  removeSpecial(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/specials/${id}`); }
  ready(need: string, ready: boolean): Observable<void> { return this.http.put<void>(`${this.base}/needs/${need}`, { ready }); }

  problems(f: ProblemFilter, page: number): Observable<ProblemPage> { return this.http.get<ProblemPage>(`${this.base}/problems`, { params: asked(f).set('page', page) }); }
  problemsExcel(f: ProblemFilter): Observable<Blob> { return this.http.get(`${this.base}/problems/export`, { params: asked(f), responseType: 'blob' }); }
  before(projectId: string, kind: string): Observable<Problem[]> { return this.http.get<Problem[]>(`${this.base}/problems/before`, { params: { projectId, kind } }); }
  problem(body: ProblemSay): Observable<{ id: string }> { return this.http.post<{ id: string }>(`${this.base}/problems`, body); }
  solve(id: string, body: ProblemSolve): Observable<void> { return this.http.post<void>(`${this.base}/problems/${id}/solve`, body); }
  /** The photo of a problem, by the door of the tickets. */
  problemPhoto(id: string, photo: File): Observable<unknown> { const f = new FormData(); f.append('file', photo); f.append('phase', 'BEFORE'); return this.http.post(`/api/tickets/${id}/photos`, f); }

  model(ask: ModelAsk): Observable<PieceSize[]> { return this.http.post<PieceSize[]>(`${this.base}/pieces/model`, ask); }
  structure(body: { id: string; ouvrageId: string; shape: Shape; version: number | null; pieces: (PieceSize & { id: string })[] }): Observable<void> { return this.http.put<void>(`${this.base}/pieces`, body); }
  finish(piece: string, body: { id: string; step: PieceStep; day?: string; why: string | null; entryId?: string }, photo: File | null): Observable<void> { return this.http.post<void>(`${this.base}/pieces/${piece}/steps`, form('done', body, photo)); }
  /** « C'est bon ainsi »: no plan will come for this work. */
  keep(entryId: string, ouvrageId: string | null): Observable<void> { return this.http.put<void>(`${this.base}/waiting/${entryId}`, { ouvrageId }); }
  /** The page of the week, to sign. day: any day of that week. */
  rockPage(projectId: string, day: string): string { return `${this.base}/rocks/page?projectId=${projectId}&day=${day}`; }
  measureRock(body: { id: string; lineId: string; piece: string | null; from: number; to: number }): Observable<void> { return this.http.post<void>(`${this.base}/rocks/measures`, body); }
  answerRock(body: { projectId: string; ids: string[]; accepted: boolean; agent: string; reason: string | null; self: string | null }, paper: File | null): Observable<void> {
    const f = new FormData();
    f.append('answer', new Blob([JSON.stringify(body)], { type: 'application/json' }));
    if (paper) f.append('paper', paper);
    return this.http.post<void>(`${this.base}/rocks/answers`, f);
  }
  trench(line: string, a: TrenchAsk): Observable<Trench> { return this.http.get<Trench>(`${this.base}/lines/${line}/trench`, { params: { what: a.what, ...(a.what === 'PART' ? { from: a.from, to: a.to } : {}), ...(a.book ? { book: a.book } : {}) } }); }
  trenchBooks(projectId: string): Observable<TrenchBook[]> { return this.http.get<TrenchBook[]>(`${this.base}/trench-settings`, { params: { projectId } }); }
  trenchBook(body: { projectId: string; book: string | null; sizes: TrenchSizes }): Observable<TrenchBook[]> { return this.http.put<TrenchBook[]>(`${this.base}/trench-settings`, body); }
  removeRock(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/rocks/${id}`); }
  undo(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/steps/${id}`); }

  /** The articles of the bordereau, as the sheet of the day offers them. */
  articles(projectId: string, day: string): Observable<{ articles: { key: string; label: string }[] }> { return this.http.get<{ articles: { key: string; label: string }[] }>('/api/site-days/start', { params: { projectId, day } }); }
}

/** An empty choice is not sent. */
function asked(f: ProblemFilter): HttpParams {
  let p = new HttpParams().set('months', f.months);
  for (const [k, v] of Object.entries({ projectId: f.projectId, state: f.state, kind: f.kind })) if (v) p = p.set(k, v);
  return p;
}

function form(name: string, body: unknown, photo: File | null): FormData {
  const f = new FormData();
  f.append(name, new Blob([JSON.stringify(body)], { type: 'application/json' }));
  if (photo) f.append('photo', photo);
  return f;
}

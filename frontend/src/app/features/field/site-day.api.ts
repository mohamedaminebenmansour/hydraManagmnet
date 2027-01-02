import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { Choice, EntryArticle } from '@app/core/models/site-entry.model';
import { TradeRule } from '@app/shared/phone-picture.component';
import { CrewWorker } from './crew/crew.api';
import { StretchBody, StretchLine } from '@app/shared/forms/stretch-words';
import { PictureName } from '@app/shared/ui/picture.component';

/** T59: « Fiches du jour », /api/site-days. Hours and quantities; an amount only in the list of trades and machines, for who sees the costs. */
export type DayKind = 'PEOPLE' | 'MACHINE';
/** T444: where the litres of a sheet were taken. */
export type FuelFrom = 'STORE' | 'STATION';
export type Idle = 'BREAKDOWN' | 'WAITING' | 'RAIN';

export interface DayLine { kind: DayKind; resourceId: string; name: string; quantity: number; hours: number; idleReason: Idle | null; articleId: string | null; article: string | null;
  /** Litres put in this machine. team: the subcontractor whose people or machine it was, null = ours. lentTo: ours, working for this subcontractor (T168). */
  fuel: number | null; contractId: string | null; team: string | null; lentId?: string | null; lentTo?: string | null;
  /** T216: made by the names of our people, never typed. */
  named?: boolean }
export type ConditionFamily = 'GROUND' | 'WATER' | 'DEPTH' | 'ACCESS' | 'WEATHER';
export interface SiteCondition { id: string; family: ConditionFamily; label: string }
export interface DayWork { entryId: string; article: string | null; quantity: number | null; uom: string | null; status: 'PENDING' | 'ACCEPTED' | 'REFUSED' | 'NOTED' }
export interface DayRow {
  id: string; projectId: string; projectName: string; day: string; authorName: string; note: string | null; version: number; people: number; peopleHours: number;
  machines: number; machineHours: number; idle: number; articles: string | null; canChange: boolean;
  /** T162: null = the sheet of the whole chantier. */
  teamId?: string | null; teamName?: string | null;
}
export interface DayPage { items: DayRow[]; total: number; page: number; size: number; peopleHours: number; machineHours: number }
export interface DaySheet { day: DayRow; lines: DayLine[]; works: DayWork[]; conditions?: SiteCondition[]; workers?: CrewWorker[];
  /** T444. from null: nobody said it. toConfirm: litres the storekeeper did not answer for yet. tickets: of the station. */
  fuel?: { from: FuelFrom | null; toConfirm: number | null; tickets: string[] } }
/** T162: a team of the chantier, with its trades and how many of each. */
export interface Crew { id: string; name: string; trades: { name: string; quantity: number }[] }
export interface DayStart { today: DaySheet | null; before: DaySheet | null; resources: { id: string; kind: DayKind; name: string }[]; articles: EntryArticle[];
  teams?: { id: string; label: string }[]; conditions?: SiteCondition[];
  /** crew: the team of this sheet, null = the whole chantier. crews: those this person may write for. written: the other sheets of that day. trades: ready words not used yet. */
  crew?: Crew | null; crews?: Crew[]; written?: string[]; trades?: string[];
  /** T216: on = the company keeps the names of its people; those of the last sheet are proposed present. */
  names?: { on: boolean; people: CrewWorker[] };
  /** T360: the lines of the chantier, to say where a quantity is. */
  lines?: StretchLine[];
  /** T444: the last answer of this chantier. */
  fuelFrom?: FuelFrom | null }
export interface DayStory {
  projectId: string; projectName: string; day: string; sheet: DaySheet | null; others?: DaySheet[]; works: DayWork[]; photos: { url: string; title: string; proof?: string }[];
  /** null: this person does not see the stock. */
  deliveries: { id: string; reference: string | null; supplier: string | null; items: string | null }[] | null;
  stops: { id: string; cause: string; from: string; to: string | null; place: string | null }[];
}
export interface NewDay {
  id: string; projectId: string; day: string; note: string | null; version: number | null;
  lines: { kind: DayKind; name: string; quantity: number; hours: number; idleReason: Idle | null; articleId: string | null; fuel: number | null; contractId: string | null; lentTo?: string | null }[];
  works: { id: string; articleId: string | null; quantity: number; uom: string | null; stretch?: StretchBody | null }[];
  conditions: string[];
  teamId?: string | null; whole?: boolean;
  fuelFrom?: FuelFrom;
  workers?: { name: string; trade: string; mark: string; hours: number | null; articleId: string | null; idleReason?: Idle | null }[];
}
/** origin: a machine is ours or hired, null = not said yet. */
export interface SiteResource { id: string; kind: DayKind; name: string; hourCost: number | null; sheets: number; origin: 'OWN' | 'HIRED' | null; supplierId: string | null; supplier: string | null;
  /** T140: chosen by the company for the phone; null = byRule. */
  picture?: PictureName | null; nameAr?: string | null; nameEn?: string | null; byRule?: TradeRule | null }

/** A sheet written without network, kept on this phone until it is sent. */
export interface Kept { projectName: string; sheet: NewDay }

export const IDLES: { value: Idle; label: string }[] = [{ value: 'BREAKDOWN', label: 'En panne' }, { value: 'WAITING', label: 'En attente' }, { value: 'RAIN', label: 'Pluie' }];
export const FAMILIES: { value: ConditionFamily; label: string }[] = [{ value: 'GROUND', label: 'Sol' }, { value: 'WATER', label: 'Eau' }, { value: 'DEPTH', label: 'Profondeur' },
  { value: 'ACCESS', label: 'Accès' }, { value: 'WEATHER', label: 'Météo' }];

/** In the choice « Équipe »: the sheet of the whole chantier. */
export const WHOLE = 'WHOLE';

@Injectable({ providedIn: 'root' })
export class SiteDayApi {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly base = '/api/site-days';

  /** The sheet not sent yet, of the person signed in. */
  readonly kept = signal<Kept | null>(null);

  list(params: Record<string, string | string[]>): Observable<DayPage> { return this.http.get<DayPage>(this.base, { params }); }
  export(params: Record<string, string | string[]>): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  projects(): Observable<Choice[]> { return this.http.get<Choice[]>('/api/field-entries/projects'); }
  /** crew: '' = the server says which team this person leads; WHOLE = the whole chantier. */
  start(projectId: string, day: string, crew = ''): Observable<DayStart> {
    return this.http.get<DayStart>(`${this.base}/start`, { params: { projectId, day, ...(crew === WHOLE ? { whole: true } : crew ? { team: crew } : {}) } });
  }
  story(projectId: string, day: string): Observable<DayStory> { return this.http.get<DayStory>(`${this.base}/day`, { params: { projectId, day } }); }
  resources(): Observable<SiteResource[]> { return this.http.get<SiteResource[]>(`${this.base}/resources`); }
  changeResource(id: string, body: { name: string; hourCost: number | null; from: string; archived: boolean; origin: SiteResource['origin']; supplierId: string | null; picture: PictureName | null; nameAr: string | null; nameEn: string | null }): Observable<void> { return this.http.put<void>(`${this.base}/resources/${id}`, body); }
  addResource(kind: DayKind, name: string): Observable<void> { return this.http.post<void>(`${this.base}/resources`, { kind, name }); }
  conditions(): Observable<SiteCondition[]> { return this.http.get<SiteCondition[]>(`${this.base}/conditions`); }
  addCondition(family: ConditionFamily, label: string): Observable<SiteCondition> { return this.http.post<SiteCondition>(`${this.base}/conditions`, { family, label }); }
  archiveCondition(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/conditions/${id}`); }

  save(sheet: NewDay, files: File[]): Observable<{ sheet: DaySheet; said: string[] }> {
    const form = new FormData();
    form.append('sheet', new Blob([JSON.stringify(sheet)], { type: 'application/json' }));
    files.forEach(f => form.append('files', f, f.name));
    return this.http.post<{ sheet: DaySheet; said: string[] }>(this.base, form);
  }

  /** T444: the ticket of the station, after the sheet. */
  addTicket(sheet: string, file: File): Observable<void> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<void>(`${this.base}/${sheet}/fuel-ticket`, form);
  }
  ticket(id: string): string { return `${this.base}/fuel-tickets/${id}`; }

  readKept(): void {
    try { this.kept.set(JSON.parse(localStorage.getItem(this.key()) ?? 'null') as Kept | null); } catch { this.kept.set(null); }
  }

  keep(k: Kept | null): void {
    try {
      if (k) localStorage.setItem(this.key(), JSON.stringify(k)); else localStorage.removeItem(this.key());
    } catch { /* no room on this phone: the form stays open with what is typed */ }
    this.kept.set(k);
  }

  private key(): string { return `hydra.fiche.${this.auth.me()?.id ?? ''}`; }
}

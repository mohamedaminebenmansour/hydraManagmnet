import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T179 (docs/modules/subcontract/modele-de-contrat.md): mirrors ContractModelController and ContractTextController. */
export type TextLang = 'FR' | 'AR' | 'BOTH';
export type OneLang = 'FR' | 'AR';
export interface TextSetting { lang: TextLang; counts: OneLang }
export interface ModelVersion { id: string; number: number; title: string; body: string; titleAr: string | null; bodyAr: string | null; lawyerOn: string | null; lawyerBy: string | null; by: string | null; on: string }
export interface TextModel { id: string; label: string; active: boolean; starting: boolean; used: number; figures: string[]; now: ModelVersion }
export interface ModelsPage { models: TextModel[]; setting: TextSetting; places: string[]; canWrite: boolean }
export interface ModelBody { label: string; title: string; body: string; titleAr: string | null; bodyAr: string | null; number: number | null }
export interface TextChoice { id: string; label: string; version: number; starting: boolean; arabic: boolean; holes: string[]; left: string[] }
export interface MadeText { id: string; number: number; says: string; lang: TextLang }
export interface TextPage { choices: TextChoice[]; setting: TextSetting; made: MadeText[]; changed: boolean; signed: boolean; draft: boolean; extra: string | null; canWrite: boolean }
export interface MakeBody { id: string; modelId: string; lang: TextLang; counts: OneLang; extra: string | null; last: number; reason: string | null }

@Injectable({ providedIn: 'root' })
export class TextApi {
  private readonly http = inject(HttpClient);
  private readonly models = '/api/contract-models';

  page(): Observable<ModelsPage> { return this.http.get<ModelsPage>(this.models); }
  save(id: string | null, body: ModelBody): Observable<ModelsPage> { return id ? this.http.put<ModelsPage>(`${this.models}/${id}`, body) : this.http.post<ModelsPage>(this.models, body); }
  active(id: string, active: boolean): Observable<ModelsPage> { return this.http.post<ModelsPage>(`${this.models}/${id}/active`, { active }); }
  lawyer(id: string, on: string, number: number): Observable<ModelsPage> { return this.http.post<ModelsPage>(`${this.models}/${id}/read-by-lawyer`, { on, number }); }
  setting(s: TextSetting): Observable<ModelsPage> { return this.http.put<ModelsPage>(`${this.models}/settings`, s); }

  text(contract: string): Observable<TextPage> { return this.http.get<TextPage>(this.url(contract)); }
  make(contract: string, body: MakeBody): Observable<TextPage> { return this.http.post<TextPage>(this.url(contract), body); }
  pdf(contract: string, text: string): string { return `${this.url(contract)}/${text}/pdf`; }

  private url(contract: string): string { return `/api/subcontracts/${contract}/text`; }
}

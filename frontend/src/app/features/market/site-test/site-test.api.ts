import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T123 (docs/modules/market/essais-chantier.md). Mirrors tn.hydra.quality.site: every state and every « outside » comes from the server. */
export type SiteTestState = 'WAITING_RESULT' | 'TO_CHECK' | 'BACK' | 'REPORT' | 'CANCELLED';
export interface TestChoice { id: string; label: string }
export interface TestArticle extends TestChoice { unit: string | null; asked: string[] }
/** min and max null: the company wrote no limit. */
export interface TestMeasure { id: string | null; label: string; unit: string | null; min: number | null; max: number | null }
export interface TestKind extends TestChoice { resultDays: number; measures: TestMeasure[] }
export interface TestStart { articles: TestArticle[]; kinds: TestKind[]; witnesses: string[] }
export interface TestSettings { needPhoto: boolean; needCheck: boolean }
export interface TestOptions { projects: TestChoice[]; kinds: TestKind[]; settings: TestSettings }
export interface TestValue { measureId: string; label: string; unit: string | null; value: number; outside: string | null }

/** conform null: the result is awaited until `due`. */
export interface SiteTest {
  id: string; projectId: string; projectName: string; articleId: string; article: string | null; unit: string | null; testId: string; test: string; day: string; place: string | null; quantity: number | null;
  conform: boolean | null; due: string | null; late: boolean; reference: string | null; witness: string | null; note: string | null; values: TestValue[]; state: SiteTestState; reason: string | null; reportId: string | null;
  author: string; files: string[]; version: number; mine: boolean; canCheck: boolean;
  /** The day the laboratory tested the sample, its age that day, and « 12 jours au lieu de 28 » when it was too young. */
  labOn: string | null; age: number | null; young: string | null; resultDays: number;
}
export interface NewSiteTest {
  id: string; projectId: string; articleId: string; testId: string; day: string; place: string | null; quantity: number | null; conform: boolean | null; dueOn: string | null; reference: string | null; witness: string | null;
  note: string | null; values: { measureId: string; value: number }[]; sameAgain: boolean; sureConform: boolean; version: number; labOn: string | null;
}
export interface SiteTestPage { items: SiteTest[]; total: number; page: number; size: number }

type Params = Record<string, string | string[]>;

@Injectable({ providedIn: 'root' })
export class SiteTestApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/site-tests';

  list(params: Params): Observable<SiteTestPage> { return this.http.get<SiteTestPage>(this.base, { params }); }
  export(params: Params): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  options(): Observable<TestOptions> { return this.http.get<TestOptions>(`${this.base}/options`); }
  start(projectId: string): Observable<TestStart> { return this.http.get<TestStart>(`${this.base}/start`, { params: { projectId } }); }
  one(id: string): Observable<SiteTest> { return this.http.get<SiteTest>(`${this.base}/${id}`); }
  file(id: string, documentId: string): string { return `${this.base}/${id}/files/${documentId}`; }

  create(test: NewSiteTest, files: readonly File[]): Observable<SiteTest> {
    const form = new FormData();
    form.append('test', new Blob([JSON.stringify(test)], { type: 'application/json' }));
    files.forEach(f => form.append('files', f, f.name));
    return this.http.post<SiteTest>(this.base, form);
  }
  change(test: NewSiteTest): Observable<SiteTest> { return this.http.put<SiteTest>(`${this.base}/${test.id}`, test); }
  addFile(id: string, file: File): Observable<SiteTest> {
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post<SiteTest>(`${this.base}/${id}/files`, form);
  }
  accept(id: string, version: number): Observable<SiteTest> { return this.http.post<SiteTest>(`${this.base}/${id}/accept`, { version }); }
  giveBack(id: string, reason: string, version: number): Observable<SiteTest> { return this.http.post<SiteTest>(`${this.base}/${id}/give-back`, { reason, version }); }
  cancel(id: string, reason: string, version: number): Observable<SiteTest> { return this.http.post<SiteTest>(`${this.base}/${id}/cancel`, { reason, version }); }
  saveSettings(s: TestSettings): Observable<void> { return this.http.put<void>(`${this.base}/settings`, s); }
  saveKind(testId: string, resultDays: number, measures: TestMeasure[]): Observable<void> { return this.http.put<void>(`${this.base}/kinds/${testId}`, { resultDays, measures }); }
}

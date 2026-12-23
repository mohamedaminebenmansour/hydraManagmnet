import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { ListItem } from '@app/core/services/control.service';
import { Qty } from './market.api';

/** docs/modules/market/preuves-avant-facturation.md: mirrors tn.hydra.market.SignedAttachment and tn.hydra.quality.QualityTests. */
export interface SignedPaper {
  id: string; decompteId: string; number: number; issued: boolean; signedOn: string; signatory: string; inNameOf: string | null; reference: string | null;
  documentId: string | null; by: string | null; ourName: boolean; lines: Qty[]; differences: { key: string; designation: string; unit: string; signed: number; billed: number }[];
}

/** ours: the names our papers may carry. */
export interface SignedPage { papers: SignedPaper[]; ours: string[]; canWrite: boolean }

/** quantity: the cumul written on the paper. */
export interface SignRequest { signedOn: string; signatory: string; inNameOf: string | null; reference: string | null; lines: Qty[] }

/** PROPOSED: HYDRA found a word of the test in the article; it counts only once a person says yes. */
export type NeedState = 'NEEDED' | 'NO' | 'PROPOSED' | 'NONE';

export interface TestArticle { id: string; articleNo: string | null; designation: string; unit: string; quantity: number; needs: { testId: string; state: NeedState }[] }

export interface TestReport {
  id: string; articleId: string; article: string; unit: string; testId: string; test: string; testedOn: string; conform: boolean; quantity: number | null;
  reference: string | null; note: string | null; documentId: string | null; by: string | null;
}

export interface TestPage { tests: ListItem[]; articles: TestArticle[]; reports: TestReport[]; canWrite: boolean }

export interface TestRequest {
  projectId: string; articleId: string; testId: string; testedOn: string; conform: boolean; quantity: number | null; reference: string | null; note: string | null;
}

@Injectable({ providedIn: 'root' })
export class ProofsApi {
  private readonly http = inject(HttpClient);

  signed(market: string): Observable<SignedPage> { return this.http.get<SignedPage>(`/api/markets/${market}/signed`); }
  sign(decompte: string, r: SignRequest): Observable<{ id: string }> { return this.http.post<{ id: string }>(`/api/markets/decomptes/${decompte}/signed`, r); }
  signedFile(id: string, file: File): Observable<void> { return this.http.post<void>(`/api/markets/signed/${id}/file`, form(file)); }
  cancelSigned(id: string, reason: string): Observable<void> { return this.http.post<void>(`/api/markets/signed/${id}/cancel`, { reason }); }

  tests(projectId: string): Observable<TestPage> { return this.http.get<TestPage>('/api/quality/tests', { params: { projectId } }); }
  needs(projectId: string, changes: { articleId: string; testId: string; needed: boolean }[]): Observable<void> {
    return this.http.put<void>('/api/quality/needs', changes, { params: { projectId } });
  }
  addTest(r: TestRequest): Observable<{ id: string }> { return this.http.post<{ id: string }>('/api/quality/tests', r); }
  testFile(id: string, file: File): Observable<void> { return this.http.post<void>(`/api/quality/tests/${id}/file`, form(file)); }
  cancelTest(id: string, reason: string): Observable<void> { return this.http.post<void>(`/api/quality/tests/${id}/cancel`, { reason }); }
}

function form(file: File): FormData {
  const f = new FormData();
  f.append('file', file);
  return f;
}

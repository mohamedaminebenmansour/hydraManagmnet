import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T95 (docs/modules/letter/spec.md). Mirrors tn.hydra.letter: the number, the state and the dates come from the server. */
export type LetterState = 'DRAFT' | 'TO_PROVE' | 'WAITING' | 'TO_ANSWER' | 'DONE';
export type Direction = 'OUT' | 'IN';
export type Channel = 'HAND' | 'POST' | 'EMAIL' | 'TUNEPS';

export interface LetterFile { id: string; kind: 'STAMPED' | 'SCAN' | 'ANNEX'; name: string; image: boolean }
export interface Letter {
  id: string; projectId: string; projectName: string; direction: Direction; number: string | null; datedOn: string; partyId: string | null; partyName: string; partyAddress: string | null; subject: string;
  body: string | null; theirRef: string | null; channel: Channel; receivedOn: string | null; answerDays: number | null; replyToId: string | null; replyTo: string | null; replies: string | null;
  stopId: string | null; orderId: string | null; claimId: string | null; link: string | null; closeNote: string | null; state: LetterState; proven: boolean; due: string | null; late: boolean; files: LetterFile[]; by: string | null;
  cancelReason: string | null; version: number; canWrite: boolean;
}
export interface LetterRequest {
  id: string; projectId: string; direction: Direction; datedOn: string; partyId: string | null; partyName: string; partyAddress: string | null; subject: string; body: string | null; theirRef: string | null;
  channel: Channel; receivedOn: string | null; answerDays: number | null; replyToId: string | null; modelId: string | null; stopId: string | null; orderId: string | null; claimId: string | null; version: number;
}
export interface Ask { modelId?: string; code?: string; projectId?: string; stopId?: string; orderId?: string; claimId?: string; replyToId?: string }
export interface Draft {
  modelId: string; projectId: string; partyId: string | null; partyName: string | null; partyAddress: string | null; subject: string; body: string; answerDays: number | null;
  stopId: string | null; orderId: string | null; claimId: string | null; replyToId: string | null; warning: string | null;
}
export interface Model { id: string; code: string | null; label: string; subject: string; body: string; answerDays: number | null; active: boolean }
export type ModelRequest = Omit<Model, 'id' | 'code'>;
export interface LetterRules {
  prefix: string; inPrefix: string; numberStyle: 'PREFIX_YEAR' | 'NUMBER_YEAR'; stampDays: number; answerDays: number; signatory: string; next: number; example: string; version: number;
}
export interface LetterOptions { projects: { id: string; label: string }[]; models: Model[]; settings: LetterRules }
export interface LetterPage { items: Letter[]; total: number; page: number; size: number }

type Params = Record<string, string | string[]>;

function form(name: string, body: unknown, fileName: string, files: File[]): FormData {
  const f = new FormData();
  f.append(name, new Blob([JSON.stringify(body)], { type: 'application/json' }));
  for (const x of files) f.append(fileName, x, x.name);
  return f;
}

@Injectable({ providedIn: 'root' })
export class LetterApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/letters';

  list(params: Params): Observable<LetterPage> { return this.http.get<LetterPage>(this.base, { params }); }
  export(params: Params): Observable<Blob> { return this.http.get(`${this.base}/export`, { params, responseType: 'blob' }); }
  options(): Observable<LetterOptions> { return this.http.get<LetterOptions>(`${this.base}/options`); }
  letter(id: string): Observable<Letter> { return this.http.get<Letter>(`${this.base}/${id}`); }
  prepare(a: Ask): Observable<Draft> { return this.http.post<Draft>(`${this.base}/prepare`, a); }
  create(r: LetterRequest, files: File[]): Observable<Letter> { return this.http.post<Letter>(this.base, form('letter', r, 'files', files)); }
  change(r: LetterRequest): Observable<Letter> { return this.http.put<Letter>(`${this.base}/${r.id}`, r); }
  issue(id: string, version: number): Observable<Letter> { return this.http.post<Letter>(`${this.base}/${id}/issue`, null, { params: { version } }); }
  stamp(id: string, on: string, version: number, file: File | null): Observable<Letter> { return this.http.post<Letter>(`${this.base}/${id}/stamp`, form('stamp', { on, version }, 'file', file ? [file] : [])); }
  addFile(id: string, file: File): Observable<Letter> {
    const f = new FormData();
    f.append('file', file, file.name);
    return this.http.post<Letter>(`${this.base}/${id}/files`, f);
  }
  removeFile(id: string, file: string): Observable<Letter> { return this.http.delete<Letter>(`${this.base}/${id}/files/${file}`); }
  fileUrl(id: string, file: string): string { return `${this.base}/${id}/files/${file}`; }
  pdfUrl(id: string): string { return `${this.base}/${id}/pdf`; }
  /** text null: open the letter again. */
  close(id: string, text: string | null, version: number): Observable<Letter> { return this.http.post<Letter>(`${this.base}/${id}/close`, { text, version }); }
  cancel(id: string, text: string, version: number): Observable<Letter> { return this.http.post<Letter>(`${this.base}/${id}/cancel`, { text, version }); }
  saveRules(r: LetterRules): Observable<void> { return this.http.put<void>(`${this.base}/settings`, r); }
  saveModel(id: string | null, r: ModelRequest): Observable<unknown> { return id ? this.http.put(`${this.base}/models/${id}`, r) : this.http.post(`${this.base}/models`, r); }
}

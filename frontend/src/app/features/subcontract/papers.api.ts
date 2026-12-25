import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T166 (docs/modules/subcontract/papiers-du-sous-traitant.md): mirrors LawPaperController. An empty answer means that nobody said. */
export type GuaranteeAnswer = 'GIVEN' | 'MISSING' | 'NOT_NEEDED';
export type WageAnswer = 'YES' | 'NO';
export interface Guarantee { answer: GuaranteeAnswer | null; amount: number | null; until: string | null; ended: boolean; documentId: string | null; by: string | null; at: string | null; version: number }
export interface WageSituation { id: string; number: number; to: string; answer: WageAnswer | null; documentId: string | null; by: string | null; at: string | null; version: number }
export interface LawPapers { guarantee: Guarantee; situations: WageSituation[]; canWrite: boolean }

@Injectable({ providedIn: 'root' })
export class PapersApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/subcontracts';

  read(contract: string): Observable<LawPapers> { return this.http.get<LawPapers>(`${this.base}/${contract}/papers`); }
  guarantee(contract: string, body: Pick<Guarantee, 'answer' | 'amount' | 'until' | 'version'>): Observable<void> { return this.http.put<void>(`${this.base}/${contract}/papers/guarantee`, body); }
  guaranteeFile(contract: string, file: File): Observable<void> { return this.send(`${this.base}/${contract}/papers/guarantee/file`, file); }
  workers(situation: string, answer: WageAnswer | null, version: number): Observable<void> { return this.http.put<void>(`${this.base}/attachments/${situation}/workers-paid`, { answer, version }); }
  workersFile(situation: string, file: File): Observable<void> { return this.send(`${this.base}/attachments/${situation}/workers-paid/file`, file); }

  private send(url: string, file: File): Observable<void> {
    const f = new FormData();
    f.append('file', file);
    return this.http.post<void>(url, f);
  }
}

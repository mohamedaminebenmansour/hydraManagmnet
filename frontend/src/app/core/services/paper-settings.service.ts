import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T456: what a new contract proposes in this company. */
export interface Usual {
  subBasis: 'HT' | 'TTC'; subRetention: number; subAdvanceCap: number; subSupply: 'DEDUCT' | 'OFFERED' | 'ASK'; subBackDays: number | null;
  marketRetention: number; marketBase: 'HT' | 'TTC';
}
/** The look of the number of one paper, and the next number as it would be. */
export interface PaperNumber { type: string; label: string; pattern: string; example: string; choices: string[] }

@Injectable({ providedIn: 'root' })
export class PaperSettingsService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/company/papers';
  usual(): Observable<Usual> { return this.http.get<Usual>(`${this.base}/usual`); }
  saveUsual(u: Usual): Observable<Usual> { return this.http.put<Usual>(`${this.base}/usual`, u); }
  numbers(): Observable<PaperNumber[]> { return this.http.get<PaperNumber[]>(`${this.base}/numbers`); }
  saveNumber(type: string, pattern: string): Observable<PaperNumber> { return this.http.put<PaperNumber>(`${this.base}/numbers/${type}`, { pattern }); }
}

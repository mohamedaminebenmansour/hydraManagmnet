import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';

/** T178 (docs/modules/subcontract/horloge-du-materiel.md): mirrors WaitController. */
export type WaitState = 'HIS' | 'ASK' | 'SILENT' | 'WAITING' | 'OVERDUE' | 'BROUGHT' | 'LATE';
export interface WaitAsked { requestId: string; what: string; askedBy: string; asked: string; due: string | null; brought: string | null; late: number; state: WaitState; says: string }
/** present, stopped: his people on the sheet of the day; null = no sheet speaks of him. counted: another reason already added this day. */
export interface WaitSheet { day: string; present: number | null; stopped: number | null; why: string | null; counted: boolean }
export interface WaitProposal { first: string; last: string; days: number; counted: number; sheets: WaitSheet[]; idle: number }
export interface WaitLine { asked: WaitAsked; proposal: WaitProposal | null; answer: 'ACCEPTED' | 'REFUSED' | null; answerText: string | null; changed: boolean }
/** added: the contract says that these days are added. workers: that his idle workers are paid. */
export interface WaitPage { lines: WaitLine[]; added: boolean; workers: boolean; canDecide: boolean }

@Injectable({ providedIn: 'root' })
export class WaitsApi {
  private readonly http = inject(HttpClient);

  read(contract: string): Observable<WaitPage> { return this.http.get<WaitPage>(`/api/subcontracts/${contract}/waits`); }
  decide(contract: string, request: string, accept: boolean, first: string | null, last: string | null, reason: string | null): Observable<void> {
    return this.http.post<void>(`/api/subcontracts/${contract}/waits/${request}/decide`, { accept, first, last, reason });
  }
}

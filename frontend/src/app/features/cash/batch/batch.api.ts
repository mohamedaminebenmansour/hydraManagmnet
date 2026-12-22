import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** T25 (docs/modules/cash/caisse-chantier.md): mirrors tn.hydra.cash.batch. Dates are ISO days (Tunis); amounts in TND. */
export type BatchKind = 'BOX' | 'ADVANCE';
export type BatchStatus = 'DRAFT' | 'VALIDATED' | 'CANCELLED';
export type RefillState = 'NONE' | 'SKIPPED' | 'TO_SEND' | 'ROAD' | 'RECEIVED' | 'CANCELLED';
export type Mark = 'CAP' | 'NO_PHOTO' | 'SAME_PHOTO' | 'TYPED' | 'NO_AMOUNT';

export interface Waiting {
  potId: string; potName: string; holderId: string | null; holderName: string | null; projectId: string; projectName: string;
  tickets: number; total: number; withoutAmount: number; oldest: string; draftId: string | null;
}

export interface BatchRow {
  id: string; kind: BatchKind; number: string | null; status: BatchStatus; potId: string; potName: string; holderName: string | null;
  projectId: string; projectName: string; partyId: string | null; partyName: string | null; tickets: number; ticketTotal: number;
  retained: number; refill: RefillState; refillAmount: number | null; createdOn: string; validatedAt: string | null; validatedBy: string | null;
}

export interface BatchPage { waiting: Waiting[]; items: BatchRow[]; total: number; retainedTotal: number; sentence: string[]; canDraft: boolean }

export interface BatchLine {
  id: string; entryId: string | null; typed: boolean; date: string; label: string; partyName: string | null; nature: string | null;
  amount: number | null; retained: boolean; retainedAmount: number | null; counted: number | null; reason: string | null; photoId: string | null;
  mediaId: string | null; author: string | null; marks: Mark[]; movementId: string | null; movementNumber: string | null;
  /** BL7: numbers of the delivery notes, separated by a comma. */
  deliveryRefs?: string | null;
}

export interface Check { code: string; ok: boolean; text: string }
export interface BatchFile { documentId: string; title: string }
export interface Source { potId: string; name: string; type: 'COMPANY' | 'PROJECT' | 'BANK' }

export interface BatchDetail {
  head: BatchRow; holderId: string | null; balance: number; floatAmount: number | null; cap: number; openAdvance: number | null;
  lines: BatchLine[]; ticketTotal: number; retainedTotal: number; refusedTotal: number; aboveCap: number; checks: Check[]; files: BatchFile[];
  refillFromPotId: string | null; sources: Source[]; refillMovementId: string | null; selfPostLimit: number;
  canEdit: boolean; canValidate: boolean; canSendRefill: boolean; natures: string[];
  /** Ticket → what its delivery number says. */
  deliveries?: Record<string, string[]>;
}

export interface Created { id: string; existing: boolean; added: number }
export interface NewLine { date: string; label: string; partyName: string | null; nature: string | null; amount: number | null; deliveryRefs?: string | null }
export interface Change { retained: boolean; retainedAmount: number | null; nature: string | null; reason: string | null;
  /** null: unchanged; empty: none. */
  deliveryRefs?: string | null }
export interface ValidateBody { refill: boolean; fromPotId: string | null; sendNow: boolean }
export interface ValidateResult {
  id: string; number: string; payments: number; retained: number; refillMovementId: string | null; refillState: RefillState; warnings: string[];
}

export interface AdvancePerson {
  partyId: string; name: string; given: number; returned: number; justified: number; open: number; since: string | null; days: number | null;
  late: boolean; draftId: string | null;
}
export interface AdvancePage { items: AdvancePerson[]; total: number; openTotal: number; late: number; lateDays: number }
export interface AdvanceMove {
  date: string; number: string | null; kind: 'GIVEN' | 'RETURNED' | 'JUSTIFIED'; label: string | null; amount: number; movementId: string;
  batchId: string | null; batchNumber: string | null;
}
export interface AdvanceOne { person: AdvancePerson; moves: AdvanceMove[]; lateDays: number; canJustify: boolean; canReceive: boolean }

const API = '/api/cash';

@Injectable({ providedIn: 'root' })
export class BatchApi {
  private readonly http = inject(HttpClient);

  list(params: Record<string, string | string[]>): Observable<BatchPage> { return this.http.get<BatchPage>(`${API}/batches`, { params }); }

  export(params: Record<string, string | string[]>): Observable<Blob> {
    return this.http.get(`${API}/batches/export`, { params, responseType: 'blob' });
  }

  create(body: { kind: BatchKind; potId?: string | null; partyId?: string | null; projectId?: string | null }): Observable<Created> {
    return this.http.post<Created>(`${API}/batches`, body);
  }

  detail(id: string): Observable<BatchDetail> { return this.http.get<BatchDetail>(`${API}/batches/${id}`); }

  addLine(id: string, body: NewLine): Observable<BatchDetail> { return this.http.post<BatchDetail>(`${API}/batches/${id}/lines`, body); }

  change(id: string, line: string, body: Change): Observable<BatchDetail> {
    return this.http.put<BatchDetail>(`${API}/batches/${id}/lines/${line}`, body);
  }

  remove(id: string, line: string): Observable<BatchDetail> { return this.http.delete<BatchDetail>(`${API}/batches/${id}/lines/${line}`); }

  collect(id: string): Observable<BatchDetail> { return this.http.post<BatchDetail>(`${API}/batches/${id}/collect`, {}); }

  addFiles(id: string, files: File[]): Observable<BatchDetail> {
    const form = new FormData();
    files.forEach(f => form.append('files', f, f.name));
    return this.http.post<BatchDetail>(`${API}/batches/${id}/files`, form);
  }

  removeFile(id: string, documentId: string): Observable<BatchDetail> {
    return this.http.delete<BatchDetail>(`${API}/batches/${id}/files/${documentId}`);
  }

  validate(id: string, body: ValidateBody): Observable<ValidateResult> { return this.http.post<ValidateResult>(`${API}/batches/${id}/validate`, body); }

  refill(id: string): Observable<{ refillState: RefillState }> { return this.http.post<{ refillState: RefillState }>(`${API}/batches/${id}/refill`, {}); }

  cancel(id: string): Observable<void> { return this.http.post<void>(`${API}/batches/${id}/cancel`, {}); }

  advances(params: Record<string, string | string[]>): Observable<AdvancePage> { return this.http.get<AdvancePage>(`${API}/advances`, { params }); }

  exportAdvances(params: Record<string, string | string[]>): Observable<Blob> {
    return this.http.get(`${API}/advances/export`, { params, responseType: 'blob' });
  }

  advance(partyId: string): Observable<AdvanceOne> { return this.http.get<AdvanceOne>(`${API}/advances/${partyId}`); }
}

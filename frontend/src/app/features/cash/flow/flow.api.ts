import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import { SourceCode } from '../source/source.api';

/** T28 (docs/modules/cash/ou-va-argent.md): mirrors tn.hydra.cash.insight. Reads only. */
export interface FlowNode { key: string; label: string; amount: number; proven: number; operations: number; todo: number; children: FlowNode[] }

export interface Law {
  start: number | null; end: number | null; accounts: number | null; road: number | null; weOwe?: number | null; difference: number | null;
  why: 'FILTER' | 'PART' | 'COUNT_FIRST' | null;
}

export interface Summary { in: number; out: number; transfers: number; law: Law; roots: FlowNode[]; first: string | null; last: string | null }

export interface Branch { nodes: FlowNode[]; total: number; lines: boolean }

export type Proof = 'BANK' | 'PAPER' | 'ROAD' | 'CANCELLED' | 'NONE';
export type Todo = 'PROOF' | 'NATURE' | 'PARTY' | 'PROJECT';

export interface FlowLine {
  movementId: string; number: string | null; date: string; branch: 'IN' | 'OUT' | 'TRANSFER'; label: string | null; partyName: string | null;
  projectName: string | null; nature: string | null; fromName: string | null; toName: string | null; amount: number; shared: boolean; proof: Proof; todo: Todo[];
  /** T57: what this part of a payment pays; null or absent when nothing has to be justified. */
  source?: SourceCode | null; reason?: string | null;
}

export interface LinePage { items: FlowLine[]; total: number; in: number; out: number; transfers: number; page: number; size: number }

export interface Step {
  kind: 'ORDER' | 'INVOICE' | 'VOUCHER' | 'PARTY' | 'BANK' | 'BOX' | 'REVERSAL'; id: string; title: string; amount: number | null; date: string | null;
  state: 'OK' | 'WAIT' | 'NONE' | null;
}

export interface FlowPath {
  movementId: string; number: string | null; label: string | null; branch: FlowLine['branch']; amount: number; date: string; status: string; mixed: boolean; steps: Step[];
}

export type FlowParams = Record<string, string>;

const API = '/api/cash/insight';

@Injectable({ providedIn: 'root' })
export class FlowApi {
  private readonly http = inject(HttpClient);

  summary(params: FlowParams): Observable<Summary> { return this.http.get<Summary>(`${API}/summary`, { params }); }

  tree(params: FlowParams): Observable<Branch> { return this.http.get<Branch>(`${API}/tree`, { params }); }

  lines(params: FlowParams): Observable<LinePage> { return this.http.get<LinePage>(`${API}/lines`, { params }); }

  export(params: FlowParams): Observable<Blob> { return this.http.get(`${API}/export`, { params, responseType: 'blob' }); }

  path(movementId: string): Observable<FlowPath> { return this.http.get<FlowPath>(`${API}/path/${movementId}`); }
}

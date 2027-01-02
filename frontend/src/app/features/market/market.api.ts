import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';
import type { ClockState } from './delay/delay.api';
import { ControlPoint } from '@app/core/services/control.service';
import { RateChange } from '@app/core/services/tax-rate.service';

/** T27 (docs/modules/market/spec.md): mirrors tn.hydra.market. Amounts in TND, 3 decimals; dates are ISO days. */
export type MarketState = 'TO_COLLECT' | 'RECEIVED_MORE' | 'UP_TO_DATE';

export interface MarketRow {
  id: string; reference: string; projectId: string; projectName: string; partyId: string; partyName: string; marketHt: number; worksHt: number;
  due: number; received: number; left: number; state: MarketState; draft: boolean;
  /** T40: how many checks ask for something. */
  toCheck: number;
  /** T94: null without a contract card. */
  delay?: { state: ClockState; end: string | null; daysLeft: number | null } | null;
}

export interface Market {
  id: string; reference: string; projectId: string; projectName: string; partyId: string; partyName: string; signedOn: string | null; vatRate: number;
  retentionRate: number; retentionBase: 'HT' | 'TTC'; rsRate: number; vatWithholdingRate: number; advanceAmount: number; advanceRecoveryRate: number;
  note: string | null; version: number;
}

/** MK1: the lines A to J of a décompte. */
export interface Figures {
  worksHt: number; previousHt: number; periodHt: number; vat: number; periodTtc: number; retention: number; advanceRepaid: number; rs: number;
  vatWithheld: number; net: number;
}

/** MK3: the account of the market. */
export interface Account {
  marketHt: number; worksHt: number; advance: number; netIssued: number; due: number; received: number; left: number; retentionKept: number;
  taxesKept: number; state: MarketState;
}

export interface Line {
  bordereauLineId: string; key: string; articleNo: string | null; designation: string; unit: string; quantity: number; unitPrice: number; amount: number;
  done: number; doneAmount: number; draft: number;
  /** T86 (MK11): the cumul by price; gone = already billed, no longer in the bordereau. */
  parts?: { price: number; quantity: number }[]; gone?: boolean;
  /** T91: the client has not signed the price; amount is zero. */
  provisional?: boolean;
}

export interface DecompteRow {
  id: string; number: number; clientRef: string | null; periodEnd: string; status: 'DRAFT' | 'ISSUED'; note: string | null; figures: Figures | null;
  issuedBy: string | null; version: number; opening?: boolean;
}

/** state (T55): COUNTED; COVERED = inside the starting position, not counted again; OPENING = the total received before HYDRA; RETENTION = the retention coming back, it pays no bill (T65); GIVEN_BACK = money given back to the client, below zero (T295). */
export interface Receipt { id: string; number: string | null; date: string; label: string; amount: number; state?: 'COUNTED' | 'COVERED' | 'OPENING' | 'RETENTION' | 'GIVEN_BACK' }

/** T55 (docs/modules/subcontract/situation-de-depart.md): the starting position. received: advance included. */
export interface Opening {
  id: string; asOf: string; number: number; worksHt: number; received: number; note: string | null; reason: string | null; recordedBy: string | null;
  recordedAt: string; version: number; editable: boolean;
}

/** The four amounts kept by the client: null = by the rates of the market (SD8). */
export interface OpeningRequest {
  asOf: string | null; number: number | null; lines: Qty[]; retention: number | null; advanceRepaid: number | null; rs: number | null; vatWithheld: number | null;
  received: number; note: string | null; reason: string | null; version: number | null;
}

export interface OpeningPreview { proposed: Figures; figures: Figures; account: Account; knownCount: number; known: number; warnings: string[]; errors: string[] }

export interface Qty { key: string; quantity: number }

export interface Detail {
  market: Market; account: Account; lines: Line[]; decomptes: DecompteRow[]; receipts: Receipt[]; rights: { write: boolean; issue: boolean };
  draftId: string | null; draft: Qty[] | null;
  /** T40 (MK8, MK9). site: the quantities accepted on site, by article key; no key = nothing entered. */
  checks: Check[]; site: Partial<Record<string, number>>;
  /** T35 S1 (IF7): what an invoice to this client would still need. */
  missing?: Missing[];
  opening?: Opening | null; openingLines?: Qty[]; openingNotices?: string[]; canOpen?: boolean;
  /** T88 (docs/modules/market/vie-du-decompte.md). */
  life?: Life;
  /** T85: the legal rates that changed since the start of the market. */
  rates?: RateChange[];
}

export type StepKind = 'FILED' | 'RETURNED' | 'ACCEPTED' | 'SENT' | 'SHORT';
export type BillState = Exclude<StepKind, 'SHORT'> | 'TO_FILE' | 'ADVANCE' | 'PART_PAID' | 'PAID';

export interface Step { id: string; kind: StepKind; day: string; note: string | null; by: string | null }

/** Where a bill is and what is left on it. id null: the start advance. due: the day the answer or the money is awaited. next: what may be said now. */
export interface Bill {
  id: string | null; number: number | null; opening: boolean; day: string | null; amount: number; paid: number; left: number;
  state: { code: BillState; since: string | null; due: string | null; lateDays: number }; paidOn: string | null; daysToPay: number | null; steps: Step[]; next: StepKind[];
}

/** The bills a receipt pays. chosen: a person placed it; otherwise the oldest first. */
export interface PlacedReceipt { id: string | null; places: { billId: string | null; number: number | null; amount: number }[]; unplaced: number; chosen: boolean }

/** days null: unknown, no paid bill has a filing date yet. */
export interface ClientDelay { days: number | null; bills: number; toAccept: number | null; toPay: number | null }

export interface Life {
  bills: Bill[]; receipts: PlacedReceipt[]; unplaced: number; delay: ClientDelay; acceptDays: number; payDays: number; rights: { steps: boolean; place: boolean };
}

export interface Missing { where: 'COMPANY' | 'CLIENT'; label: string }

export interface Check { code: 'MARKET_ARTICLE' | 'MARKET_TOTAL' | 'SITE' | 'SITE_NONE' | 'ARTICLE_GONE' | 'PRICE_CHANGED'; level: 'URGENT' | 'TODO' | 'INFO'; key: string | null; text: string }

export interface PreviewLine {
  key: string; articleNo: string | null; designation: string; unit: string; unitPrice: number; marketQuantity: number; before: number; period: number;
  after: number; periodAmount: number; afterAmount: number; over: boolean; gone?: boolean; /** T286: the entries of the site that this bill would hold, and their quantity. */ proofs?: number; proved?: number; /** The cumul accepted on site, null when the site said nothing (T114). */ onSite?: number | null; /** T380: what this paper takes of the site; less than zero only for a rock paid before as a trench. */ toTake?: number | null;
}

/** points: what the company's checks say before « Émettre » (docs/modules/platform/controles.md). */
export interface Preview { lines: PreviewLine[]; figures: Figures; warnings: string[]; errors: string[]; points?: ControlPoint[]; /** T287: what was corrected under the bills already issued. */ changes?: string[]; /** T401: what the rock of this contract waits for, in words. */ rock?: string[] }

export interface Option { id: string; label: string }

export interface MarketRequest {
  projectId: string | null; partyId: string | null; reference: string; signedOn: string | null; vatRate: number | null; retentionRate: number | null;
  retentionBase: 'HT' | 'TTC'; rsRate: number | null; vatWithholdingRate: number | null; advanceAmount: number | null; advanceRecoveryRate: number | null;
  note: string | null; version: number | null;
}

export interface DecompteRequest { periodEnd: string; clientRef: string | null; note: string | null; lines: Qty[]; version: number | null }

@Injectable({ providedIn: 'root' })
export class MarketApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/markets';

  list(): Observable<{ rows: MarketRow[]; canWrite: boolean }> { return this.http.get<{ rows: MarketRow[]; canWrite: boolean }>(this.base); }
  export(f: { project: readonly string[]; party: readonly string[]; state: readonly string[]; q: string }): Observable<Blob> {
    return this.http.get(`${this.base}/export`, { responseType: 'blob', params: f });
  }
  options(): Observable<{ projects: Option[]; parties: Option[] }> { return this.http.get<{ projects: Option[]; parties: Option[] }>(`${this.base}/options`); }
  create(r: MarketRequest): Observable<{ id: string }> { return this.http.post<{ id: string }>(this.base, r); }
  read(id: string): Observable<Detail> { return this.http.get<Detail>(`${this.base}/${id}`); }
  change(id: string, r: MarketRequest): Observable<void> { return this.http.put<void>(`${this.base}/${id}`, r); }
  preview(id: string, lines: Qty[], end = ''): Observable<Preview> { return this.http.post<Preview>(`${this.base}/${id}/decomptes/preview`, lines, { params: end ? { end } : {} }); }
  open(id: string, r: DecompteRequest): Observable<{ id: string }> { return this.http.post<{ id: string }>(`${this.base}/${id}/decomptes`, r); }
  changeDecompte(did: string, r: DecompteRequest): Observable<void> { return this.http.put<void>(`${this.base}/decomptes/${did}`, r); }
  issue(did: string, version: number, reason: string | null = null): Observable<{ warnings: string[] }> {
    return this.http.post<{ warnings: string[] }>(`${this.base}/decomptes/${did}/issue`, { version, reason });
  }
  /** D249: a bill issued by mistake, before the client has it: a draft with the same quantities takes its place. */
  takeBack(did: string, version: number, reason: string): Observable<{ id: string }> { return this.http.post<{ id: string }>(`${this.base}/decomptes/${did}/take-back`, { version, reason }); }
  abandon(did: string, version: number): Observable<void> { return this.http.delete<void>(`${this.base}/decomptes/${did}`, { params: { version } }); }
  previewOpening(id: string, r: OpeningRequest): Observable<OpeningPreview> { return this.http.post<OpeningPreview>(`${this.base}/${id}/opening/preview`, r); }
  saveOpening(id: string, r: OpeningRequest): Observable<void> { return this.http.put<void>(`${this.base}/${id}/opening`, r); }
  removeOpening(id: string, version: number): Observable<void> { return this.http.delete<void>(`${this.base}/${id}/opening`, { params: { version } }); }
  excel(did: string): Observable<Blob> { return this.http.get(`${this.base}/decomptes/${did}/excel`, { responseType: 'blob' }); }
  say(did: string, kind: StepKind, day: string, note: string | null): Observable<void> { return this.http.post<void>(`${this.base}/decomptes/${did}/steps`, { kind, day, note }); }
  cancelStep(id: string): Observable<void> { return this.http.delete<void>(`${this.base}/steps/${id}`); }
  place(id: string, receipt: string, places: { billId: string | null; amount: number }[]): Observable<void> {
    return this.http.put<void>(`${this.base}/${id}/receipts/${receipt}/places`, places);
  }
  delays(id: string, acceptDays: number, payDays: number): Observable<void> { return this.http.put<void>(`${this.base}/${id}/delays`, { acceptDays, payDays }); }
}

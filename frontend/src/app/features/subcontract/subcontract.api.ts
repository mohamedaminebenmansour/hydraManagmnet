import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';
import { ControlPoint } from '@app/core/services/control.service';
import { RateChange } from '@app/core/services/tax-rate.service';

/** T24 (docs/modules/subcontract/spec.md): mirrors tn.hydra.subcontract. Amounts in TND, 3 decimals; dates are ISO days. */
export type AccountState = 'UP_TO_DATE' | 'TO_PAY' | 'TO_DECIDE' | 'ADVANCE' | 'TOO_MUCH_CAP';
export type Decision = 'DEDUCT' | 'OFFERED' | 'ASK';
export type Basis = 'HT' | 'TTC';

export interface ContractRow {
  id: string; reference: string; title: string; projectId: string; projectName: string; partyId: string; partyName: string;
  contractAmount: number; works: number; due: number; paid: number; left: number; state: AccountState; aboveCap: boolean; toDecide: number; draft: boolean;
}

export interface Header {
  id: string; reference: string; title: string; projectId: string; projectName: string; partyId: string; partyName: string; signedOn: string | null;
  priceBasis: Basis; vatRate: number; retentionRate: number; advanceCapRate: number; supplyRule: Decision; receivedOn: string | null; note: string | null; version: number;
  /** ST17: why the retention was released, and the n° of the PV or of the bank guarantee. */
  releaseBasis: ReleaseBasis | null; releaseRef: string | null;
}

/** T167 (docs/modules/subcontract/avance-reprise.md): at once, a share of each situation, or a fixed amount. */
export type AdvanceWay = 'ONCE' | 'SHARE' | 'FIXED';
export interface AdvanceStep {
  attachmentId: string; number: number; periodEnd: string; proposed: number; said: number | null; reason: string | null; taken: number; open: number;
}
export interface AdvancePage {
  way: { way: AdvanceWay; share: number | null; fixed: number | null }; reason: string | null; given: number; repaid: number; open: number; atEnd: number; steps: AdvanceStep[];
  askReason: boolean; canChange: boolean; version: number;
}

export type ReleaseBasis = 'RECEPTION_DEFINITIVE' | 'CAUTION';

/** ST1: the lines of the account, calculated by the server. */
export interface AccountLines {
  contractAmount: number; works: number; vat: number; worksTtc: number; retention: number; supplied: number; paidForHim: number; late?: number; due: number;
  paid: number; inCircuit: number; left: number; advancePaid: number; advanceCap: number; aboveCap: boolean; toDecide: number; toDecideCount: number;
  offered: number; handed: number; state: AccountState;
  /** T167: 0 when the advance is repaid at once; else what he received as an advance, and the part his next situations repay. */
  advanceGiven?: number; advanceOpen?: number;
}

export interface ContractLine {
  id: string; position: number; code: string | null; designation: string; unit: string; quantity: number; unitPrice: number; amount: number;
  done: number; doneAmount: number; draft: number; used: boolean;
  /** ST13: quantity moved by avenants (already inside `quantity`); the avenant that added the line, null for the contract itself. */
  amended: number; addedBy: number | null;
  /** T87: its article in the bordereau of the chantier, with its name of today; null when nobody said it. */
  articleId?: string | null; article?: string | null;
}

/** An article of the active bordereau of a chantier (T87). */
export interface Article { id: string; lot: string; articleNo: string | null; designation: string; unit: string | null; quantity: number | null }

/** ST13: an avenant, final once saved. amount: change of the contract amount, in its basis (HT or TTC). */
export interface Amendment { id: string; number: number; signedOn: string; object: string; amount: number; changes: string[]; createdBy: string | null; createdAt: string; documentId?: string | null }

export interface AmendmentRequest {
  signedOn: string | null; object: string; deltas: Qty[]; lines: LineRequest[]; version: number;
}

export interface Qty { contractLineId: string; quantity: number }

export interface Attachment {
  id: string; number: number; periodEnd: string; status: 'DRAFT' | 'VALIDATED'; periodAmount: number; cumulAmount: number; note: string | null;
  validatedBy: string | null; validatedAt: string | null; version: number; lines: Qty[];
  /** T442: above the contract, it waits for a second person: who asked, and why. */
  overBy?: string | null; overReason?: string | null;
}

/** LENT: our machine, our people or our fuel, said on the sheet of the day (T168). LATE: the amount of his contract for late days, proposed by a person (T177). */
export type Source = 'STOCK' | 'PAYMENT' | 'LENT' | 'LATE';
export interface Charge {
  id: string; source: Source; refId: string; date: string | null; label: string; who: string | null; quantity: number | null; unit: string | null;
  unitPrice: number | null; amount: number; decision: Decision; note: string | null; cancelled: boolean; decidedBy: string | null; version: number;
  /** What the sheet of the day says today, when it changed since; 0 = no longer there. */
  sheetNow?: number | null;
}

/** COVERED: inside the starting position, not counted again; OPENING: the total paid before HYDRA (T55); GIVEN_BACK: money he gave back, below zero (T295). */
export interface Payment { id: string; number: string | null; date: string; label: string; amount: number; state: 'PAID' | 'IN_PROGRESS' | 'COVERED' | 'OPENING' | 'GIVEN_BACK';
  /** T431: how it was paid, its cheque or transfer number, and the tax kept for the State inside the amount. */
  mode?: string | null; reference?: string | null; withheld?: number | null }

/** T55 (docs/modules/subcontract/situation-de-depart.md): the starting position. editable: everything may still change (SD6). */
export interface Opening {
  id: string; asOf: string; number: number; paid: number; supplied: number; paidFor: number; note: string | null; reason: string | null;
  recordedBy: string | null; recordedAt: string; version: number; editable: boolean; advance?: number;
}

export interface OpeningRequest {
  asOf: string | null; number: number | null; lines: Qty[]; paid: number; supplied: number; paidFor: number; note: string | null; reason: string | null;
  version: number | null;
  /** T167: the part of paid that is an advance still to repay. */
  advance?: number;
}

export interface OpeningPreview { account: AccountLines; knownCount: number; known: number; warnings: string[]; errors: string[] }

export interface Bon { amount: number; label: string }

export interface Detail {
  contract: Header; account: AccountLines; sentence: string[]; lines: ContractLine[]; attachments: Attachment[]; charges: Charge[]; payments: Payment[];
  rights: { write: boolean; validate: boolean; pay: boolean }; bon: Bon | null; advance: Bon | null; validatedCount: number; draftId: string | null;
  amendments: Amendment[];
  /** ST14: stock exits given to him and not linked yet, each with its proposed price. */
  handed: Candidate[];
  opening?: Opening | null; openingNotices?: string[]; canOpen?: boolean; lastNumber?: number;
  /** T85: the TVA rates that came after the start of the contract. */
  rates?: RateChange[];
  /** T97: marked signed, its lines change only by an avenant. */
  signed?: boolean;
  retention?: Retention;
}

/** T443 (retenue-rendue.md): the last question about the retention. needsGerant: this person only asks. notFinished: a sentence, before 100 %. */
export interface RetentionAsk {
  id: string; status: 'OPEN' | 'GIVEN' | 'REFUSED' | 'TAKEN_BACK'; basis: ReleaseBasis; day: string; reference: string | null; documentId: string | null; amount: number; donePercent: number;
  reason: string | null; askedBy: string; askedAt: string; answer: string | null; decidedBy: string | null; decidedAt: string | null; mine: boolean; mayDecide: boolean;
}
export interface Retention { kept: number; donePercent: number; notFinished: string | null; backDays: number | null; backOn: string | null; needsGerant: boolean; last: RetentionAsk | null }

export interface Candidate {
  source: Source; refId: string; date: string; label: string; who: string | null; quantity: number | null; unit: string | null;
  amount: number | null; price: number | null; priceRule: string | null; mine: boolean;
  /** T165: what the link will write, the words of his contract (null without a table), and whether the contract fixes the price. */
  decision?: Decision; said?: string | null; fixed?: boolean;
  /** This may already be counted another way: a sentence. */
  doubt?: string | null;
}

/** T434 (preuve-de-ligne.md): what is behind one line of his account. key: « WORK:<line> », « CHARGE:<charge> », « PAYMENT:<payment> », TAX, GUARANTEE. more: entries of the site not listed here. */
export interface EvidenceFile { name: string; url: string; image: boolean }
export interface EvidenceItem { what: string; who: string | null; day: string | null; note: string | null; files: EvidenceFile[] }
export interface Evidence { key: string; papers: number; missing: string | null; more: number; items: EvidenceItem[] }

export interface LineRequest { id: string | null; code: string | null; designation: string; unit: string; quantity: number | null; unitPrice: number | null; articleId?: string | null }

export interface ContractRequest {
  reference: string; title: string; projectId: string | null; partyId: string | null; signedOn: string | null; priceBasis: Basis; vatRate: number | null;
  retentionRate: number | null; advanceCapRate: number | null; supplyRule: Decision; note: string | null;
  /** null once an attachement is validated: the lines change by an avenant (ST13). */
  lines: LineRequest[] | null; version: number | null;
  /** T167: said at the creation; later on the account, « Changer la reprise ». */
  advanceWay?: AdvanceWay; advanceShare?: number | null; advanceFixed?: number | null;
  /** T443: the days after the réception, when the contract says it. */
  retentionBackDays?: number | null;
}

export interface PreviewLine {
  contractLineId: string; designation: string; unit: string; unitPrice: number; contractQuantity: number; before: number; period: number; after: number;
  periodAmount: number; afterAmount: number; over: boolean;
  /** T114: the cumul accepted on site for this subcontractor; unnamed: accepted for the article, nobody said who did it. */
  onSite?: number | null; /** T380: what this paper takes of the site; less than zero only for a rock paid before as a trench. */ toTake?: number | null; unnamed?: number | null;
  /** T285: the entries of the site that this paper would hold, and their quantity. */
  proofs?: number; proved?: number;
}

export interface Preview { lines: PreviewLine[]; periodAmount: number; afterAmount: number; warnings: string[]; errors: string[]; points?: ControlPoint[]; /** T287: what was corrected under the papers already validated. */ changes?: string[]; /** T401: what the rock of this contract waits for, in words. */ rock?: string[] }

/** T97 (docs/modules/subcontract/contrat-signe.md): the papers of the contract. Prices without tax; max: what the rule or the client's price allows. */
export interface Proofs {
  signedAt: string | null; signedBy: string | null; signedOn: string | null; contractDocumentId: string | null; unsignReason: string | null; approval: 'NEEDED' | 'NOT_NEEDED' | null;
  approvedOn: string | null; approvalRef: string | null; approvalDocumentId: string | null; payeeId: string | null; payeeName: string | null; belowClientPct: number | null; version: number;
  clauses: { id: string; label: string; present: boolean }[]; points: ControlPoint[]; gaps: { designation: string; price: number; client: number; max: number }[]; people: Option[];
  canWrite: boolean; canSign: boolean; canUnsign: boolean;
}

export interface ProofsRequest {
  approval: string | null; approvedOn: string | null; approvalRef: string | null; payeeId: string | null; belowClientPct: number | null; clauses: string[]; version: number;
}

export interface Option { id: string; label: string }

/** T155: the invoices beside the attachements. unsaid: nobody said what they are for. waiting: they came before the work. */
export interface InvoicePaper { id: string; reference: string | null; status: string; amount: number | null }
export interface InvoiceBoard {
  situations: { id: string; number: number; invoice: InvoicePaper | null; amount: number; opening: boolean }[];
  toReceive: number; toReceiveAmount: number; unsaid: InvoicePaper[]; waiting: InvoicePaper[]; mayAnswer: boolean;
}

/** T42. sentence: the day he starts, in words. */
export interface ReadyPage { sentence: string | null; started: boolean; over: boolean; missing: { code: string; text: string; doing: string }[] }

@Injectable({ providedIn: 'root' })
export class SubcontractApi {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/subcontracts';

  list(): Observable<{ rows: ContractRow[]; canWrite: boolean }> { return this.http.get<{ rows: ContractRow[]; canWrite: boolean }>(this.base); }
  /** Same filters as the page: chantiers, subcontractors, states (codes), search words. */
  export(f: { project: readonly string[]; party: readonly string[]; state: readonly string[]; q: string }): Observable<Blob> {
    return this.http.get(`${this.base}/export`, { responseType: 'blob', params: f });
  }
  /** ST14: « Remis à » on a stock exit: the subcontractors with a contract on this chantier (names only). */
  onSite(projectId: string): Observable<Option[]> { return this.http.get<Option[]>(`${this.base}/on-site`, { params: { projectId } }); }
  options(): Observable<{ projects: Option[]; parties: Option[] }> { return this.http.get<{ projects: Option[]; parties: Option[] }>(`${this.base}/options`); }
  /** T87: to say which article of the bordereau a line is a part of. */
  articles(projectId: string): Observable<Article[]> { return this.http.get<Article[]>(`/api/projects/${projectId}/bordereau/articles`); }
  create(r: ContractRequest): Observable<{ id: string }> { return this.http.post<{ id: string }>(this.base, r); }
  read(id: string): Observable<Detail> { return this.http.get<Detail>(`${this.base}/${id}`); }
  change(id: string, r: ContractRequest): Observable<void> { return this.http.put<void>(`${this.base}/${id}`, r); }
  archive(id: string, version: number): Observable<void> { return this.http.delete<void>(`${this.base}/${id}`, { params: { version } }); }
  reception(id: string, receivedOn: string | null, version: number): Observable<void> {
    return this.http.put<void>(`${this.base}/${id}/reception`, { receivedOn, version });
  }
  /** ST17, T443: released against the PV (its number and its file) or a bank guarantee. True: the gérant must still confirm. */
  release(id: string, r: { receivedOn: string | null; basis: ReleaseBasis; reference: string | null; version: number; reason: string | null }, paper: File | null = null): Observable<boolean> {
    if (!paper) return this.http.put<void>(`${this.base}/${id}/reception`, r, { observe: 'response' }).pipe(map(a => a.status === 202));
    const form = new FormData();
    form.append('release', new Blob([JSON.stringify(r)], { type: 'application/json' }));
    form.append('paper', paper, paper.name);
    return this.http.post<{ waiting: boolean }>(`${this.base}/${id}/reception/paper`, form).pipe(map(a => a.waiting));
  }
  answerRetention(ask: string, what: 'confirm' | 'refuse' | 'withdraw', reason: string | null): Observable<void> {
    return this.http.post<void>(`${this.base}/reception/${ask}/${what}`, { reason });
  }
  /** T431: what the company says of a release without its paper. */
  releasePoints(id: string): Observable<ControlPoint[]> {
    return this.http.get<ControlPoint[]>(`${this.base}/${id}/reception/points`);
  }
  amend(id: string, r: AmendmentRequest): Observable<{ id: string }> { return this.http.post<{ id: string }>(`${this.base}/${id}/amendments`, r); }
  statement(id: string): Observable<Blob> { return this.http.get(`${this.base}/${id}/statement.pdf`, { responseType: 'blob' }); }
  preview(id: string, lines: Qty[], end = ''): Observable<Preview> { return this.http.post<Preview>(`${this.base}/${id}/attachments/preview`, lines, { params: end ? { end } : {} }); }
  open(id: string, r: { periodEnd: string; note: string | null; lines: Qty[] }): Observable<{ id: string }> {
    return this.http.post<{ id: string }>(`${this.base}/${id}/attachments`, { ...r, version: null });
  }
  changeAttachment(aid: string, r: { periodEnd: string; note: string | null; lines: Qty[]; version: number }): Observable<void> {
    return this.http.put<void>(`${this.base}/attachments/${aid}`, r);
  }
  validate(aid: string, version: number, reason: string | null = null): Observable<{ warnings: string[]; waiting?: boolean }> {
    return this.http.post<{ warnings: string[] }>(`${this.base}/attachments/${aid}/validate`, { reason }, { params: { version } });
  }
  abandon(aid: string, version: number): Observable<void> { return this.http.delete<void>(`${this.base}/attachments/${aid}`, { params: { version } }); }
  previewOpening(id: string, r: OpeningRequest): Observable<OpeningPreview> { return this.http.post<OpeningPreview>(`${this.base}/${id}/opening/preview`, r); }
  saveOpening(id: string, r: OpeningRequest): Observable<void> { return this.http.put<void>(`${this.base}/${id}/opening`, r); }
  removeOpening(id: string, version: number): Observable<void> { return this.http.delete<void>(`${this.base}/${id}/opening`, { params: { version } }); }
  candidates(id: string): Observable<Candidate[]> { return this.http.get<Candidate[]>(`${this.base}/${id}/candidates`); }
  link(id: string, r: { source: string; refId: string; unitPrice: number | null; note: string | null }): Observable<{ id: string }> {
    return this.http.post<{ id: string }>(`${this.base}/${id}/charges`, r);
  }
  decide(cid: string, r: { decision: Decision; unitPrice: number | null; note: string | null; version: number }): Observable<void> {
    return this.http.put<void>(`${this.base}/charges/${cid}`, r);
  }
  /** Links all that needs no question. */
  linkReady(id: string): Observable<{ linked: number }> { return this.http.post<{ linked: number }>(`${this.base}/${id}/charges/ready`, {}); }
  unlink(cid: string, version: number): Observable<void> { return this.http.delete<void>(`${this.base}/charges/${cid}`, { params: { version } }); }
  advance(id: string): Observable<AdvancePage> { return this.http.get<AdvancePage>(`${this.base}/${id}/advance`); }
  changeAdvance(id: string, r: { way: AdvanceWay; share: number | null; fixed: number | null; reason: string | null; version: number }): Observable<void> {
    return this.http.put<void>(`${this.base}/${id}/advance`, r);
  }
  sayAdvance(aid: string, r: { amount: number | null; reason: string | null }): Observable<void> { return this.http.put<void>(`${this.base}/attachments/${aid}/advance`, r); }
  /** T42: what is missing before he works. */
  ready(id: string): Observable<ReadyPage> { return this.http.get<ReadyPage>(`${this.base}/${id}/proofs/ready`); }
  proofs(id: string): Observable<Proofs> { return this.http.get<Proofs>(`${this.base}/${id}/proofs`); }
  evidence(id: string): Observable<Evidence[]> { return this.http.get<Evidence[]>(`${this.base}/${id}/evidence`); }
  invoices(id: string): Observable<InvoiceBoard> { return this.http.get<InvoiceBoard>(`${this.base}/${id}/invoices`); }
  saveProofs(id: string, r: ProofsRequest): Observable<void> { return this.http.put<void>(`${this.base}/${id}/proofs`, r); }
  sign(id: string, signedOn: string, version: number, reason: string | null = null): Observable<void> { return this.http.post<void>(`${this.base}/${id}/proofs/sign`, { signedOn, version, reason }); }
  unsign(id: string, reason: string, version: number): Observable<void> { return this.http.post<void>(`${this.base}/${id}/proofs/unsign`, { reason, version }); }
  proofFile(id: string, paper: 'CONTRACT' | 'APPROVAL', file: File): Observable<void> {
    const f = new FormData();
    f.append('file', file);
    return this.http.post<void>(`${this.base}/${id}/proofs/file`, f, { params: { paper } });
  }
}

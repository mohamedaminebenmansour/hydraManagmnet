import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { Observable, Subject, catchError, debounceTime, distinctUntilChanged, forkJoin, map, merge, of, switchMap, tap, throwError } from 'rxjs';
import { CashMovement } from '@app/core/models/cash.model';
import { localDay, payProblem } from '@app/core/models/payable.model';
import { PayChoiceState } from '@app/core/models/voucher.model';
import { CashService } from '@app/core/services/cash.service';
import { ProjectService } from '@app/core/services/project.service';
import { VoucherService } from '@app/core/services/voucher.service';
import { dayOfNow } from '@app/shared/forms/day-of-now';
import { DraftExtra, OpenInvoice, OperationApi, OperationBody, OperationKind, OperationResult, Prepared, Preview, USUAL_RULE, WithheldChoice } from './operation.api';

/** Where the form was opened from. `factureId`: « Payer » of an invoice, the choice Payer/Encaisser is then already made. */
export interface OperationStart {
  kind?: OperationKind; partyId?: string | null; factureId?: string | null; projectId?: string | null;
  fromPotId?: string | null; toPotId?: string | null; amount?: number | null; label?: string | null; editId?: string | null;
  /** T25 (CB8): « ADVANCE » opens a payment as an advance to justify, or a receipt as money given back. */
  moneyKind?: string | null;
  forPartyId?: string | null;
  /** T37 A6: a cancelled or reversed payment to do again, with its values. */
  redoId?: string | null;
}

export type Problems = Partial<Record<'amount' | 'from' | 'to' | 'project' | 'date' | 'variance' | 'noInvoice' | 'mode' | 'party' | 'withheld', string>>;
const NOTHING: Preview = { lines: [], canSend: true, canPost: true };
const same = (a: number, b: number) => Math.round(a * 1000) === Math.round(b * 1000);

/**
 * What is written in the form, and what HYDRA adds to it. The rule of the sure value (FRONT-COMPONENTS.md §3): a value of a
 * document is written; a habit is written with its origin; what the person typed is never replaced.
 */
@Injectable()
export class OperationState {
  private readonly api = inject(OperationApi);
  private readonly cash = inject(CashService);
  private readonly vouchers = inject(VoucherService);

  readonly kind = signal<OperationKind>('OUT');
  readonly amount = signal<number | null>(null);
  readonly badAmount = signal(false);
  readonly date = dayOfNow();
  readonly from = signal<string | null>(null);
  readonly to = signal<string | null>(null);
  readonly accountOrigin = signal<string | null>(null);
  readonly project = signal<string | null>(null);
  readonly projectOrigin = signal<string | null>(null);
  readonly party = signal<{ id: string; name: string; type: string } | null>(null);
  readonly invoice = signal<OpenInvoice | null>(null);
  readonly openInvoices = signal<OpenInvoice[]>([]);
  readonly label = signal('');
  readonly pay = signal<PayChoiceState | null>(null);
  /** T432: this company writes its bon by hand, its number and its photo are asked with the payment. */
  readonly ownBon = computed(() => this.kind() === 'OUT' && !!this.pay()?.own);
  readonly usualMode = signal<string | null>(null);
  readonly paymentRef = signal('');
  readonly claimed = signal<number | null>(null);
  readonly variance = signal('');
  readonly noInvoice = signal('');
  readonly nature = signal('');
  /** T37 A4: the supplier's delivery notes, separated by a comma. */
  readonly deliveries = signal('');
  readonly moneyKind = signal('REAL');
  readonly invoiceRef = signal('');
  readonly voucherNo = signal('');
  readonly note = signal('');
  readonly bc = signal<string | null>(null);
  readonly file = signal<File | null>(null);
  /** ST16 « Pour qui ? »: a subcontractor of the chantier, or null for us. Offered only when the chantier has subcontractors. */
  readonly forParty = signal<string | null>(null);
  readonly forOptions = signal<{ id: string; label: string }[]>([]);

  /** T101: what the payer decided about the tax to keep; the server calculates. */
  readonly withheld = signal<WithheldChoice>(USUAL_RULE);

  readonly replaces = signal<string | null>(null);
  readonly refusal = signal<string | null>(null);
  readonly redoes = signal<string | null>(null);
  /** The cancelled bon that the new one will replace. */
  readonly redone = signal<{ number: string; amount: number; reason: string } | null>(null);
  /** True once the person changed something: closing then asks. */
  readonly dirty = signal(false);
  readonly tried = signal(false);
  readonly preview = signal<Preview>(NOTHING);
  readonly checking = signal(false);
  /** T325: the same question again, because the box changed and not the form. */
  private readonly again = new Subject<void>();
  recheck(): void { this.again.next(); }
  readonly controlReason = signal('');
  readonly suggestions = signal<string[]>([]);
  readonly loadFailed = signal<string | null>(null);
  readonly pots = computed(() => this.cash.pots().filter(p => p.active !== false));
  /** Nothing usual with this person: what leaves the bank is a transfer, what leaves a box is cash (T200). Before, the bank proposed cash, then warned of too much cash. */
  readonly firstMode = computed(() => {
    const type = this.pots().find(p => p.id === this.from())?.type;
    return this.usualMode() ?? (type === 'BANK' ? 'VIREMENT' : type === 'PROJECT' || type === 'COMPANY' ? 'ESPECE' : null);
  });
  readonly sites = signal<{ id: string; name: string }[]>([]);

  private key = crypto.randomUUID();
  private prepared: Prepared | null = null;
  private autoLabel = '';

  /** T25 (CB8): a payment given as an advance to justify: not a cost, followed per person in « Avances ouvertes ». */
  readonly advance = computed(() => this.kind() === 'OUT' && this.moneyKind() === 'ADVANCE');
  private readonly bare = computed(() => this.kind() === 'OUT' && !this.advance() && !this.invoice());
  /** BL2: materials and machine days are proved by a delivery note: its number, or why there is none. */
  readonly needsDelivery = computed(() => this.bare() && ['MATERIEL', 'LOCATION'].includes(this.nature()));
  readonly asksDelivery = computed(() => this.needsDelivery() || this.bare() && this.party()?.type === 'SUPPLIER');
  readonly noDelivery = computed(() => this.needsDelivery() && !this.deliveries().trim());
  readonly needsReason = computed(() => this.noDelivery() || this.bare() && this.party()?.type === 'SUPPLIER');
  /** T57 (PS5): nothing explains this payment yet and no other field asks why. One click on a reason, never required. */
  readonly mayExplain = computed(() => this.bare() && !this.needsReason() && !!this.preview().noSource);
  /** T101: the tax to keep on this payment; the last answer stays shown while the next one is on its way. */
  readonly tax = computed(() => this.kind() === 'OUT' && this.amount() ? this.preview().withholding ?? null : null);
  /** The money that leaves the account. */
  readonly net = computed(() => this.tax() && !this.checking() ? this.tax()!.net : this.amount());
  readonly hasVariance = computed(() => this.claimed() != null && this.amount() != null && !same(this.claimed()!, this.amount()!));

  /** What is missing, field by field. Shown after the first try only: nobody is told off before typing. */
  readonly problems = computed<Problems>(() => {
    const p: Problems = {};
    const kind = this.kind();
    if (this.badAmount()) p.amount = 'Écrivez un montant comme 1250,500 (trois décimales au plus).';
    else p.amount = payProblem(this.amount(), this.invoice()?.leftToPay ?? Infinity, 'asked below') ?? undefined;
    if (!p.amount) delete p.amount;
    if (kind !== 'IN' && !this.from()) p.from = kind === 'OUT' ? 'Choisissez le compte qui paie.' : 'Choisissez le compte de départ.';
    if (kind !== 'OUT' && !this.to()) p.to = 'Choisissez le compte qui reçoit.';
    else if (kind === 'TRANSFER' && this.from() === this.to()) p.to = 'Choisissez un autre compte que celui de départ.';
    if (kind === 'OUT' && !this.project()) p.project = 'Choisissez le chantier, ou « Siège » pour un frais de bureau ou un impôt.';
    if (!this.date()) p.date = 'Indiquez la date.';
    if (kind === 'OUT' && this.hasVariance() && !this.variance().trim()) p.variance = "Expliquez l'écart avec le montant demandé.";
    if (this.needsReason() && !this.noInvoice().trim()) p.noInvoice = this.noDelivery()
      ? 'Donnez le numéro du bon de livraison, ou expliquez pourquoi il n\'y en a pas.' : 'Expliquez pourquoi il n\'y a pas de facture.';
    if (kind === 'OUT' && this.withheld().amount != null && !this.withheld().reason?.trim()) p.withheld = 'Expliquez pourquoi la retenue est différente du calcul.';
    if (this.advance() && !this.party()) p.party = 'Une avance a un bénéficiaire : choisissez la personne.';
    if (kind === 'OUT') {
      const problem = this.pay() ? this.pay()!.problem : 'Choisissez le mode de paiement.';
      if (problem) p.mode = problem;
    }
    return p;
  });

  constructor() {
    this.cash.loadPots(true).pipe(takeUntilDestroyed()).subscribe();
    inject(ProjectService).moneyCarriers().pipe(catchError(() => of([])), takeUntilDestroyed()).subscribe(list => this.sites.set(list));

    // A box belongs to one chantier: that chantier is sure, not guessed.
    effect(() => {
      const box = this.pots().find(p => p.id === (this.kind() === 'IN' ? this.to() : this.from()));
      if (box?.projectId && this.kind() !== 'TRANSFER' && !untracked(this.project)) {
        this.project.set(box.projectId);
        this.projectOrigin.set('Chantier de cette caisse');
      }
    });

    const asked = computed(() => JSON.stringify({
      kind: this.kind(), amount: this.amount(), fromPotId: this.from(), toPotId: this.to(), projectId: this.project(), partyId: this.party()?.id ?? null,
      factureId: this.invoice()?.id ?? null, nature: this.nature(), paymentMode: this.pay()?.kind ?? null, paymentRef: this.pay()?.reference || null, voucherNo: this.kind() === 'OUT' ? this.voucherNo().trim() || null : null, replaces: this.replaces(), date: this.date(),
      forPartyId: this.kind() === 'OUT' ? this.forParty() : null, deliveryRefs: this.asksDelivery() ? this.deliveries().trim() : null,
      moneyKind: this.advance() || this.kind() === 'IN' && this.moneyKind() !== 'REAL' ? this.moneyKind() : null, bcId: this.kind() === 'OUT' ? this.bc() : null,
      ...(this.kind() === 'OUT' && (({ ruleId, none, amount }) => ({ withholdingRule: ruleId, withholdingNone: none ? 'true' : null, withholdingAmount: amount }))(this.withheld())),
      paper: this.file() ? 'true' : null, explained: this.noInvoice().trim() ? 'true' : null,
    }));
    merge(toObservable(asked).pipe(distinctUntilChanged()), this.again.pipe(map(() => asked()))).pipe(
      tap(() => this.checking.set(true)), debounceTime(300),
      switchMap(text => this.api.check(JSON.parse(text)).pipe(catchError(() => of(null)))),
      takeUntilDestroyed(),
    ).subscribe(p => {
      this.checking.set(false);
      // No answer: the form still works, and the server checks everything again when it receives it.
      this.preview.set(p ?? { ...NOTHING, lines: [{ level: 'WARN', icon: 'info', text: "Aperçu indisponible. Le contrôle se fera à l'envoi." }] });
    });

    // « Pour qui ? » follows the chantier: its subcontractors only, never the one being paid.
    toObservable(computed(() => this.kind() === 'OUT' ? this.project() : null)).pipe(
      distinctUntilChanged(),
      switchMap(site => site ? this.api.forWhom(site).pipe(catchError(() => of([]))) : of([])),
      takeUntilDestroyed(),
    ).subscribe(list => {
      this.forOptions.set(list);
      if (this.forParty() && !list.some(o => o.id === this.forParty())) this.forParty.set(null);
    });

    const words = computed(() => JSON.stringify([this.kind(), this.invoice() || this.kind() === 'TRANSFER' ? null : this.label().trim(), this.party()?.id ?? null, this.project()]));
    toObservable(words).pipe(
      debounceTime(250), distinctUntilChanged(),
      switchMap(text => {
        const [kind, q, party, site] = JSON.parse(text) as [OperationKind, string | null, string | null, string | null];
        return q === null || (q.length < 2 && !party) ? of([]) : this.api.labels(kind, q, party, site).pipe(catchError(() => of([])));
      }),
      takeUntilDestroyed(),
    ).subscribe(list => this.suggestions.set(list.filter(s => s !== this.label())));
  }

  open(s: OperationStart): void {
    if (s.redoId) return this.redo(s.redoId);
    if (s.editId) return this.edit(s.editId);
    this.kind.set(s.kind ?? 'OUT');
    this.amount.set(s.amount ?? null);
    this.from.set(s.fromPotId || null);
    this.to.set(s.toPotId || null);
    this.project.set(s.projectId || null);
    this.forParty.set(s.forPartyId || null);
    this.label.set(s.label ?? '');
    this.moneyKind.set(s.moneyKind === 'ADVANCE' ? 'ADVANCE' : 'REAL');
    this.prepare(s.partyId ?? null, s.factureId ?? null);
  }

  /** CB8: an advance has no invoice (« Une facture se paie, elle ne s'avance pas »). */
  setMoneyKind(kind: string): void {
    this.moneyKind.set(kind);
    if (this.advance()) this.dropInvoice();
    this.dirty.set(true);
  }

  setKind(kind: OperationKind): void {
    if (kind === this.kind()) return;
    // The account stays on its side: « Payer depuis » and « Transférer depuis » are the same question.
    if (kind === 'IN') { this.to.set(this.to() ?? this.from()); this.from.set(null); }
    else if (this.kind() === 'IN') { this.from.set(this.to()); this.to.set(null); }
    else if (kind === 'OUT') this.to.set(null);
    this.kind.set(kind);
    this.tried.set(false);
    this.preview.set(NOTHING);
    if (kind !== 'OUT') this.dropInvoice();
    this.prepare(this.party()?.id ?? null, null);
  }

  /** A third party was chosen, or an invoice (which brings its third party), or nothing. */
  choose(partyId: string | null, factureId: string | null): void {
    this.dropInvoice();
    this.withheld.set(USUAL_RULE);
    if (!partyId) { this.party.set(null); this.openInvoices.set([]); this.usualMode.set(null); return; }
    this.prepare(partyId, factureId);
  }

  dropInvoice(): void {
    const left = this.invoice();
    if (!left) return;
    this.invoice.set(null);
    this.bc.set(null);
    if (this.amount() != null && same(this.amount()!, left.leftToPay)) this.amount.set(null);
    if (this.project() === left.projectId) { this.project.set(null); this.projectOrigin.set(null); }
    if (this.label() === this.autoLabel) this.label.set('');
  }

  /** The wording follows the amount: the whole rest, or one more part. Never once the person wrote their own. */
  followAmount(): void {
    const p = this.prepared;
    if (!this.invoice() || !p?.label || !p.partLabel || (this.label() && this.label() !== this.autoLabel)) return;
    this.autoLabel = this.amount() == null || same(this.amount()!, this.invoice()!.leftToPay) ? p.label : p.partLabel;
    this.label.set(this.autoLabel);
  }

  setAccount(side: 'from' | 'to', id: string | null): void {
    this[side].set(id);
    this.accountOrigin.set(null);
    if (this.projectOrigin() === 'Chantier de cette caisse') { this.project.set(null); this.projectOrigin.set(null); }
  }

  setProject(id: string | null): void {
    this.project.set(id);
    this.projectOrigin.set(null);
    this.bc.set(null);
  }

  send(send: boolean): Observable<OperationResult> { return this.api.save(this.body(send)); }

  body(send: boolean): OperationBody {
    const out = this.kind() === 'OUT';
    const text = (s: string) => s.trim() || null;
    const site = this.kind() === 'TRANSFER' ? null : this.project();
    return {
      key: this.key, kind: this.kind(), send, replaces: this.replaces(), amount: this.amount()!, date: this.date(),
      fromPotId: this.kind() === 'IN' ? null : this.from(), toPotId: out ? null : this.to(), projectId: site,
      partyId: this.kind() === 'TRANSFER' ? null : this.party()?.id ?? null, factureId: out && !this.advance() ? this.invoice()?.id ?? null : null, bcId: out ? this.bc() : null,
      label: text(this.label()) ?? this.transferLabel(), note: text(this.note()),
      claimedAmount: out ? this.claimed() : null, varianceReason: out && this.hasVariance() ? text(this.variance()) : null,
      noInvoiceReason: this.needsReason() || this.mayExplain() ? text(this.noInvoice()) : null,
      nature: this.nature() || null, moneyKind: this.kind() === 'IN' || this.advance() ? this.moneyKind() : null, invoiceRef: text(this.invoiceRef()),
      voucherNo: text(this.voucherNo()), paymentMode: this.pay()?.kind ?? null, paymentRef: this.pay()?.reference || null,
      mode: out ? this.pay()?.choice ?? null : null,
      forPartyId: out && this.forParty() !== this.party()?.id ? this.forParty() : null,
      deliveryRefs: this.asksDelivery() ? text(this.deliveries()) : null, redoes: out ? this.redoes() : null,
      withholding: out && !this.advance() ? this.withheld() : null,
      controlReason: out && this.preview().points?.length ? text(this.controlReason()) : null, paper: out && this.file() ? true : null,
    };
  }

  /** Nobody types the wording of a transfer: its two accounts say it all. */
  private transferLabel(): string | null {
    const name = (id: string | null) => this.pots().find(p => p.id === id)?.name ?? '';
    return this.kind() === 'TRANSFER' ? `Transfert ${name(this.from())} vers ${name(this.to())}`.slice(0, 120) : null;
  }

  private prepare(partyId: string | null, factureId: string | null): void {
    this.api.prepare(this.kind(), this.kind() === 'TRANSFER' ? null : partyId, factureId).subscribe({
      next: p => this.fill(p),
      error: err => { if (factureId || partyId) this.loadFailed.set(err?.error?.message ?? 'Impossible de préparer cette opération.'); },
    });
  }

  private fill(p: Prepared): void {
    this.prepared = p;
    const side = this.kind() === 'IN' ? this.to : this.from;
    if (p.accountId && !side()) { side.set(p.accountId); this.accountOrigin.set(p.accountOrigin); }
    else if (p.onlyAccountId && !side()) { side.set(p.onlyAccountId); this.accountOrigin.set('Le seul compte qui a de l\'argent'); }
    this.party.set(p.partyId ? { id: p.partyId, name: p.partyName ?? '', type: p.partyType ?? 'OTHER' } : null);
    this.openInvoices.set(p.openInvoices);
    this.usualMode.set(p.paymentMode ?? (p.invoice ? 'VIREMENT' : null));
    if (!p.invoice) return;
    this.invoice.set(p.invoice);
    this.project.set(p.projectId);
    this.projectOrigin.set('Chantier de la facture');
    this.bc.set(p.bcId);
    if (!this.replaces() && !this.redoes() || this.amount() == null) this.amount.set(p.amount);
    this.followAmount();
  }

  private edit(id: string): void {
    this.cash.getMovement(id).subscribe(m => {
      if (!m) return this.loadFailed.set('Opération introuvable.');
      if (m.status !== 'DRAFT' || m.processInstanceId) return this.loadFailed.set('Cette opération ne se modifie plus.');
      this.api.draft(id).pipe(catchError(() => of(null))).subscribe(x => {
        this.refusal.set(x?.refusal ?? null);
        this.replaces.set(m.id);
        this.copy(m, !!x?.refusal);
        this.rest(m, x);
      });
    });
  }

  /** T37 A6: same values, dated today. The old payment is read again: it may have been done again meanwhile. */
  private redo(id: string): void {
    forkJoin({ m: this.cash.getMovement(id), card: this.vouchers.card(id).pipe(catchError(err => err?.status === 404 ? of(null) : throwError(() => err))), x: this.api.draft(id) }).subscribe({
      next: ({ m, card, x }) => {
        if (m && !card) {   // T459: a ticket of a relevé has no bon; its payment is reversed, and its photo follows
          if (m.status !== 'VOID' && !m.reversedById) return this.loadFailed.set('Ce paiement est encore valable : il ne se refait pas.');
          this.redoes.set(id);
          this.redone.set({ number: m.number ?? '', amount: m.amount, reason: 'ticket à corriger' });
          this.copy(m, true);
          this.rest(m, x);
          if (!this.noInvoice() && !x?.factureId) this.noInvoice.set('Ticket de caisse : sa photo est reprise');
          return;
        }
        if (!card) return this.loadFailed.set('Opération introuvable.');
        if (!m || !card.links?.cancelledFor) return this.loadFailed.set(card.links?.replacedBy
          ? `Ce paiement est déjà refait : voir le bon ${card.links.replacedBy.number}.` : 'Ce paiement est encore valable : il ne se refait pas.');
        this.redoes.set(id);
        this.redone.set({ number: card.number, amount: m.amount, reason: card.links.cancelledFor });
        this.copy(m, true);
        this.rest(m, x);
      },
      error: err => this.loadFailed.set(err?.error?.message ?? 'Impossible de relire ce paiement.'),
    });
  }

  private rest(m: CashMovement, x: DraftExtra | null): void {
    this.noInvoice.set(x?.noInvoiceReason ?? '');
    this.forParty.set(x?.forPartyId ?? null);
    this.deliveries.set(x?.deliveryRefs ?? '');
    const w = x?.withheld;
    if (w) {   // the form speaks of what is settled: the money that left and the tax kept
      this.amount.set(Math.round((m.amount + w.amount) * 1000) / 1000);
      this.withheld.set({ ruleId: w.ruleId, none: false, amount: same(w.amount, w.expected) ? null : w.amount, reason: w.reason });
    }
    this.prepare(m.partyId ?? null, x?.factureId ?? null);
    if (!x?.factureId) this.bc.set(x?.bcId ?? null);
  }

  private copy(m: CashMovement, again: boolean): void {
    this.kind.set(m.movementType);
    this.amount.set(m.amount);
    // A payment sent again is a request of today; a draft keeps its day.
    this.date.set(again ? localDay(new Date()) : String(m.movementDate).slice(0, 10));
    this.from.set(m.fromPotId ?? null);
    this.to.set(m.toPotId ?? null);
    this.project.set(m.projectId ?? null);
    this.label.set(m.label ?? '');
    this.note.set(m.note ?? '');
    this.usualMode.set(m.paymentMode ?? null);
    this.paymentRef.set(m.paymentRef ?? '');
    this.voucherNo.set(m.voucherNo ?? '');
    this.nature.set(m.nature ?? '');
    this.invoiceRef.set(m.invoiceRef ?? '');
    this.moneyKind.set(m.moneyKind ?? 'REAL');
    if (m.claimedAmount != null && !same(m.claimedAmount, m.amount)) this.claimed.set(m.claimedAmount);
    this.variance.set(m.varianceReason ?? '');
  }
}

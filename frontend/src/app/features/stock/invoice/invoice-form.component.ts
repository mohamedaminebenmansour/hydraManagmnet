import { ChangeDetectionStrategy, Component, ElementRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dayOfNow } from '@app/shared/forms/day-of-now';
import { toObservable, toSignal, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpClient } from '@angular/common/http';
import { MessageService } from 'primeng/api';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Observable, Subject, catchError, debounceTime, map, of, switchMap, tap } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { serverMessage } from '@app/core/services/bank.service';
import { AcceptBody, SiteEntry } from '@app/core/models/site-entry.model';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { PartyService } from '@app/core/services/party.service';
import { ProjectService } from '@app/core/services/project.service';
import { BcRow, PurchaseService } from '@app/core/services/purchase.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { SupplierPickComponent, dueDay } from '@app/shared/party/supplier-pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { Facture } from '@app/core/models/stock.model';
import { linesAgain, taxesAgain } from './invoice-again';
import { LineDraft, ROUNDING, factureMissing, isFilled, linesOf, sumOf } from './invoice-line';
import { InvoiceLinesComponent } from './invoice-lines.component';
import { emptyVat, isWritten, taxProblem, toSend, totalTaxes, TaxDraft } from './invoice-taxes';
import { InvoiceTaxesComponent } from './invoice-taxes.component';
import { SubAnswer, SubAnswerApi, SubQuestion, firstAnswer } from './sub-answer.api';
import { SubAnswerComponent } from './sub-answer.component';
import { MatchApi } from './match.api';

interface Named { id: string; name: string }
type Field = 'why' | 'project' | 'supplier' | 'reference' | 'ht' | 'taxes' | 'withheld' | 'lines';
/** Each thing that can be missing: its field, and what to do. */
const MISSING: Record<string, [Field, string]> = {
  'le projet': ['project', 'Choisissez le chantier.'], 'le fournisseur': ['supplier', 'Choisissez le fournisseur.'],
  'le numéro de la facture': ['reference', 'Recopiez le numéro écrit sur la facture.'], 'le montant': ['ht', 'Recopiez le total HT de la facture.'],
};
const round = (n: number) => Math.round(n * 1000) / 1000;
const UNREADABLE = 'Montant illisible. Exemple : 1 250,500.';

/**
 * T23 (D157): the invoice of a supplier, copied from the paper. Choosing the order fills the supplier, the chantier and what was
 * received and is not invoiced yet. The total before tax is never filled by HYDRA: the paper says it, the lines are compared with it.
 */
@Component({
  selector: 'app-invoice-form',
  imports: [DateInputComponent, RouterLink, ButtonComponent, FieldComponent, FileInputComponent, IconComponent, InvoiceLinesComponent, InvoiceTaxesComponent, MoneyInputComponent, PickComponent, SubAnswerComponent, SupplierPickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(input)': 'dirty.set(true)', '[class.beside]': '!!from()' },
  templateUrl: './invoice-form.component.html',
  styleUrl: './invoice-form.component.scss',
})
export class InvoiceFormComponent {
  /** Id of the new draft. */
  readonly done = output<string>();
  /** T148: the photographed paper this invoice is copied from, and the supplier its words point to. */
  readonly from = input<{ entry: SiteEntry; supplierId: string | null } | null>(null);
  /** T459: the wrong invoice that this one replaces. */
  readonly corrects = input<Facture | null>(null);
  protected readonly why = signal('');
  readonly dirty = signal(false);

  private readonly purchase = inject(PurchaseService);
  private readonly match = inject(MatchApi);
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  private readonly entries = inject(SiteEntryService);
  private readonly parties = inject(PartyService);
  private readonly auth = inject(AuthService);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** Without one of these rights the directory is closed: the supplier then comes from the order. */
  protected readonly seesParties = this.auth.can(PERM.CASH_READ) || this.auth.can(PERM.INVOICE_WRITE);
  protected readonly seesOrders = this.auth.can(PERM.PURCHASE_READ);

  protected readonly order = signal<Named | null>(null);
  protected readonly supplier = signal<Named | null>(null);
  protected readonly projectId = signal<string | null>(null);
  protected readonly reference = signal('');
  protected readonly date = dayOfNow();
  protected readonly due = signal('');
  protected readonly ht = signal<number | null>(null);
  /** T93: the TVA first, then what the person adds from the list of the company. */
  protected readonly taxes = signal<TaxDraft[]>([emptyVat(0)]);
  protected readonly withheld = signal<number | null>(null);
  protected readonly unreadable = signal<Partial<Record<Field, boolean>>>({});
  protected readonly notes = signal('');
  protected readonly file = signal<File | null>(null);
  protected readonly lines = signal<LineDraft[]>([]);
  protected readonly linesFailed = signal(false);

  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly refused = signal('');
  /** The invoice already entered with this number (FACTURE_DUPLICATE). */
  protected readonly existing = signal<string | null>(null);

  private readonly sites = toSignal(inject(ProjectService).moneyCarriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly siteOptions = computed<PickOption[]>(() => this.sites().map(p => ({ id: p.id, label: p.name, icon: 'site' })));
  protected readonly siteName = computed(() => this.sites().find(p => p.id === this.projectId())?.name ?? this.from()?.entry.projectName ?? '');
  /** T92: the usual terms of the supplier are proposed, never imposed. */
  private readonly party = computed(() => this.parties.parties().find(p => p.id === this.supplier()?.id));
  protected readonly usualDue = computed(() => dueDay(this.date(), this.party()));
  protected readonly usualTva = computed(() => this.party()?.usualTva);

  private readonly orderText = new Subject<string>();
  private orders: BcRow[] = [];
  protected readonly orderBusy = signal(false);
  protected readonly orderOptions = signal<PickOption[]>([]);

  protected readonly money = moneyText;
  protected readonly ttc = computed(() => round((this.ht() ?? 0) + totalTaxes(this.taxes())));
  /** T124: said now, because a draft keeps its date. The reason, when the company asks one, comes at the validation. */
  protected readonly monthSaid = toSignal(toObservable(computed(() => ({ site: this.projectId(), day: this.date(), ttc: this.ttc() }))).pipe(
    debounceTime(300),
    switchMap(a => a.site && a.day ? this.match.month(a.site, a.day, a.ttc).pipe(catchError(() => of([]))) : of([])),
    map(all => all[0]?.text ?? '')), { initialValue: '' });
  /** T155: this supplier has a subcontract on this chantier: the invoice joins his situations, HYDRA proposes which ones until a person answers. */
  private readonly work = inject(SubAnswerApi);
  protected readonly answered = signal(false);
  private asked: string | null | undefined;
  protected readonly answer = signal<SubAnswer>({ situations: [], other: false });
  protected readonly question = toSignal(toObservable(computed(() => ({ site: this.projectId(), party: this.supplier()?.id, order: this.order()?.id, ttc: this.ttc() }))).pipe(
    debounceTime(300),
    switchMap(a => a.site && a.party && !a.order ? this.work.ask(a.site, a.party, a.ttc).pipe(catchError(() => of(null))) : of(null)),
    map(q => q?.contractId ? q : null),
    tap(q => {
      if (q?.contractId !== this.asked) this.answered.set(false);
      this.asked = q?.contractId;
      if (q && !this.answered()) this.answer.set(firstAnswer(q));
    })), { initialValue: null as SubQuestion | null });
  protected readonly written = computed(() => this.taxes().filter(isWritten));
  protected readonly net = computed(() => round(this.ttc() - (this.withheld() ?? 0)));
  protected readonly filled = computed(() => this.lines().filter(isFilled));
  protected readonly sum = computed(() => sumOf(this.lines()));
  /** Between the paper and its lines; null while one of them is not known. */
  protected readonly gap = computed(() => this.sum() == null || this.ht() == null ? null : round(Math.abs(this.ht()! - this.sum()!)));
  protected readonly gapCounts = computed(() => (this.gap() ?? 0) > ROUNDING);

  /** What stops the saving. A draft cannot be changed later, so what the validation needs is asked here. */
  private readonly problems = computed(() => {
    const p: Partial<Record<Field, string>> = {};
    const bad = this.unreadable();
    const missing = factureMissing({ projectId: this.projectId(), supplierId: this.supplier()?.id ?? null, bcId: this.order()?.id ?? null, reference: this.reference(), ttc: this.ttc() });
    for (const m of missing) p[MISSING[m][0]] = MISSING[m][1];
    if (this.corrects() && this.why().trim().length < 3) p.why = 'Écrivez ce qui était faux.';
    const half = this.lines().find(l => !l.from && !isFilled(l) && (l.description.trim() || l.qty || l.unitPrice));
    if (half) p.lines = half.description.trim() ? `Indiquez la quantité de « ${half.description.trim()} », ou retirez la ligne.` : 'Une ligne n\'a pas de désignation : écrivez-la, ou retirez la ligne.';
    if (this.ttc() > 0 && this.net() <= 0) p.withheld = 'La retenue doit être plus petite que le total TTC.';
    if (this.ht() == null && this.ttc() > 0) p.ht = MISSING['le montant'][1];
    const tax = taxProblem(this.ht(), this.taxes());
    if (tax) p.taxes = tax;
    for (const f of ['ht', 'withheld'] as const) if (bad[f]) p[f] = UNREADABLE;
    return p;
  });
  protected readonly errors = computed(() => this.tried() ? this.problems() : {} as Partial<Record<Field, string>>);

  constructor() {
    // The due date follows the supplier and the day of the invoice until a person writes another one.
    let proposed = '';
    effect(() => {
      const usual = this.usualDue();
      untracked(() => { if (this.due() === proposed) this.due.set(usual); });
      proposed = usual;
    });
    if (this.seesParties) this.parties.loadParties().pipe(takeUntilDestroyed()).subscribe();
    const q = inject(ActivatedRoute).snapshot.queryParamMap;   // « Saisir la facture » from « Sans facture »
    this.projectId.set(q.get('projectId'));
    if (q.get('supplierId')) this.supplier.set({ id: q.get('supplierId')!, name: '' });
    effect(() => {
      const from = this.from();
      if (from) untracked(() => {
        this.projectId.set(from.entry.projectId);
        if (from.supplierId) this.supplier.set({ id: from.supplierId, name: from.entry.partyName ?? '' });
        this.reference.set(from.entry.paperRef ?? '');
      });
    });
    effect(() => { const old = this.corrects(); if (old) untracked(() => this.again(old)); });
    this.orderText.pipe(
      tap(() => this.orderBusy.set(true)), debounceTime(200),
      switchMap(text => this.purchase.searchBcs({
        status: ['CONFIRMED', 'CLOSED'], size: '20', sort: '-date', ...(text.trim() ? { q: text.trim() } : {}), ...(this.projectId() ? { projectId: this.projectId()! } : {}),
      }).pipe(map(p => p.items), catchError(() => of([])))),
      takeUntilDestroyed(),
    ).subscribe(list => {
      this.orderBusy.set(false);
      const supplier = this.supplier()?.id;
      this.orders = list.filter(o => !supplier || o.supplierPartyId === supplier);
      this.orderOptions.set(this.orders.map(o => ({
        id: o.id, label: o.number ?? o.reference ?? 'Sans numéro', icon: 'buy', detail: [o.supplierName, o.projectName].filter(Boolean).join(' · '),
      })));
    });
  }

  /** CF2: everything is as it was; the person changes what is wrong. */
  private again(f: Facture): void {
    this.projectId.set(f.projectId);
    if (f.supplierPartyId) this.supplier.set({ id: f.supplierPartyId, name: f.supplierName ?? '' });
    this.reference.set(f.reference ?? '');
    this.date.set((f.invoiceDate ?? '').slice(0, 10));
    this.due.set((f.dueDate ?? '').slice(0, 10));
    this.ht.set(f.amountHt ?? null);
    this.taxes.set(taxesAgain(f));
    this.withheld.set(f.withheldAmount || null);
    this.notes.set(f.notes ?? '');
    if (!f.bcId) return this.lines.set(linesAgain(f, []));
    this.order.set({ id: f.bcId, name: f.bcReference ?? 'Commande' });
    this.match.toInvoice(f.bcId).pipe(catchError(() => of([]))).subscribe(order => this.lines.set(linesAgain(f, order)));
  }

  protected searchOrder(text: string): void { this.orderText.next(text); }

  /** One choice fills the supplier, the chantier and the lines. The lines of the order before leave. */
  protected setOrder(o: PickOption | null): void {
    this.dirty.set(true);
    this.linesFailed.set(false);
    this.lines.update(all => all.filter(l => !l.from));
    this.order.set(o && { id: o.id, name: o.label });
    const row = this.orders.find(x => x.id === o?.id);
    if (!row) return;
    this.projectId.set(row.projectId);
    if (row.supplierPartyId) this.supplier.set({ id: row.supplierPartyId, name: row.supplierName ?? '' });
    this.loadLines();
  }

  protected loadLines(): void {
    const id = this.order()?.id;
    if (!id) return;
    this.linesFailed.set(false);
    this.match.toInvoice(id).subscribe({
      next: list => { if (this.order()?.id === id) this.lines.update(all => [...linesOf(list), ...all.filter(l => !l.from)]); },
      error: () => { if (this.order()?.id === id) this.linesFailed.set(true); },
    });
  }

  /** An order belongs to one chantier and one supplier: another one drops it. */
  protected setSite(o: PickOption | null): void {
    if (o?.id !== this.projectId() && this.order()) this.setOrder(null);
    this.dirty.set(true);
    this.projectId.set(o?.id ?? null);
  }

  protected setSupplier(o: PickOption | null): void {
    if (o?.id !== this.supplier()?.id && this.order()) this.setOrder(null);
    this.dirty.set(true);
    this.supplier.set(o && { id: o.id, name: o.label });
  }

  protected readable(field: Field, bad: boolean): void { this.unreadable.update(u => ({ ...u, [field]: bad })); }

  protected submit(): void {
    if (this.busy()) return;
    this.tried.set(true);
    this.refused.set('');
    this.existing.set(null);
    if (Object.keys(this.problems()).length) return this.showFirst('[aria-invalid], .bad');
    this.busy.set(true);
    const lines = this.filled();
    const body = {
      projectId: this.projectId(), bcId: this.order()?.id ?? null, supplierPartyId: this.supplier()?.id ?? null, reference: this.reference().trim(),
      invoiceDate: this.date() || null, dueDate: this.due() || null, amountHt: this.ht(), amountTtc: this.ttc(), taxes: toSend(this.ht(), this.taxes()),
      withheldAmount: this.withheld(), notes: this.notes().trim() || null, documentId: null, ...(this.question() ? { sub: this.answer() } : {}),
      lines: lines.length
        ? lines.map(l => ({ ...this.kept(l), bcLineId: l.from?.bcLineId ?? this.kept(l).bcLineId ?? null, description: l.description.trim(), qty: l.qty, uom: l.uom.trim() || 'unité', unitPrice: l.unitPrice }))
        : [{ description: 'Selon facture', qty: 1, uom: 'forfait', unitPrice: this.ht() }],
    };
    const old = this.corrects();
    this.finish(old ? this.purchase.correctFacture(old.id, this.why().trim(), { ...body, blId: old.blId ?? null }).pipe(switchMap(f => this.withPaper(f.id))) : this.from() ? this.become({ invoice: body }) : this.purchase.createFactureOrFail(body).pipe(switchMap(f => this.withPaper(f.id))));
  }

  /** What a line of the corrected invoice pointed to, while its order stays the same. */
  private kept(l: LineDraft): Partial<NonNullable<LineDraft['kept']>> {
    return l.kept && this.order()?.id === (this.corrects()?.bcId ?? undefined) ? l.kept : {};
  }

  /** T437: the invoice first, then its paper with the right of the invoice (T362): who enters invoices does not always write in the folders. A paper that fails loses nothing that was typed. */
  private withPaper(id: string): Observable<string> {
    const file = this.file();
    if (!file) return of(id);
    const form = new FormData();
    form.append('file', file, file.name);
    return this.http.post(`/api/factures/${id}/file`, form).pipe(map(() => id), catchError(err => {
      this.msgs.add({ severity: 'warn', summary: 'Facture enregistrée, sans son papier', detail: serverMessage(err, 'Joignez-le sur cette page.'), life: 10000 });
      return of(id);
    }));
  }

  /** « Joindre ce papier à cette facture » (PA5): the photo joins the invoice typed before. */
  protected join(id: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.finish(this.become({ factureId: id }));
  }

  /** The invoice, its link with the paper and the decision are written together by the server. */
  private become(paper: AcceptBody['paper']): Observable<string> {
    return this.entries.accept(this.from()!.entry.id, { paper }).pipe(map(d => d.entry.factureId!));
  }

  private finish(call: Observable<string>): void {
    call.subscribe({
      next: id => { this.busy.set(false); this.dirty.set(false); this.done.emit(id); },
      error: err => {
        this.existing.set(err?.error?.existingId ?? null);
        this.refuse(serverMessage(err, "La facture n'a pas pu être enregistrée. Réessayez."));
      },
    });
  }

  private refuse(text: string): void { this.busy.set(false); this.refused.set(text); this.showFirst('.refused'); }

  private showFirst(css: string): void {
    setTimeout(() => {
      const el = this.host.nativeElement.querySelector<HTMLElement>(css);
      el?.scrollIntoView({ block: 'center' });
      el?.focus({ preventScroll: true });
    });
  }
}

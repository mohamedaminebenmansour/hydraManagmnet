import { ChangeDetectionStrategy, Component, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable, catchError, debounceTime, distinctUntilChanged, firstValueFrom, map, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { PartyService } from '@app/core/services/party.service';
import { ProjectService } from '@app/core/services/project.service';
import { StockService } from '@app/core/services/stock.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FileInputComponent } from '@app/shared/forms/file-input.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { SupplierPickComponent } from '@app/shared/party/supplier-pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { Compared, NameMatch, Quote, QuoteApi, Transport } from './quote.api';
import { LineDraft, applyNames, asksFactor, fromLine, isWritten, lineToSend, newLine, quoteTotal } from './quote-line';
import { QuoteLinesComponent } from './quote-lines.component';

const TRANSPORT: { id: Transport; label: string }[] = [{ id: 'INCLUDED', label: 'Inclus dans les prix' }, { id: 'EXTRA', label: 'En plus' }, { id: 'UNKNOWN', label: 'Le devis ne le dit pas' }];

/** A quote being typed (T135). « Vérifier » saves, keeps the paper and freezes the quote; amounts that do not fall right ask for a written reason first. */
@Component({
  selector: 'app-quote-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, FileInputComponent, IconComponent, MoneyInputComponent, NumberInputComponent, PickComponent, QuoteLinesComponent, SupplierPickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(input)': 'touched.set(true)' },
  templateUrl: './quote-form.component.html',
  styleUrl: '../invoice/invoice-form.component.scss',
  styles: `
    form { grid-template-columns: minmax(0, 1fr) minmax(260px, 300px); }
    .all { min-width: 0; display: grid; gap: var(--hy-4); }
    /* Beside the whole page on a computer; after the lines, where the typing ends, on a phone. */
    aside { grid-area: 1 / 2 / span 2 / 3; }
    @media (max-width: 1080px) { form { grid-template-columns: minmax(0, 1fr); } aside { grid-area: auto; } }
    .acts { display: grid; gap: var(--hy-2); }
    .num { text-align: right; appearance: textfield; }
    .gaps { margin: 0; padding-inline-start: var(--hy-4); }
  `,
})
export class QuoteFormComponent {
  /** null: a new quote. */
  readonly quote = input<Quote | null>(null);
  /** The need it answers, when the person comes from the comparison. */
  readonly need = input<Compared | null>(null);
  readonly saved = output<Quote>();

  private readonly api = inject(QuoteApi);
  private readonly stock = inject(StockService);
  private readonly msgs = inject(MessageService);

  protected readonly transports = TRANSPORT;
  protected readonly money = moneyText;
  protected readonly items = this.stock.items;
  private readonly sites = toSignal(inject(ProjectService).carriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly siteOptions = computed<PickOption[]>(() => this.sites().map(p => ({ id: p.id, label: p.name, icon: 'site' })));
  protected readonly siteName = computed(() => this.sites().find(p => p.id === this.site())?.name ?? this.quote()?.projectName ?? '');

  protected readonly site = signal<string | null>(null);
  protected readonly supplier = signal<string | null>(null);
  protected readonly request = signal<{ id: string; name: string } | null>(null);
  protected readonly number = signal('');
  protected readonly day = signal('');
  protected readonly until = signal('');
  protected readonly discount = signal<number | null>(null);
  protected readonly transport = signal<Transport>('UNKNOWN');
  protected readonly transportAmount = signal<number | null>(null);
  protected readonly delivery = signal<number | null>(null);
  protected readonly payment = signal<number | null>(null);
  protected readonly printed = signal<number | null>(null);
  protected readonly note = signal('');
  protected readonly lines = signal<LineDraft[]>([newLine()]);
  protected readonly file = signal<File | null>(null);
  protected readonly reason = signal('');

  readonly touched = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  protected readonly refused = signal('');
  /** The draft as the server has it: after a first save, the next one changes it instead of making a second. */
  protected readonly kept = signal<Quote | null>(null);

  protected readonly needOptions = toSignal(toObservable(this.site).pipe(switchMap(p => p ? this.api.needs({ projectId: p, status: 'OPEN', size: '200' }).pipe(
    map(r => r.items.map<PickOption>(n => ({ id: n.id, label: n.object }))), catchError(() => of([] as PickOption[]))) : of([] as PickOption[]))), { initialValue: [] as PickOption[] });

  protected readonly written = computed(() => this.lines().filter(isWritten));
  protected readonly total = computed(() => quoteTotal(this.written(), this.discount()));
  protected readonly free = computed(() => this.written().filter(l => !l.itemId || (asksFactor(l) && !l.factor)).length);
  protected readonly gaps = computed(() => this.kept()?.gaps ?? []);
  private readonly problems = computed(() => {
    const p: { site?: string; supplier?: string; day?: string; lines?: string } = {};
    if (!this.site()) p.site = 'Choisissez le chantier.';
    if (!this.supplier()) p.supplier = 'Choisissez le fournisseur.';
    if (!this.day()) p.day = 'Indiquez la date écrite sur le devis.';
    const no = (bad: (l: LineDraft) => boolean) => this.written().findIndex(bad) + 1;
    const words = no(l => !l.words.trim() && !l.reference.trim()), qty = no(l => !l.quantity), price = no(l => l.price == null), unit = no(l => !l.unit.trim());
    if (!this.written().length) p.lines = 'Ajoutez au moins une ligne.';
    else if (words) p.lines = `Ligne ${words} : écrivez la désignation du fournisseur.`;
    else if (qty) p.lines = `Ligne ${qty} : il manque la quantité.`;
    else if (unit) p.lines = `Ligne ${unit} : il manque l'unité.`;
    else if (price) p.lines = `Ligne ${price} : il manque le prix unitaire.`;
    return p;
  });
  protected readonly errors = computed(() => this.tried() ? this.problems() : {});

  /** Asked again when the supplier, a name or a unit changes, not at each digit of a price. */
  private readonly asked = computed(() => JSON.stringify({ supplier: this.supplier(), lines: this.lines().map((l, i) => ({ i, reference: l.reference.trim() || null, words: l.words.trim() || null, unit: l.unit.trim() || null, mine: l.link === 'person' }))
    .filter(l => !l.mine && (l.reference || l.words)).map(({ mine: _, ...l }) => l) }));

  constructor() {
    this.stock.loadItems().pipe(takeUntilDestroyed()).subscribe();
    inject(PartyService).loadParties().pipe(takeUntilDestroyed()).subscribe();
    effect(() => { const q = this.quote(); if (q) untracked(() => this.fill(q)); });
    effect(() => { const n = this.need(); if (n) untracked(() => this.fillNeed(n)); });
    toObservable(this.asked).pipe(distinctUntilChanged(), debounceTime(350), switchMap(key => {
      const a = JSON.parse(key) as { supplier: string | null; lines: { i: number; reference: string | null; words: string | null; unit: string | null }[] };
      if (!a.supplier || !a.lines.length) return of(null);
      return this.api.names(a.supplier, a.lines.map(({ reference, words, unit }) => ({ reference, words, unit }))).pipe(
        map(found => ({ key, at: a.lines.map(l => l.i), found })), catchError(() => of(null as { key: string; at: number[]; found: NameMatch[] } | null)));
    }), takeUntilDestroyed()).subscribe(r => { if (r && r.key === this.asked()) this.lines.update(all => applyNames(all, r.at, r.found)); });
  }

  private fill(q: Quote): void {
    this.kept.set(q);
    this.site.set(q.projectId);
    this.supplier.set(q.supplierId);
    this.request.set(q.requestId ? { id: q.requestId, name: q.requestObject ?? '' } : null);
    this.number.set(q.number ?? '');
    this.day.set(q.quotedOn ?? '');
    this.until.set(q.validUntil ?? '');
    this.discount.set(q.discountPct || null);
    this.transport.set(q.transport);
    this.transportAmount.set(q.transportAmount);
    this.delivery.set(q.deliveryDays);
    this.payment.set(q.paymentDays);
    this.printed.set(q.printedTotal);
    this.note.set(q.note ?? '');
    this.lines.set(q.lines.length ? q.lines.map(fromLine) : [newLine()]);
  }

  /** The materials and quantities of the need are ready; the words and the prices are copied from the paper. */
  private fillNeed(n: Compared): void {
    this.site.set(n.request.projectId);
    this.request.set({ id: n.request.id, name: n.request.object });
    this.lines.set(n.request.lines.map(l => ({ ...newLine(), itemId: l.itemId, itemName: l.item, itemUnit: l.unit, unit: l.unit, quantity: l.quantity, link: 'person' as const })));
  }

  protected pickSite(id: string | null): void { if (id !== this.site()) this.request.set(null); this.site.set(id); this.touched.set(true); }
  protected num(s: string): number | null { return s === '' ? null : +s; }

  protected async keep(check: boolean): Promise<void> {
    this.tried.set(true);
    const p = this.problems();
    if (this.busy() || p.site || p.supplier || (check && (p.day || p.lines))) return;
    if (check && this.gaps().length && this.reason().trim().length > 0 && this.reason().trim().length < 3) return;
    this.busy.set(true);
    this.refused.set('');
    try {
      let q = await this.send(this.api.save(this.kept()?.id ?? null, this.draft()));
      const file = this.file();
      if (file) { q = await this.send(this.api.addPaper(q.id, file)); this.file.set(null); }
      if (check && q.gaps.length && !this.reason().trim()) { this.refused.set('Le devis est gardé en brouillon. Les montants ne tombent pas juste : corrigez, ou écrivez pourquoi.'); return; }
      if (check) q = await this.send(this.api.check(q.id, q.version, q.gaps.length ? this.reason().trim() : null));
      this.touched.set(false);
      this.msgs.add({ severity: 'success', summary: check ? 'Devis vérifié' : 'Brouillon enregistré', detail: check ? 'Ses prix entrent dans la comparaison.' : 'Vérifiez-le pour le comparer.' });
      this.saved.emit(q);
    } catch (e) {
      this.refused.set(serverMessage(e, 'Enregistrement impossible. Réessayez dans un instant.'));
    } finally { this.busy.set(false); }
  }

  /** Each answer is the new truth: its version, and the ids of its lines for the next save. */
  private async send(call: Observable<Quote>): Promise<Quote> {
    const q = await firstValueFrom(call), sent = this.written();
    this.kept.set(q);
    if (q.lines.length === sent.length) this.lines.set(sent.map((l, i) => ({ ...l, id: q.lines[i].id })));
    return q;
  }

  private draft() {
    return { projectId: this.site(), supplierId: this.supplier(), requestId: this.request()?.id ?? null, number: this.number().trim() || null, quotedOn: this.day() || null, validUntil: this.until() || null,
      discountPct: this.discount(), transport: this.transport(), transportAmount: this.transport() === 'EXTRA' ? this.transportAmount() : null, deliveryDays: this.delivery(), paymentDays: this.payment(),
      printedTotal: this.printed(), note: this.note().trim() || null, lines: this.written().map(lineToSend), version: this.kept()?.version ?? null };
  }
}

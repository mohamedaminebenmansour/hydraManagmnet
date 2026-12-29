import { ChangeDetectionStrategy, Component, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toObservable, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { catchError, debounceTime, distinctUntilChanged, map, of, switchMap } from 'rxjs';
import { localDay } from '@app/core/models/payable.model';
import { PurchaseOrder } from '@app/core/models/stock.model';
import { PartyService } from '@app/core/services/party.service';
import { ProjectService } from '@app/core/services/project.service';
import { PurchaseService } from '@app/core/services/purchase.service';
import { StockService } from '@app/core/services/stock.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { Unsaved } from '@app/shared/forms/leave.guard';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { SupplierPickComponent } from '@app/shared/party/supplier-pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ItemCreateComponent } from './catalogue/item-create.component';
import { KnownPriceApi } from './order/known-price.api';
import { KnownPrice, OrderDraft, emptyLine, totalOf } from './order/order-line';
import { OrderLinesComponent } from './order/order-lines.component';

/**
 * « Nouveau bon de commande », and « Modifier » for a draft (route …/:id/modifier). The supplier and the prices are asked here (T37 A9): without them the visa per supplier (D138), the
 * comparison with the invoice (D157) and the cost of the chantier have nothing to work with. A missing one is said, never blocking.
 */
@Component({
  selector: 'app-bc-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, ItemCreateComponent, OrderLinesComponent, PageComponent, PickComponent, SupplierPickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(input)': 'touched.set(true)', '(window:beforeunload)': 'dirty() && $event.preventDefault()' },
  template: `
    <hydra-page [title]="id ? 'Modifier le brouillon' : 'Nouveau bon de commande'" sub="Il reste en brouillon jusqu'à sa confirmation.">
      <form (submit)="$event.preventDefault()" novalidate>
        <div class="fields">
          <section>
            <h2>À qui, pour quoi</h2>
            <div class="two">
              @if (old(); as o) {
                <div class="fixed"><span>Chantier</span><strong>{{ o.projectName || '—' }}</strong><small>Mauvais chantier ? Annulez ce brouillon et faites-en un autre.</small></div>
              } @else {
              <hydra-field label="Chantier" for="o-site" [error]="errors().site">
                <hydra-pick inputId="o-site" [options]="siteOptions()" [chosen]="siteName()" [invalid]="!!errors().site" placeholder="Choisir le chantier"
                            (picked)="site.set($event?.id ?? null); touched.set(true)" />
              </hydra-field>
              }
              <hydra-field label="Fournisseur" for="o-supplier" [error]="errors().supplier" help="Il sert au seuil de visa et à la comparaison des prix.">
                <app-supplier-pick inputId="o-supplier" [value]="supplier()" [fallback]="supplier() === old()?.supplierPartyId ? old()?.supplierName ?? '' : ''" [invalid]="!!errors().supplier"
                            (picked)="supplier.set($event?.id ?? null); touched.set(true)" />
              </hydra-field>
              <hydra-field label="Date de commande" for="o-date" [error]="errors().date"><hydra-date-input inputId="o-date" [value]="date()" (valueChange)="date.set($event)" /></hydra-field>
              <hydra-field label="Livraison prévue" for="o-due" [optional]="true"><hydra-date-input inputId="o-due" [value]="due()" (valueChange)="due.set($event)" /></hydra-field>
            </div>
            <hydra-field label="Référence du fournisseur" for="o-ref" [optional]="true" help="Son devis, par exemple. HYDRA donne le numéro du bon à la confirmation.">
              <input #ref id="o-ref" class="hy-input" maxlength="100" autocomplete="off" [value]="reference()" (input)="reference.set(ref.value)" />
            </hydra-field>
          </section>
          <section>
            <h2>Ce qui est commandé</h2>
            <app-order-lines [lines]="lines()" (linesChange)="lines.set($event); touched.set(true)" [items]="items()" [known]="known()" [addWord]="create.word" (create)="for.set($event); create.start()" />
            @if (errors().lines) { <p class="bad" role="alert"><hydra-icon name="late" /> {{ errors().lines }}</p> }
            <hydra-field label="Note" for="o-notes" [optional]="true">
              <textarea #text id="o-notes" class="hy-input" rows="2" maxlength="1000" [value]="notes()" (input)="notes.set(text.value)"></textarea>
            </hydra-field>
          </section>
        </div>
        <aside>
          <div class="total" aria-live="polite">
            <h2>Total HT</h2>
            <strong>{{ total() == null ? '—' : money(total()) }}</strong>
            @if (noPrice()) { <p><hydra-icon name="info" /> <span>Il manque un prix : le total n'est pas connu et la facture ne pourra pas être comparée sur le prix.</span></p> }
            @if (!supplier()) { <p><hydra-icon name="info" /> <span>Sans fournisseur, les prix ne sont pas comparés et le seuil de visa ne compte pas ce bon.</span></p> }
          </div>
          <hydra-button kind="main" icon="ok" label="Enregistrer le brouillon" [busy]="busy()" [disabled]="!ready()" why="La commande arrive." (press)="submit()" />
        </aside>
      </form>
      <app-item-create #create (chosen)="table().take(for(), $event); touched.set(true)" />
    </hydra-page>
  `,
  styleUrl: './invoice/invoice-form.component.scss',
  styles: `
    .fixed { display: grid; align-content: start; gap: var(--hy-1); }
    .fixed span, .fixed small { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .total strong { font-size: var(--hy-title); font-variant-numeric: tabular-nums; }
    .total p { display: flex; gap: var(--hy-2); margin: 0; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
  `,
})
export class BcFormComponent implements Unsaved {
  private readonly purchase = inject(PurchaseService);
  private readonly stock = inject(StockService);
  private readonly parties = inject(PartyService);
  private readonly prices = inject(KnownPriceApi);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);

  /** The draft being changed; null for a new order. */
  protected readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id');
  protected readonly old = signal<PurchaseOrder | null>(null);
  protected readonly ready = computed(() => !this.id || !!this.old());
  protected readonly site = signal<string | null>(null);
  protected readonly supplier = signal<string | null>(null);
  protected readonly date = signal(localDay(new Date()));
  protected readonly due = signal('');
  protected readonly reference = signal('');
  protected readonly notes = signal('');
  protected readonly lines = signal<OrderDraft[]>([emptyLine()]);
  /** T341: the line that waits for the article being created. */
  protected readonly for = signal(0);
  protected readonly table = viewChild.required(OrderLinesComponent);
  protected readonly touched = signal(false);
  protected readonly tried = signal(false);
  protected readonly busy = signal(false);
  private readonly saved = signal(false);

  protected readonly money = moneyText;
  protected readonly items = this.stock.items;
  private readonly sites = toSignal(inject(ProjectService).carriers().pipe(catchError(() => of([]))), { initialValue: [] });
  protected readonly siteOptions = computed<PickOption[]>(() => this.sites().map(p => ({ id: p.id, label: p.name, icon: 'site' })));
  protected readonly siteName = computed(() => this.sites().find(p => p.id === this.site())?.name ?? '');

  /** Asked again only when the supplier, the day or the articles change, not at each digit of a price. */
  private readonly asked = computed(() => JSON.stringify([this.supplier(), this.date(), this.lines().map(l => l.itemId).filter(Boolean)]));
  protected readonly known = toSignal(toObservable(this.asked).pipe(distinctUntilChanged(), debounceTime(150), map(a => JSON.parse(a) as [string | null, string, string[]]),
    switchMap(([supplier, on, items]) => this.prices.of(supplier, items, on, this.id ?? undefined))), { initialValue: [] as KnownPrice[] });

  protected readonly filled = computed(() => this.lines().filter(l => l.itemId || l.qty || l.price));
  protected readonly total = computed(() => totalOf(this.filled()));
  protected readonly noPrice = computed(() => this.filled().some(l => l.price == null));
  private readonly problems = computed(() => {
    const p: { site?: string; supplier?: string; date?: string; lines?: string } = {};
    if (!this.site()) p.site = 'Choisissez le chantier.';
    if (this.old()?.supplierPartyId && !this.supplier()) p.supplier = 'Choisissez le fournisseur.';
    if (!this.date()) p.date = 'Indiquez la date.';
    if (!this.filled().length) p.lines = 'Ajoutez au moins un article.';
    else if (this.filled().some(l => !l.itemId)) p.lines = "Une ligne n'a pas d'article : choisissez-le, ou retirez la ligne.";
    else if (this.filled().some(l => !l.qty || l.qty <= 0)) p.lines = "Une ligne n'a pas de quantité.";
    return p;
  });
  protected readonly errors = computed(() => this.tried() ? this.problems() : {});

  constructor() {
    this.stock.loadItems().pipe(takeUntilDestroyed()).subscribe();
    this.parties.loadParties().pipe(takeUntilDestroyed()).subscribe();
    if (this.id) this.purchase.getBc(this.id).pipe(takeUntilDestroyed()).subscribe(o => {
      if (o?.status === 'DRAFT') this.fill(o);
      else void this.router.navigate(o ? ['/stock/commandes', o.id] : ['/stock/commandes'], { replaceUrl: true });      // confirmed meanwhile: its page says why
    });
  }

  private fill(o: PurchaseOrder): void {
    this.site.set(o.projectId);
    this.supplier.set(o.supplierPartyId ?? null);
    this.date.set(o.orderedAt?.slice(0, 10) ?? '');
    this.due.set(o.expectedAt?.slice(0, 10) ?? '');
    this.reference.set(o.reference ?? '');
    this.notes.set(o.notes ?? '');
    if (o.lines?.length) this.lines.set(o.lines.map(l => ({ id: l.id, itemId: l.itemId, qty: l.qtyOrdered, uom: l.uom, price: l.unitPrice ?? null })));
    this.old.set(o);
  }

  dirty(): boolean { return this.touched() && !this.saved(); }

  protected submit(): void {
    this.tried.set(true);
    if (Object.keys(this.problems()).length || this.busy() || !this.ready()) return;
    this.busy.set(true);
    const head = { supplierPartyId: this.supplier(), reference: this.reference().trim() || null, orderedAt: this.date(), expectedAt: this.due() || null, notes: this.notes().trim() || null };
    const line = (l: OrderDraft) => ({ itemId: l.itemId, qtyOrdered: l.qty, uom: l.uom.trim() || null, unitPrice: l.price });
    const old = this.old();
    (old ? this.purchase.saveDraft(old.id, { ...head, updatedAt: old.updatedAt, lines: this.filled().map(l => ({ id: l.id ?? null, ...line(l) })) }, old.edition)
      : this.purchase.createBc({ projectId: this.site(), ...head, lines: this.filled().map(line) })).subscribe(bc => {
      this.busy.set(false);
      if (!bc) return;
      this.saved.set(true);
      this.msgs.add({ severity: 'success', summary: 'Brouillon enregistré', detail: 'Vérifiez, puis confirmez.' });
      void this.router.navigate(['/stock/commandes', bc.id]);
    });
  }
}

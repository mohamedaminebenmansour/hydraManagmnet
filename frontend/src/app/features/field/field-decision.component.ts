import { ChangeDetectionStrategy, Component, DestroyRef, computed, effect, inject, input, output, signal, untracked } from '@angular/core';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { tooFarAhead } from '@app/shared/forms/date-text';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { StretchComponent } from '@app/shared/forms/stretch.component';
import { StretchBody, newPart } from '@app/shared/forms/stretch-words';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { FieldWithholdingComponent } from './field-withholding.component';
import { PaperChoicesComponent } from './paper-choices.component';
import { ControlPoint } from '@app/core/services/control.service';
import { Refusal, RefusalComponent } from '@app/shared/refusal.component';
import { ControlPointsComponent, mayGoOn } from '@app/shared/control-points.component';
import { catchError, debounceTime, distinctUntilChanged, of, switchMap } from 'rxjs';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { InputNumberModule } from 'primeng/inputnumber';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { serverMessage } from '@app/core/services/bank.service';
import { SiteEntryService } from '@app/core/services/site-entry.service';
import { NATURE_OPTIONS } from '@app/core/models/cash.model';
import { localDay } from '@app/core/models/payable.model';
import { Arrival, arrivalHint,
  AcceptBody, DraftLine, EntryOptions, SiteEntry, SiteEntryDetail, aboveOrder, linesOf, overMarket, receivedLines,
} from '@app/core/models/site-entry.model';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const NO_ORDER = { id: '', label: 'Sans commande' };
/** T114: nobody guesses who did the work; the person who accepts says it. */
const OUR_TEAM = { id: '', label: 'Notre équipe' };
const OUTSIDE = { key: '', label: 'Hors bordereau' };

/** The store this delivery will make (T200): the server receives no place. */
const NEW_STORE = 'new';

/** V1.8 (D148) — the decision of the office: complete what the paper says, then accept, or refuse with a reason. */
@Component({
    selector: 'app-field-decision',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [LoadingComponent, ButtonComponent, ControlPointsComponent, PaperChoicesComponent, DateInputComponent, FieldWithholdingComponent, FormsModule, IconComponent, InputNumberModule, InputTextModule, NumberInputComponent, RefusalComponent, SelectModule, StretchComponent],
    template: `
    @if (options(); as o) {
      @switch (form()) {
        @case ('RECEPTION') {
          <div class="grid">
            <div class="f"><label for="fd-o">Commande</label>
              <p-select inputId="fd-o" [options]="orders()" optionLabel="label" optionValue="id" [ngModel]="order()" (ngModelChange)="setOrder($event)"
                        [filter]="orders().length > 8" appendTo="body" styleClass="w-100" /></div>
            <div class="f"><label for="fd-l">Lieu de réception <span class="req">*</span></label>
              <p-select inputId="fd-l" [options]="o.locations" optionLabel="label" optionValue="id" [ngModel]="location()" (ngModelChange)="location.set($event)"
                        placeholder="Choisir un lieu" appendTo="body" styleClass="w-100" /></div>
            @if (!order()) {
              <div class="f wide"><label for="fd-p">Fournisseur</label>
                <p-select inputId="fd-p" [options]="o.parties" optionLabel="label" optionValue="id" [ngModel]="party()" (ngModelChange)="party.set($event)"
                          placeholder="Choisir un fournisseur" [filter]="true" [showClear]="true" appendTo="body" styleClass="w-100" /></div>
            }
            <div class="f wide"><label for="fd-ref">N° du bon <small>(écrit une seule fois, ici : lisez-le sur la photo)</small></label>
              <input pInputText id="fd-ref" maxlength="100" [ngModel]="reference()" (ngModelChange)="reference.set($event)" /></div>
          </div>
          <h3>Articles reçus</h3>
          @if (hint(); as h) { <p class="hint"><i class="pi pi-truck" aria-hidden="true"></i> {{ h }}</p> }
          @for (l of lines(); track $index; let i = $index) {
            <div class="line">
              <div class="f item">
                @if (l.bcLineId) { <span class="lbl">{{ l.item }}</span><small>reste {{ num(l.left) }} {{ l.uom }} sur la commande</small> }
                @else {
                  <label [for]="'fd-i' + i">Article <span class="req">*</span></label>
                  <p-select [inputId]="'fd-i' + i" [options]="o.items" optionLabel="label" optionValue="id" [ngModel]="l.itemId" (ngModelChange)="setItem(i, $event)"
                            placeholder="Choisir un article" [filter]="true" appendTo="body" styleClass="w-100" />
                }
              </div>
              <div class="f qty"><label [for]="'fd-q' + i">Quantité {{ l.uom ? '(' + l.uom + ')' : '' }} <span class="req">*</span></label>
                <hydra-number-input [inputId]="'fd-q' + i" [value]="l.quantity" (valueChange)="patch(i, { quantity: $event })" /></div>
            </div>
          }
          @if (above(); as w) { <p class="warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ w }} Est-ce bien compté ? L'acheteur décidera de garder ou de rendre.</p> }
          <hydra-button label="Ajouter un article" icon="add" kind="quiet" (press)="addLine()" />
        }
        @case ('CASH') {
          <div class="grid">
            <div class="f"><label for="fd-c">Caisse qui a payé <span class="req">*</span></label>
              <p-select inputId="fd-c" [options]="o.pots" optionLabel="label" optionValue="id" [ngModel]="pot()" (ngModelChange)="pot.set($event)"
                        placeholder="Choisir une caisse" appendTo="body" styleClass="w-100" /></div>
            <div class="f"><label for="fd-n">Nature <span class="req">*</span></label>
              <p-select inputId="fd-n" [options]="natures" optionLabel="label" optionValue="value" [ngModel]="nature()" (ngModelChange)="nature.set($event)"
                        placeholder="Choisir une nature" appendTo="body" styleClass="w-100" />
              @if (o.ticket?.nature && nature() === o.ticket!.nature) { <small class="muted">Comme le dernier ticket de {{ entry().partyName }}.</small> }</div>
            <div class="f"><label for="fd-a">Montant payé (TND) <span class="req">*</span></label>
              <p-inputnumber locale="fr-FR" inputId="fd-a" [ngModel]="amount()" (ngModelChange)="amount.set($event)" mode="decimal" [minFractionDigits]="3"
                             [maxFractionDigits]="3" [min]="0" styleClass="w-100" [inputStyle]="{ width: '100%', minWidth: '0' }" /></div>
            <div class="f"><label for="fd-d">Date de paiement</label>
              <hydra-date-input inputId="fd-d" [value]="date()" (valueChange)="date.set($event)" />
              @if (far(date()); as t) { <small class="req">{{ t }}</small> }</div>
            @if (differs()) {
              <div class="f wide"><label for="fd-x">Pourquoi un autre montant que {{ num(entry().amount) }} TND ? <span class="req">*</span></label>
                <input pInputText id="fd-x" maxlength="300" [ngModel]="difference()" (ngModelChange)="difference.set($event)" /></div>
            }
            <div class="f wide"><label for="fd-b">Bénéficiaire <small>(facultatif)</small></label>
              <p-select inputId="fd-b" [options]="o.parties" optionLabel="label" optionValue="id" [ngModel]="party()" (ngModelChange)="party.set($event)"
                        placeholder="Choisir dans la liste" [filter]="true" [showClear]="true" appendTo="body" styleClass="w-100" /></div>
          </div>
          <app-field-withholding [potId]="pot()" [projectId]="entry().projectId" [partyId]="party()" [amount]="amount()" [date]="date()" [(none)]="noTax" />
        }
        @case ('PAPER') {
        }
        @default {
          <div class="grid">
            <div class="f wide"><label for="fd-k">Article du bordereau <span class="req">*</span></label>
              <p-select inputId="fd-k" [options]="articles()" optionLabel="label" optionValue="key" [ngModel]="article()" (ngModelChange)="setArticle($event)"
                        placeholder="Choisir un article" [filter]="true" appendTo="body" styleClass="w-100" />
              @if (chosen(); as a) { <small>{{ a.lot }} — déjà fait {{ num(a.done) }} sur {{ num(a.market) }} {{ a.unit }}</small> }</div>
            <div class="f"><label for="fd-w">Quantité retenue <span class="req">*</span></label>
              <hydra-number-input inputId="fd-w" [value]="quantity()" (valueChange)="quantity.set($event)" /></div>
            <div class="f"><label for="fd-u">Unité</label>
              @if (chosen()?.unit; as u) { <span class="fixed">{{ u }}</span> }
              @else { <input pInputText id="fd-u" maxlength="20" [ngModel]="uom()" (ngModelChange)="uom.set($event)" /> }</div>
            @if (teams().length) {
              <div class="f wide"><label for="fd-y">Fait par <span class="req">*</span></label>
                <p-select inputId="fd-y" [options]="teams()" optionLabel="label" optionValue="id" [ngModel]="team()" (ngModelChange)="team.set($event)"
                          placeholder="Choisir qui a fait ce travail" appendTo="body" styleClass="w-100" />
                <small>La quantité sera proposée dans l'attachement du sous-traitant.</small></div>
            }
          </div>
          @if (options()?.place; as p) {
            <p class="place"><hydra-icon name="site" /> <span>{{ p.words }} ({{ num(p.metres) }} m)</span></p>
            <hydra-button icon="count" label="Tous les articles de ce morceau" [link]="'/morceau/' + entry().id" />
            @if (held(); as h) { <p class="warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i>
              {{ left() < 1 ? 'Ce morceau est déjà compté en entier' : num(h.metres) + ' m sont déjà comptés, ' + num(left()) + ' m sont nouveaux' }} ({{ h.by }}).
              {{ left() < 1 ? 'Refusez cette saisie : un métrage ne se compte pas deux fois.' : 'La quantité proposée est celle des mètres nouveaux.' }}</p> }
          } @else if (options()?.lines?.length) { <div class="place-ask"><hydra-stretch inputId="fd-where" [lines]="options()!.lines!" (said)="where.set($event)" /></div> }
          @if (over(); as w) { <p class="warn"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ w }}</p> }
        }
      }
      <p class="becomes"><i class="pi pi-arrow-right" aria-hidden="true"></i> {{ becomes[isInvoice() ? 'INVOICE' : form()] }}</p>
      @if (refusing()) {
        <app-refusal to="entry" [busy]="busy()" (refused)="refuse($event)" (back)="refusing.set(false)" />
      } @else {
        <hydra-control-points [points]="points()" [(reason)]="goOn" (correct)="meant($event)" />
        <div class="actions">
          @if (isInvoice()) { <hydra-button kind="main" icon="document" label="Créer la facture" link="/stock/factures/new" [params]="{ paper: entry().id }" /> }
          @else { <hydra-button [label]="yes()" icon="approve" kind="main" [busy]="busy()" [disabled]="!body() || !mayGoOn()" [why]="why()" (press)="accept()" /> }
          <hydra-button label="Refuser…" icon="close" [disabled]="busy()" (press)="refusing.set(true)" />
        </div>
        @if (entry().kind === 'PAPER') { <app-paper-choices [entry]="entry()" [joins]="o.joins ?? []" [busy]="busy()" (joined)="join($event)" (moved)="moved.emit()" /> }
      }
    } @else if (failed()) {
      <p class="warn">Impossible de charger les choix. <hydra-button label="Réessayer" kind="quiet" (press)="load(entry())" /></p>
    } @else {
      <hydra-loading shape="small" />
    }
  `,
    styles: [`
    .grid { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); } .wide { grid-column: 1 / -1; }
    .f { display: flex; flex-direction: column; gap: 5px; min-width: 0; }
    label, .lbl { font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink); } .req { color: var(--hy-bad); } small { color: var(--hy-ink-2); font-weight: 400; }
    h3 { margin: var(--hy-4) 0 var(--hy-2); font-size: var(--hy-text); }
    .line { display: flex; gap: 10px; align-items: flex-end; margin-bottom: var(--hy-2); flex-wrap: wrap; } .item { flex: 1 1 200px; } .qty { flex: 0 1 150px; }
    .fixed { padding: 10px 0; font-weight: 700; }
    .warn { margin: var(--hy-3) 0 0; padding: 10px var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-wait-soft); color: var(--hy-wait); }
    .place { display: flex; gap: var(--hy-2); margin: var(--hy-3) 0 0; font-weight: 600; } .place-ask { margin-top: var(--hy-3); }
    .hint { margin: 0 0 var(--hy-3); padding: var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-info-soft); }
    .becomes { margin: var(--hy-4) 0; color: var(--hy-ink-2); }
    .actions { display: flex; gap: 10px; align-items: center; flex-wrap: wrap; margin-top: var(--hy-3); }
    @media (max-width: 560px) { .grid { grid-template-columns: 1fr; } }
  `]
})
export class FieldDecisionComponent {
  private entries = inject(SiteEntryService);
  private msgs = inject(MessageService);
  private router = inject(Router);
  private destroyRef = inject(DestroyRef);

  entry = input.required<SiteEntry>();
  /** T372: what the site said of the truck. */
  arrival = input<Arrival | null>(null);
  decided = output<SiteEntryDetail>();
  /** T148: the kind of the paper changed. */
  moved = output<void>();

  /** A photographed delivery note is received with the same form as a delivery. */
  form = computed(() => this.entry().kind === 'PAPER' && this.entry().paperKind === 'DELIVERY' ? 'RECEPTION' : this.entry().kind);
  isInvoice = computed(() => this.entry().kind === 'PAPER' && this.entry().paperKind === 'INVOICE');

  protected readonly far = tooFarAhead;
  readonly natures = NATURE_OPTIONS.filter(n => n.value !== 'ALIM_CAISSE');
  readonly becomes: Record<string, string> = {
    RECEPTION: 'Accepter crée le bon de livraison et fait entrer les articles en stock.',
    CASH: 'Accepter crée le paiement et l\'envoie en validation. La caisse ne baisse qu\'après cette validation.',
    PAPER: 'Classer garde le papier dans les documents du chantier. Il ne crée ni facture ni paiement.',
    INVOICE: 'Ce papier devient une facture en brouillon, avec sa photo. Elle se vérifie puis se paie comme les autres.',
    WORK: 'Accepter ajoute la quantité au travail réalisé du chantier.',
  };

  options = signal<EntryOptions | null>(null);
  failed = signal(false);
  order = signal('');
  location = signal<string | null>(null);
  party = signal<string | null>(null);
  /** T390: nobody types it on site; what was written there is proposed. */
  reference = signal('');
  lines = signal<DraftLine[]>([]);
  pot = signal<string | null>(null);
  nature = signal<string | null>(null);
  amount = signal<number | null>(null);
  date = signal('');
  difference = signal('');
  /** RS9: this time without the tax of the third party. */
  noTax = signal(false);
  article = signal<string | null>(null);
  quantity = signal<number | null>(null);
  uom = signal('');
  team = signal<string | null>(null);
  refusing = signal(false);
  busy = signal(false);
  /** D249: the checks of the company on what is written now, and why the person goes on. */
  points = signal<ControlPoint[]>([]);
  goOn = signal('');
  mayGoOn = computed(() => mayGoOn(this.points(), this.goOn()));

  orders = computed(() => [NO_ORDER, ...(this.options()?.orders ?? [])]);
  articles = computed(() => [...(this.options()?.articles ?? []), OUTSIDE]);
  chosen = computed(() => this.options()?.articles.find(a => a.key === this.article()));
  /** The subcontractors whose contract has this article, after our own team; empty = nothing to ask. */
  teams = computed(() => {
    const found = (this.options()?.contracts ?? []).filter(c => c.articles.includes(this.article() ?? ''));
    return found.length ? [OUR_TEAM, ...found] : [];
  });
  protected readonly yes = computed(() => this.form() === 'PAPER' ? 'Classer' : this.above() ? 'C\'est bien compté, accepter' : 'Accepter');
  /** T316: a delivery above the order is written; the label of the button says it was counted. */
  protected readonly above = computed(() => this.form() === 'RECEPTION' ? aboveOrder(this.lines()) : '');
  /** T372: the words of the site, and what they change here. */
  protected readonly hint = computed(() => arrivalHint(this.arrival(), this.order()));
  /** A small excess; the control of the company says the large one. */
  /** T360: what of this stretch is already counted for the article chosen; the metres that are left. */
  protected readonly where = signal<StretchBody | null | undefined>(null);
  protected readonly held = computed(() => this.options()?.place?.held.find(h => h.articleKey === this.article()) ?? null);
  protected readonly left = computed(() => Math.round(((this.options()?.place?.metres ?? 0) - (this.held()?.metres ?? 0)) * 100) / 100);
  protected readonly why = computed(() => this.body() ? 'Écrivez le motif demandé, ou réglez ce qui bloque.' : this.held() && this.left() < 1 ? 'Ces mètres sont déjà comptés : refusez la saisie.'
    : this.where() === undefined ? 'Dites où : la fin doit être plus loin que le début.' : 'Complétez les champs marqués *.');
  over = computed(() => this.points().some(p => p.code === 'SITE_OVER') ? null : overMarket(this.chosen(), this.quantity()));
  differs = computed(() => this.entry().amount != null && !!this.amount() && this.amount() !== this.entry().amount);

  body = computed<AcceptBody | null>(() => {
    switch (this.form()) {
      case 'RECEPTION': {
        const lines = receivedLines(this.lines());
        if (!lines || !this.location()) return null;
        const order = this.options()?.orders.find(o => o.id === this.order());
        return { reception: { locationId: this.location() === NEW_STORE ? null : this.location(), bcId: order?.id ?? null, partyId: order ? order.partyId : this.party(), reference: this.reference().trim() || null, lines, ...(this.above() ? { above: true } : {}) } };
      }
      case 'CASH':
        if (!this.pot() || !this.nature() || !this.amount() || !this.date() || this.far(this.date()) || (this.differs() && !this.difference().trim())) return null;
        return { cash: { potId: this.pot()!, amount: this.amount()!, date: this.date(), partyId: this.party(), nature: this.nature()!,
          differenceReason: this.differs() ? this.difference().trim() : null, ...(this.noTax() ? { withholding: { none: true } } : {}) } };
      case 'PAPER':
        return this.isInvoice() ? null : {};
      default:
        if (this.article() == null || !this.quantity() || !(this.chosen()?.unit || this.uom().trim()) || (this.teams().length && this.team() == null)) return null;
        if (this.where() === undefined || (this.held() && this.left() < 1)) return null;
        return { work: { articleKey: this.article() || null, quantity: this.quantity()!, uom: this.uom().trim() || null, contractId: this.team() || null, ...(this.where() ? { stretch: this.where()! } : {}) } };
    }
  });

  /** T338: one press, and the reason of the difference is already written. */
  meant(amount: number): void { this.amount.set(amount); this.difference.set(this.entry().amount == null ? '' : 'Montant écrit en millimes'); }

  constructor() {
    effect(() => { const e = this.entry(); untracked(() => this.load(e)); });
    // A check that does not answer never stops the decision: the server looks again when it receives it.
    toObservable(computed(() => JSON.stringify(this.body()))).pipe(distinctUntilChanged(), debounceTime(300),
      switchMap(text => text === 'null' ? of([]) : this.entries.check(this.entry().id, JSON.parse(text)).pipe(catchError(() => of([])))), takeUntilDestroyed(),
    ).subscribe(found => this.points.set(found));
  }

  load(e: SiteEntry): void {
    this.goOn.set('');
    this.noTax.set(false);
    this.failed.set(false);
    this.entries.options(e.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: found => {
        // T436: a stretch is decided on its own page, with all its articles. « Voir la saisie » there comes back here.
        if (found.place && !this.router.parseUrl(this.router.url).queryParams['fiche']) { void this.router.navigate(['/morceau', e.id], { replaceUrl: true }); return; }
        const o = { ...found, locations: found.locations.map(l => ({ ...l, id: l.id ?? NEW_STORE })) };
        this.options.set(o);
        this.where.set(null);
        this.reference.set(e.paperRef ?? '');
        this.party.set(o.suggestedPartyId);
        // The only order still open for the supplier written on the paper is proposed; the person sees it and can change it.
        const open = o.suggestedPartyId ? o.orders.filter(x => x.partyId === o.suggestedPartyId && x.lines.some(l => l.left > 0)) : [];
        const named = o.orders.find(x => x.id === this.arrival()?.orderId);   // T372: the order recognised on site comes first
        this.setOrder(named?.id ?? (open.length === 1 ? open[0].id : ''));
        this.location.set(o.locations.length === 1 || o.locations[0]?.id === NEW_STORE ? o.locations[0].id : null);   // the store this delivery will make is chosen too
        this.pot.set(o.ticket?.potId ?? (o.pots.length === 1 ? o.pots[0].id : null));
        this.nature.set(o.ticket?.nature ?? null);
        this.amount.set(e.amount);
        this.date.set(localDay(new Date(e.capturedAt)));
        this.quantity.set(e.quantity);
        this.uom.set(e.uom ?? '');
        const kept = o.corrected, said = kept && !kept.articleKey && !e.askedArticleKey ? '' : o.articles.find(a => a.key === (e.askedArticleKey ?? kept?.articleKey))?.key;
        this.setArticle(o.articles.length ? said ?? null : '');
      },
      error: () => this.failed.set(true),
    });
  }

  setOrder(id: string): void {
    this.order.set(id);
    this.lines.set(linesOf(this.options()?.orders.find(o => o.id === id), !!id && id === this.arrival()?.orderId && this.arrival()?.said === 'ALL'));
  }

  setArticle(key: string | null): void {
    this.article.set(key);
    this.quantity.set(newPart(this.entry().quantity, this.options()?.place?.metres ?? 0, this.held()?.metres ?? 0));
    const kept = this.options()?.corrected;                                     // T365: the same work, so the same team, as long as it is offered
    this.team.set(kept && (kept.articleKey ?? '') === key ? this.teams().find(t => t.id === (kept.contractId ?? ''))?.id ?? null : null);
  }

  setItem(i: number, itemId: string): void {
    this.patch(i, { itemId, uom: this.options()?.items.find(x => x.id === itemId)?.uom ?? null });
  }

  patch(i: number, change: Partial<DraftLine>): void {
    this.lines.update(all => all.map((l, x) => x === i ? { ...l, ...change } : l));
  }

  addLine(): void {
    this.lines.update(all => [...all, ...linesOf(undefined)]);
  }

  num(v: number | null): string {
    return v == null ? '—' : v.toLocaleString('fr-FR', { maximumFractionDigits: 3 });
  }

  accept(): void {
    const body = this.body();
    if (body) this.send(this.entries.accept(this.entry().id, this.goOn().trim() ? { ...body, reason: this.goOn().trim() } : body), 'Saisie acceptée');
  }

  join(id: string): void {
    this.send(this.entries.accept(this.entry().id, { paper: this.isInvoice() ? { factureId: id } : { blId: id } }), 'Papier joint');
  }

  refuse(answer: Refusal): void {
    this.send(this.entries.refuse(this.entry().id, answer), 'Saisie refusée');
  }

  private send(call: ReturnType<SiteEntryService['accept']>, done: string): void {
    this.busy.set(true);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => {
        this.busy.set(false);
        this.msgs.add({ severity: 'success', summary: done });
        this.decided.emit(d);
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Décision non enregistrée', detail: serverMessage(err, 'Réessayez dans un instant.'), life: 8000 });
      },
    });
  }
}

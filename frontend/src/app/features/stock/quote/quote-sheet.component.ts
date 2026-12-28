import { ChangeDetectionStrategy, Component, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { serverMessage } from '@app/core/services/bank.service';
import { StockService } from '@app/core/services/stock.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { NumberInputComponent } from '@app/shared/forms/number-input.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { qtyText } from '../invoice/match.api';
import { ItemCreateComponent } from '../catalogue/item-create.component';
import { Quote, QuoteApi, QuoteLine } from './quote.api';
import { unitKey } from './quote-line';

const day = (d: string | null) => d ? d.split('-').reverse().join('/') : '—';

/** A quote that no longer changes (DV1). Two things stay possible: link a line, and open a corrected copy. */
@Component({
  selector: 'app-quote-sheet',
  imports: [ButtonComponent, FieldComponent, IconComponent, ItemCreateComponent, NumberInputComponent, PanelComponent, PickComponent, ReasonButtonComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let q = quote();
    @if (q.state === 'REPLACED' && q.correctedBy) { <p class="say"><hydra-icon name="history" /> <span>Remplacé par <a [routerLink]="['/stock/devis', q.correctedBy]">sa correction</a>.</span></p> }
    @if (q.state === 'CHECKED' && q.correctedBy) { <p class="say wait"><hydra-icon name="sign" /> <span>Une <a [routerLink]="['/stock/devis', q.correctedBy]">correction</a> est en brouillon : ce devis compte jusqu'à sa vérification.</span></p> }
    @if (q.cancelReason) { <p class="say"><hydra-icon name="refused" /> <span>Annulé : {{ q.cancelReason }}</span></p> }
    @if (q.expired && q.state === 'CHECKED') { <p class="say bad"><hydra-icon name="late" /> <span>Expiré depuis le {{ day(q.validUntil) }} : demandez au fournisseur s'il garde ses prix.</span></p> }
    @if (q.gapReason) { <p class="say wait"><hydra-icon name="late" /> <span>Les montants du papier ne tombent pas juste, accepté ainsi : {{ q.gapReason }}</span></p> }
    <div class="card">
      <dl>
        <div><dt>Chantier</dt><dd>{{ q.projectName }}</dd></div>
        <div><dt>Date</dt><dd>{{ day(q.quotedOn) }}</dd></div>
        <div><dt>Valable jusqu'au</dt><dd>{{ day(q.validUntil) }}</dd></div>
        <div><dt>Transport</dt><dd>{{ transport() }}</dd></div>
        <div><dt>Livraison</dt><dd>{{ q.deliveryDays == null ? 'Non précisée' : q.deliveryDays + ' jours' }}</dd></div>
        <div><dt>Paiement</dt><dd>{{ q.paymentDays == null ? 'Non précisé' : q.paymentDays === 0 ? 'Au comptant' : q.paymentDays + ' jours' }}</dd></div>
        <div><dt>Total HT, sans transport</dt><dd class="big">{{ money(q.totalHt) }} TND</dd></div>
        <div><dt>Vérifié par</dt><dd>{{ q.checkedBy || '—' }}</dd></div>
        @if (q.requestId) { <div><dt>Besoin</dt><dd><a [routerLink]="['/stock/a-comparer', q.requestId]">{{ q.requestObject }}</a></dd></div> }
      </dl>
      @if (q.note) { <p class="note">{{ q.note }}</p> }
      <div class="acts">
        @if (q.documentId) { <hydra-button icon="document" label="Voir le papier" [busy]="opening()" (press)="paper()" /> }
        @if (q.mayWrite && q.state === 'CHECKED') {
          @if (!q.correctedBy) {
            <hydra-button icon="sign" label="Corriger" [busy]="busy()" (press)="correct()" />
            <hydra-reason-button inputId="q-cancel" label="Annuler le devis" [busy]="busy()" (confirmed)="act(api.cancel(q.id, q.version, $event), 'Devis annulé')" />
          }
        }
      </div>
      @if (failed()) { <p class="say bad" role="alert"><hydra-icon name="refused" /> <span>{{ failed() }}</span></p> }
    </div>
    <ul>
      @for (l of q.lines; track l.id) {
        <li>
          <div class="what"><strong>{{ l.words || l.reference }}</strong>
            @if (l.words && l.reference) { <small>Réf. {{ l.reference }}</small> }
            @if (l.itemId && l.factor != null) { <span class="ok"><hydra-icon name="ok" /> {{ l.itemName }}@if (l.factor !== 1) { <small>1 {{ l.unit }} = {{ qty(l.factor) }} {{ l.itemUnit }}</small> }</span> }
            @else { <span class="wait"><hydra-icon name="late" /> Non reliée : son prix est gardé, mais pas comparé.</span> }
          </div>
          <div class="figures"><span>{{ l.quantity == null ? '—' : qty(l.quantity) }} {{ l.unit }} × {{ money(l.unitPrice) }}{{ l.discountPct ? ' − ' + qty(l.discountPct) + ' %' : '' }}</span><strong>{{ money(l.totalHt) }}</strong></div>
          @if (q.mayWrite && q.state === 'CHECKED') { <hydra-button kind="quiet" icon="sign" [label]="l.itemId ? 'Changer l\\'article' : 'Relier'" (press)="start(l)" /> }
        </li>
      }
    </ul>
    <hydra-panel title="C'est quel article ?" [(open)]="open">
      @if (line(); as l) {
        <div class="link">
          <p>« {{ l.words || l.reference }} »@if (l.itemName) { , relié à <strong>{{ l.itemName }}</strong> }</p>
          <hydra-field label="Notre article" for="l-item"><hydra-pick inputId="l-item" [options]="options()" [chosen]="chosen()?.name ?? ''" placeholder="Choisir l'article" emptyText="Aucun article de ce nom." [addWord]="create.word" (add)="create.start()" (picked)="pick($event)" /></hydra-field>
          @if (asks()) { <hydra-field [label]="'1 ' + l.unit + ' = combien de ' + chosen()!.uom + ' ?'" for="l-factor">
            <hydra-number-input inputId="l-factor" [decimals]="6" [value]="factor()" (valueChange)="factor.set($event)" /></hydra-field> }
          <p class="note">HYDRA s'en souviendra pour les prochains devis de {{ q.supplierName }}.</p>
          @if (failed()) { <p class="say bad" role="alert"><hydra-icon name="refused" /> <span>{{ failed() }}</span></p> }
          <hydra-button kind="main" icon="approve" label="C'est cet article" [busy]="busy()" [disabled]="!chosen() || (asks() && !factor())" [why]="chosen() ? 'Dites combien l\\'unité du devis en fait.' : 'Choisissez l\\'article.'" (press)="link(l)" />
        </div>
      }
    </hydra-panel>
    <app-item-create #create (chosen)="pick({ id: $event.id, label: $event.name })" />
  `,
  styles: `
    :host { display: grid; gap: var(--hy-4); }
    .card { display: grid; gap: var(--hy-4); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    dl { display: grid; grid-template-columns: repeat(auto-fill, minmax(180px, 1fr)); gap: var(--hy-3) var(--hy-4); margin: 0; }
    dt { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    dd { margin: 0; font-weight: 600; font-variant-numeric: tabular-nums; }
    .big { font-size: var(--hy-text-l); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .say { display: flex; gap: var(--hy-2); margin: 0; font-weight: 600; }
    .note { margin: 0; color: var(--hy-ink-2); }
    ul { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    .what { flex: 1 1 300px; display: grid; gap: var(--hy-1); min-width: 0; overflow-wrap: anywhere; }
    .what span { font-size: var(--hy-text-s); font-weight: 600; }
    small { margin-inline-start: var(--hy-1); color: var(--hy-ink-2); font-weight: 400; }
    .figures { display: grid; justify-items: end; margin-left: auto; font-variant-numeric: tabular-nums; }
    .figures span { font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .ok { color: var(--hy-ok); } .wait { color: var(--hy-wait); } .bad { color: var(--hy-bad); }
    a { color: var(--hy-brand-strong); }
    .link { display: grid; gap: var(--hy-4); }
    .link p { margin: 0; }
  `,
})
export class QuoteSheetComponent {
  readonly quote = input.required<Quote>();
  readonly changed = output<Quote>();

  protected readonly api = inject(QuoteApi);
  private readonly stock = inject(StockService);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);

  protected readonly day = day;
  protected readonly money = moneyText;
  protected readonly qty = qtyText;
  protected readonly transport = computed(() => {
    const q = this.quote();
    return q.transport === 'INCLUDED' ? 'Inclus' : q.transport === 'UNKNOWN' ? 'Non précisé' : q.transportAmount == null ? 'En plus, prix non donné' : `En plus : ${moneyText(q.transportAmount)} TND`;
  });
  protected readonly busy = signal(false);
  protected readonly opening = signal(false);
  protected readonly failed = signal('');

  protected readonly open = signal(false);
  protected readonly line = signal<QuoteLine | null>(null);
  private readonly itemId = signal<string | null>(null);
  protected readonly factor = signal<number | null>(null);
  protected readonly chosen = computed(() => this.stock.items().find(i => i.id === this.itemId()) ?? null);
  protected readonly asks = computed(() => { const c = this.chosen(), l = this.line(); return !!c && !!l && unitKey(l.unit ?? '') !== unitKey(c.uom); });
  protected readonly options = computed<PickOption[]>(() => this.stock.items().filter(i => i.active).map(i => ({ id: i.id, label: i.name, detail: [i.code, i.uom].filter(Boolean).join(' · ') })));

  constructor() { this.stock.loadItems().pipe(takeUntilDestroyed()).subscribe(); }

  protected start(l: QuoteLine): void { this.line.set(l); this.itemId.set(l.itemId); this.factor.set(l.factor); this.failed.set(''); this.open.set(true); }
  protected pick(o: PickOption | null): void { this.itemId.set(o?.id ?? null); this.factor.set(null); }
  protected link(l: QuoteLine): void { this.act(this.api.link(this.quote().id, l.id, this.itemId()!, this.asks() ? this.factor() : null), 'Ligne reliée'); }

  protected act(call: Observable<Quote>, said: string): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.failed.set('');
    call.subscribe({
      next: q => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: said }); this.changed.emit(q); },
      error: e => { this.busy.set(false); this.failed.set(serverMessage(e, 'Action impossible. Réessayez dans un instant.')); },
    });
  }

  protected correct(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.correct(this.quote().id).subscribe({
      next: q => { this.busy.set(false); void this.router.navigate(['/stock/devis', q.id]); },
      error: e => { this.busy.set(false); this.failed.set(serverMessage(e, 'Correction impossible. Réessayez dans un instant.')); },
    });
  }

  protected paper(): void {
    this.opening.set(true);
    this.api.paper(this.quote().id).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        if (!window.open(url, '_blank', 'noopener')) triggerBrowserDownload(url, 'devis');
        setTimeout(() => URL.revokeObjectURL(url), 60_000);
        this.opening.set(false);
      },
      error: () => { this.opening.set(false); this.failed.set('Le papier ne s\'ouvre pas. Réessayez dans un instant.'); },
    });
  }
}

import { ChangeDetectionStrategy, Component, inject, output, signal } from '@angular/core';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { Candidate, SubcontractApi } from './subcontract.api';
import { DECISIONS, SOURCES, SOURCE_ICONS, priceMissing, qtyText, readNumber } from './subcontract-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * « Ajouter une déduction » (spec ST6): « pour qui ? » asked from the account. The stock exits of the chantier (those given to this subcontractor
 * first) and the payments of the chantier to other parties. A stock exit has no price: the last order price is proposed, and its rule is named.
 */
@Component({
  selector: 'app-charge-add',
  imports: [LoadingComponent, ButtonComponent, EmptyComponent, PanelComponent, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Ajouter une déduction" [(open)]="open">
      <p class="hint">Ce que vous lui avez fourni, ou payé pour lui. Selon son contrat, la ligne est déduite, offerte, ou reste à décider : HYDRA ne déduit jamais seul.</p>
      @if (loading()) { <hydra-loading shape="small" /> }
      @else if (!list().length) { <hydra-empty icon="empty" text="Aucune sortie de stock, aucun prêt ni aucun paiement de ce chantier à relier." /> }
      <ul class="list">
        @for (c of list(); track c.refId) {
          <li>
            <div class="head">
              <hydra-status [tone]="c.source === 'PAYMENT' ? 'off' : 'info'" [icon]="icons[c.source]" [label]="sources[c.source]" />
              @if (c.mine && c.source !== 'LENT') { <hydra-status tone="ok" label="Remis à ce sous-traitant" /> }
              @if (c.said && c.decision; as k) { <hydra-status [tone]="decisions[k].tone" [label]="'Sera : ' + decisions[k].label.toLowerCase()" /> }
              <span class="date">{{ day(c.date) }}</span>
            </div>
            <strong>{{ c.label }}</strong>
            @if (c.who) { <span class="who">{{ c.source === 'LENT' ? 'Écrit par ' + c.who : c.who }}</span> }
            @if (c.source !== 'PAYMENT') {
              <label class="price">
                <span>{{ qty(c.quantity) }} {{ c.unit }} × prix unitaire</span>
                <input class="hy-input num" inputmode="decimal" [value]="prices()[c.refId] ?? ''" placeholder="0,000" [disabled]="!!c.fixed"
                       [attr.aria-label]="'Prix unitaire de ' + c.label" (input)="price(c.refId, $any($event.target).value)" />
              </label>
              <small class="rule">{{ c.priceRule ?? (c.source === 'LENT' ? 'Pas de prix dans son contrat : saisissez le prix convenu.' : 'Aucun prix de commande pour cet article : saisissez le prix convenu.') }}</small>
              @if (c.said) { <small class="rule">{{ c.said }}</small> }
              @if (c.doubt) { <small class="doubt">{{ c.doubt }}</small> }
            } @else { <span class="amount">{{ money(c.amount) }}</span> }
            <hydra-button icon="add" label="Relier à ce sous-traitant" [busy]="busy() === c.refId" (press)="link(c)" />
          </li>
        }
      </ul>
    </hydra-panel>
  `,
  styles: `
    .hint { margin: 0 0 var(--hy-3); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .list { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    li { display: grid; gap: var(--hy-1); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .head { display: flex; flex-wrap: wrap; gap: var(--hy-2); align-items: center; }
    .date { margin-inline-start: auto; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .who, .rule { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .doubt { color: var(--hy-wait); font-size: var(--hy-text-s); font-weight: 600; }
    .price { display: grid; grid-template-columns: 1fr 140px; gap: var(--hy-2); align-items: center; }
    .num { text-align: end; font-variant-numeric: tabular-nums; }
    .amount { font-weight: 700; font-variant-numeric: tabular-nums; }
    hydra-button { justify-self: start; margin-top: var(--hy-1); }
  `,
})
export class ChargeAddComponent {
  readonly changed = output<void>();
  private readonly api = inject(SubcontractApi);
  private readonly msgs = inject(MessageService);
  protected readonly sources = SOURCES;
  protected readonly icons = SOURCE_ICONS;
  protected readonly decisions = DECISIONS;
  protected readonly open = signal(false);
  protected readonly loading = signal(false);
  protected readonly list = signal<Candidate[]>([]);
  protected readonly prices = signal<Partial<Record<string, string>>>({});
  protected readonly busy = signal<string | null>(null);
  private contractId = '';
  protected readonly day = dateText;
  protected readonly qty = qtyText;
  protected readonly money = (v: number | null) => moneyText(v) + ' TND';

  show(contractId: string): void {
    this.contractId = contractId;
    this.loading.set(true);
    this.list.set([]);
    this.open.set(true);
    this.api.candidates(contractId).subscribe({
      next: l => {
        this.list.set(l);
        this.prices.set(Object.fromEntries(l.filter(c => c.price != null).map(c => [c.refId, String(c.price).replace('.', ',')])));
        this.loading.set(false);
      },
      error: e => { this.loading.set(false); this.msgs.add({ severity: 'error', summary: 'Liste indisponible', detail: serverMessage(e, 'Réessayez.') }); },
    });
  }

  protected price(id: string, text: string): void { this.prices.update(p => ({ ...p, [id]: text })); }

  protected link(c: Candidate): void {
    const unitPrice = c.source === 'PAYMENT' ? null : readNumber(this.prices()[c.refId] ?? '');
    if (priceMissing(c, unitPrice)) {
      this.msgs.add({ severity: 'warn', summary: 'Prix manquant', detail: 'Indiquez le prix unitaire de ce que vous lui avez fourni.' });
      return;
    }
    this.busy.set(c.refId);
    this.api.link(this.contractId, { source: c.source, refId: c.refId, unitPrice, note: null }).subscribe({
      next: () => { this.busy.set(null); this.list.update(l => l.filter(x => x.refId !== c.refId)); this.changed.emit(); },
      error: e => { this.busy.set(null); this.msgs.add({ severity: 'error', summary: 'Non relié', detail: serverMessage(e, 'Réessayez.'), life: 10000 }); },
    });
  }
}

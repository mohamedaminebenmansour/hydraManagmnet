import { ChangeDetectionStrategy, Component, computed, effect, inject, input, model, signal, untracked } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { PurchaseOrder } from '@app/core/models/stock.model';
import { ControlPoint } from '@app/core/services/control.service';
import { ControlPointsComponent, mayGoOn } from '@app/shared/control-points.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { qtyText } from '../invoice/match.api';
import { ItemNeedsComponent } from './item-needs.component';

/** need null: nobody wrote how much the chantier needs. before: ordered already, on the other orders. */
interface Need { item: string; unit: string; need: number | null; before: number; here: number }

/** Before « Confirmer » (docs/modules/purchase/controles-commande.md): supplier, price, visa, same order twice, more than the chantier needs. The server checks again. */
@Component({
  selector: 'app-order-checks',
  imports: [ButtonComponent, ControlPointsComponent, ItemNeedsComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (answer(); as a) {
      <hydra-control-points title="Contrôles avant de confirmer" [points]="a.points" [(reason)]="reason" />
      @if (written().length) {
        <ul aria-label="Besoin du chantier">
          @for (n of written(); track n.item) {
            <li [class.over]="n.over"><strong>{{ n.item }}</strong> <span>besoin {{ qty(n.need) }} {{ n.unit }} · déjà commandé {{ qty(n.before) }} · ici {{ qty(n.here) }} ·
              {{ n.over ? 'dépasse de ' + qty(-n.left) : 'reste ' + qty(n.left) }}</span></li>
          }
        </ul>
      }
      <p>@if (missing(); as m) { {{ m }} } <hydra-button kind="quiet" icon="site" label="Besoins du chantier" (press)="needs.set(true)" /></p>
    }
    <app-item-needs [project]="order().projectId" [name]="order().projectName ?? ''" [(open)]="needs" (changed)="load()" />
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); margin: var(--hy-4) 0; }
    ul { display: grid; gap: var(--hy-1); margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; gap: 0 var(--hy-3); }
    li span, p { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    li.over span { color: var(--hy-wait); font-weight: 700; }
    p { display: flex; flex-wrap: wrap; gap: var(--hy-2); align-items: center; margin: 0; }
  `,
})
export class OrderChecksComponent {
  readonly order = input.required<PurchaseOrder>();
  readonly reason = model('');
  readonly ready = model(true);
  private readonly http = inject(HttpClient);
  protected readonly answer = signal<{ points: ControlPoint[]; needs: Need[] } | null>(null);
  protected readonly needs = signal(false);
  protected readonly qty = qtyText;
  protected readonly written = computed(() => (this.answer()?.needs ?? []).flatMap(n => (n.need == null ? [] : [{ ...n, need: n.need, left: n.need - n.before - n.here, over: n.before + n.here > n.need }])));
  protected readonly missing = computed(() => {
    const none = (this.answer()?.needs ?? []).filter(n => n.need == null);
    return none.length ? `Besoin du chantier pas écrit pour ${none.length === 1 ? '« ' + none[0].item + ' »' : none.length + ' articles'} : HYDRA ne peut pas dire si c'est trop.` : '';
  });

  constructor() {
    effect(() => { this.order(); untracked(() => this.load()); });
    effect(() => this.ready.set(mayGoOn(this.answer()?.points ?? [], this.reason())));
  }

  /** Without an answer the button stays: the server decides. */
  protected load(): void {
    this.http.get<{ points: ControlPoint[]; needs: Need[] }>(`/api/purchase-orders/${this.order().id}/points`).subscribe({ next: a => this.answer.set(a), error: () => this.answer.set(null) });
  }
}

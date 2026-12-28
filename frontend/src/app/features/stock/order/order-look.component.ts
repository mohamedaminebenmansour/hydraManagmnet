import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { map, startWith, switchMap } from 'rxjs';
import { formatDate } from '@app/core/models/cash.model';
import { PurchaseOrder } from '@app/core/models/stock.model';
import { PurchaseService } from '@app/core/services/purchase.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { OrderTableComponent } from './order-table.component';

/** T343: an order read where it is decided: supplier, chantier, dates, lines and prices. It decides nothing itself. */
@Component({
  selector: 'app-order-look',
  imports: [ButtonComponent, LoadingComponent, OrderTableComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (order(); as o) {
      <dl>
        <div><dt>Fournisseur</dt><dd>{{ o.supplierName || 'Pas encore choisi' }}</dd></div>
        <div><dt>Chantier</dt><dd>{{ o.projectName || '—' }}</dd></div>
        <div><dt>Livraison prévue</dt><dd>{{ o.expectedAt ? day(o.expectedAt) : 'Pas de date' }}</dd></div>
        @if (o.number || o.reference; as ref) { <div><dt>Référence</dt><dd>{{ ref }}</dd></div> }
      </dl>
      @if (o.notes) { <p>{{ o.notes }}</p> }
      <app-order-table [order]="o" />
      <hydra-button kind="quiet" icon="more" label="Ouvrir la commande" [link]="'/stock/commandes/' + o.id" />
    } @else if (order() === undefined) { <hydra-loading /> }
    @else { <p role="alert">Cette commande ne s'ouvre pas : vérifiez la connexion, ou demandez le droit « Voir les bons de commande et leurs prix ».</p> }
  `,
  styles: `
    :host { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); justify-items: start; }
    app-order-table { width: 100%; }
    dl { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(180px, 100%), 1fr)); gap: var(--hy-2) var(--hy-4); width: 100%; margin: 0; }
    dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    dd { margin: 0; font-weight: 600; overflow-wrap: anywhere; }
    p { margin: 0; color: var(--hy-ink-2); }
  `,
})
export class OrderLookComponent {
  readonly id = input.required<string>();
  private readonly api = inject(PurchaseService);
  protected readonly day = formatDate;
  /** undefined: still reading. null: refused or not found. */
  protected readonly order = toSignal(toObservable(this.id).pipe(switchMap(id => this.api.getBc(id).pipe(map(o => o as PurchaseOrder | null | undefined), startWith(undefined)))));
}

import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap } from 'rxjs';
import { ChainKind, ChainService } from '@app/core/services/chain.service';
import { ChainComponent } from '@app/shared/ui/chain.component';
import { DossierLinkComponent } from './dossier-link.component';
import { stepLink } from './chain-words';

/** « D'où ça vient, où ça va » of an order, an invoice or a payment (T71). Help, not the record itself: if it cannot be read, nothing is shown. */
@Component({
  selector: 'app-record-chain',
  imports: [ChainComponent, DossierLinkComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `@if (steps().length > 1) { <section aria-label="D'où ça vient, où ça va"><hydra-chain [steps]="steps()" /></section> }
    <p><app-dossier-link [kind]="dossier()" [id]="id()" /></p>`,
  styles: `:host { display: block; } section { padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); } p { margin: var(--hy-2) 0 0; }`,
})
export class RecordChainComponent {
  readonly kind = input.required<ChainKind>();
  readonly id = input.required<string>();
  /** Changes when the record does: the chain is asked again. */
  readonly version = input<unknown>(null);
  private readonly api = inject(ChainService);
  private readonly asked = computed(() => ({ kind: this.kind(), id: this.id(), version: this.version() }));
  private readonly chain = toSignal(toObservable(this.asked).pipe(switchMap(a => this.api.read(a.kind, a.id).pipe(catchError(() => of(null))))));
  protected readonly dossier = computed(() => ({ payments: 'PAYMENT', invoices: 'INVOICE', orders: 'ORDER' } as const)[this.kind()]);
  protected readonly steps = computed(() => (this.chain()?.steps ?? []).map(s => stepLink(s, this.id())));
}

import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { ChainComponent, ChainStep } from '@app/shared/ui/chain.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { ChainLink, OperationApi } from './operation.api';

const WORDS: Record<ChainLink['code'], { label: string; page?: string }> = {
  ORDER: { label: 'Commande', page: '/stock/commandes/' }, DELIVERY: { label: 'Livraison' }, INVOICE: { label: 'Facture', page: '/stock/factures/' },
  VISA: { label: 'Validation', page: '/processes/' }, PAYMENT: { label: 'Mouvement' }, RECEIPT: { label: 'Réception' },
  BANK: { label: 'Banque', page: '/tresorerie/caisses/' }, BOX: { label: 'Caisse', page: '/tresorerie/caisses/' }, SITE: { label: 'Coût du chantier', page: '/projects/' },
};

export const chainSteps = (links: ChainLink[]): ChainStep[] => links.map(l => ({
  label: WORDS[l.code].label, state: l.state, text: l.text, date: l.date, link: l.id && WORDS[l.code].page ? WORDS[l.code].page + l.id : null,
}));

/** « Où c'est allé » (T69): from the order to the bank, for one operation. `<app-money-chain [id]="id" />` */
@Component({
  selector: 'app-money-chain',
  imports: [ChainComponent, ErrorComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Où c'est allé</h2>
    @if (chain.error()) { <hydra-error text="Impossible de lire le parcours." (retry)="chain.reload()" /> }
    @else if (steps(); as list) { <hydra-chain [steps]="list" /> }
    @else { <p>Chargement…</p> }
  `,
  styles: `
    :host { display: block; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2 { margin: 0 0 var(--hy-3); font-size: var(--hy-text-l); } p { margin: 0; color: var(--hy-ink-2); }
  `,
})
export class MoneyChainComponent {
  readonly id = input.required<string>();
  /** Changes when the operation changed: the path is read again. */
  readonly version = input<unknown>(null);
  private readonly api = inject(OperationApi);
  protected readonly chain = rxResource({ params: () => ({ id: this.id(), v: this.version() }), stream: ({ params }) => this.api.chain(params.id) });
  protected readonly steps = computed(() => this.chain.hasValue() ? chainSteps(this.chain.value()) : null);
}

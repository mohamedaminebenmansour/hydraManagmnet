import { ChangeDetectionStrategy, Component, effect, inject, input, signal, untracked } from '@angular/core';
import { PaymentRib, formatRib } from '@app/core/models/party-rib.model';
import { PartyRibService } from '@app/core/services/party-rib.service';

/** V1.5 (D145): on a bank transfer, the RIB to pay (or the one that was paid) and what to check first. */
@Component({
  selector: 'app-payment-rib',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (rib(); as r) {
      @if (r.transfer) {
        <div class="pr" [class.warn]="r.warnings.length > 0">
          @if (r.rib) {
            <div><i class="pi pi-building-columns" aria-hidden="true"></i> {{ r.paid ? 'Viré vers' : 'À virer vers' }}
              <strong>{{ format(r.rib) }}</strong> {{ r.bankName }} @if (r.accountName) { — {{ r.accountName }} }</div>
          } @else if (!r.warnings.length) {
            <div><i class="pi pi-building-columns" aria-hidden="true"></i> Viré sans RIB validé dans HYDRA</div>
          }
          @for (w of r.warnings; track w) {
            <div class="w"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> {{ w }}</div>
          }
        </div>
      }
    }
  `,
  styles: [`
    .pr { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: 10px 14px; margin: 10px 0; background: var(--hy-surface); }
    .pr.warn { border-color: var(--hy-wait); background: var(--hy-wait-soft); }
    .w { color: var(--hy-wait); font-weight: 600; margin-top: var(--hy-1); }
  `],
})
export class PaymentRibComponent {
  private svc = inject(PartyRibService);
  movementId = input.required<string>();
  rib = signal<PaymentRib | null>(null);
  readonly format = formatRib;

  constructor() {
    effect(() => {
      const id = this.movementId();
      untracked(() => this.svc.forMovement(id).subscribe({ next: r => this.rib.set(r), error: () => this.rib.set(null) }));
    }, { allowSignalWrites: true });
  }
}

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
    .pr { border: 1px solid #e2e8f0; border-radius: 10px; padding: 10px 14px; margin: 10px 0; background: #fff; }
    .pr.warn { border-color: #fde68a; background: #fffbeb; }
    .w { color: #92400e; font-weight: 600; margin-top: 4px; }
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

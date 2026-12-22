import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { IconComponent } from '@app/shared/ui/icon.component';

/** Mirrors tn.hydra.cash.operation.DeliveryRefs.View. */
interface Deliveries { refs: string[]; noNumber: boolean; reason: string | null; warnings: string[] }

/** T37 A4 (BL6): the delivery notes a payment pays, and another payment of the same delivery. For who approves it. */
@Component({
  selector: 'app-deliveries',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (seen(); as d) {
      @if (d.refs.length) { <p>{{ d.refs.length > 1 ? 'Bons de livraison' : 'Bon de livraison' }} : <b>{{ d.refs.join(', ') }}</b></p> }
      @if (d.noNumber) { <p class="warn"><hydra-icon name="document" /> <span>Sans numéro de bon de livraison{{ d.reason ? ' : « ' + d.reason + ' »' : '' }}</span></p> }
      @for (w of d.warnings; track w) { <p class="warn"><hydra-icon name="late" /> <span>{{ w }}</span></p> }
    }
  `,
  styles: `
    p { display: flex; gap: var(--hy-2); margin: var(--hy-2) 0 0; font-size: var(--hy-text-s); color: var(--hy-ink-2); overflow-wrap: anywhere; }
    p span { min-width: 0; }
    .warn { font-weight: 600; color: var(--hy-wait); }
  `,
})
export class DeliveriesComponent {
  readonly movementId = input.required<string>();
  private readonly http = inject(HttpClient);
  private readonly reads = inject(AuthService).can(PERM.CASH_READ);
  protected readonly seen = toSignal(toObservable(this.movementId).pipe(
    switchMap(id => this.reads ? this.http.get<Deliveries>(`/api/cash/movements/${id}/deliveries`).pipe(catchError(() => of(null))) : of(null))));
}

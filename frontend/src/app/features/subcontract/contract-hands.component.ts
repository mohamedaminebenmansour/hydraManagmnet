import { ChangeDetectionStrategy, Component, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { qty } from '@app/features/field/site-day-words';
import { HandsApi, HandsSummary } from '@app/features/stock/holder/hands.api';

/** T144 (EM7) « Entre ses mains », on his account before he is paid: the material he has not explained. Nothing is shown when he has nothing of ours. */
@Component({
  selector: 'app-contract-hands',
  imports: [RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (hands(); as h) {
      @if (h.materials) {
        <section aria-label="Entre ses mains">
          <h2>Entre ses mains</h2>
          @for (r of h.open; track r.itemId) {
            <p class="look">{{ r.toExplain! > 0 ? num(r.toExplain!) + ' ' + r.unit + ' à expliquer : ' + r.item : r.item + ' : ' + num(-r.toExplain!) + ' ' + r.unit + ' posés de plus que reçus' }}
              <small>Reçu {{ num(r.received) }} · rendu {{ num(r.returned) }} · posé {{ num(r.laid ?? 0) }} · expliqué {{ num(r.explained) }}</small></p>
          } @empty { @if (h.unknown < h.materials) { <p>Rien à expliquer.</p> } }
          @if (h.unknown) { <p>{{ h.unknown }} {{ h.unknown > 1 ? 'matériels ne se comparent' : 'matériel ne se compare' }} pas encore : il manque le besoin par unité, ou l'article sur la ligne du contrat.</p> }
          <p class="hint">Rien n'est retenu sans la décision d'une personne. @if (opens && h.holderId) { <a [routerLink]="['/stock/chez-qui', h.holderId]">Ouvrir le compte de matériel</a> }</p>
        </section>
      }
    }
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); margin: var(--hy-4) 0; padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); }
    h2, p { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    .look { color: var(--hy-wait); font-weight: 700; overflow-wrap: anywhere; }
    small, .hint { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    a { color: var(--hy-brand); font-weight: 600; }
  `,
})
export class ContractHandsComponent {
  readonly contract = input.required<string>();
  /** Anything that changes when the account does: the line is read again. */
  readonly version = input<unknown>();
  private readonly api = inject(HandsApi);
  protected readonly opens = inject(AuthService).can(PERM.STOCK_VIEW);
  protected readonly hands = signal<HandsSummary | null>(null);
  protected readonly num = qty;

  constructor() { effect(() => { this.version(); this.api.ofContract(this.contract()).subscribe({ next: h => this.hands.set(h), error: () => this.hands.set(null) }); }); }
}

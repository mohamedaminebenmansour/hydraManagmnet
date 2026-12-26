import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { MonthProof } from '@app/core/services/period.service';
import { MoneyComponent } from '@app/shared/ui/money.component';

/** T38 S3 (DC7): « Deux preuves » the day the month was closed. Stored once: a later repair does not change it. */
@Component({
  selector: 'app-month-proofs',
  imports: [MoneyComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h2>Deux preuves, le jour de la clôture</h2>
    <p>{{ sentence() }}</p>
    <ul>
      @for (r of rows(); track r.code) {
        <li [class.open]="r.open > 0"><strong>{{ r.question }}</strong>
          <span>{{ r.lines }} {{ r.lines > 1 ? 'lignes regardées' : 'ligne regardée' }}@if (r.accepted) {, {{ r.accepted }} {{ r.accepted > 1 ? 'acceptées' : 'acceptée' }} avec un motif}</span>
          <span class="end">@if (r.open) { {{ r.open }} {{ r.open > 1 ? 'écarts ouverts' : 'écart ouvert' }}&nbsp;: <b><hydra-money [value]="r.gap" [unit]="true" /></b> } @else { Aucun écart ouvert }</span></li>
      }
    </ul>
  `,
  styles: `
    h2 { margin: var(--hy-4) 0 0; font-size: var(--hy-text); }
    p { margin: var(--hy-1) 0 var(--hy-2); color: var(--hy-ink-2); }
    ul { display: grid; gap: var(--hy-1); margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) auto; gap: 2px var(--hy-3); padding: var(--hy-3) var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); }
    li span { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    li .end { grid-area: 1 / 2 / 3 / 3; align-self: center; text-align: end; font-size: inherit; }
    .open .end { color: var(--hy-bad); }
    @media (max-width: 560px) { li { grid-template-columns: 1fr; } li .end { grid-area: auto; text-align: start; } }
  `,
})
export class MonthProofsComponent {
  readonly rows = input.required<MonthProof[]>();
  protected readonly sentence = computed(() => {
    const open = this.rows().reduce((n, r) => n + r.open, 0);
    return open === 0 ? 'Les deux preuves étaient d\'accord, ou chaque écart était accepté avec un motif.'
      : `${open} ${open > 1 ? 'écarts étaient encore ouverts' : 'écart était encore ouvert'}. Cette photo ne change plus.`;
  });
}

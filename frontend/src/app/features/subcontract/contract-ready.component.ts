import { ChangeDetectionStrategy, Component, effect, inject, input, output, signal } from '@angular/core';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ReadyPage, SubcontractApi } from './subcontract.api';

/**
 * T42 (docs/modules/period/ce-qui-manque.md MB3, MB4): « Il peut commencer ? » What is missing before he works, each line with the place that
 * corrects it. Calculated: nothing is ticked here. Nothing is shown when his work is received, or when he works already and nothing is missing.
 */
@Component({
  selector: 'app-contract-ready',
  imports: [IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (page(); as p) {
      @if (p.missing.length) {
        <section aria-label="Avant de commencer">
          <h2>{{ p.started ? 'Il travaille déjà, il manque encore' : 'Avant de commencer, il manque' }} {{ p.missing.length === 1 ? '1 chose' : p.missing.length + ' choses' }}</h2>
          @if (p.sentence) { <p>{{ p.sentence }}</p> }
          <ul>
            @for (m of p.missing; track $index) {
              <li><span><hydra-icon name="late" /> {{ m.text }}</span><button type="button" class="link" (click)="fix.emit(m.code)">{{ m.doing }}</button></li>
            }
          </ul>
        </section>
      } @else if (!p.started && !p.over) {
        <p class="all"><hydra-icon name="ok" /> Tout est là pour commencer. {{ p.sentence }}</p>
      }
    }
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    h2, p { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    ul { display: grid; gap: var(--hy-1); margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-3); justify-content: space-between; align-items: center; }
    li hydra-icon { color: var(--hy-wait); }
    hydra-icon { margin-inline-end: var(--hy-1); vertical-align: -0.125em; }
    .link { min-height: 44px; padding: 0; border: 0; background: none; color: var(--hy-brand); font: inherit; font-weight: 600; text-align: start; text-decoration: underline; cursor: pointer; }
    .all { color: var(--hy-ok); font-weight: 600; }
  `,
})
export class ContractReadyComponent {
  readonly contract = input.required<string>();
  /** Anything that changes when the contract does: the list is read again. */
  readonly version = input<unknown>();
  /** The part of the page that corrects it: SIGNED, FACTS, SUPPLY or GUARANTEE. */
  readonly fix = output<string>();
  private readonly api = inject(SubcontractApi);
  protected readonly page = signal<ReadyPage | null>(null);

  /** Beside the account: without it the page stays whole. */
  constructor() { effect(() => { this.version(); this.api.ready(this.contract()).subscribe({ next: p => this.page.set(p), error: () => this.page.set(null) }); }); }
}

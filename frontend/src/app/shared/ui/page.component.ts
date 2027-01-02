import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ArabicComponent } from './arabic.component';

/**
 * Frame of a page: title, one sentence, one main action, then the content.
 * `<hydra-page title="Factures"><hydra-button action kind="main" … /> … </hydra-page>`
 * The tabs of the place are drawn by the shell, so every page has them in the same spot.
 */
@Component({
  selector: 'hydra-page',
  imports: [ArabicComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <header>
      <div><h1>{{ title() }}<hydra-ar [of]="title()" /></h1>@if (sub()) { <p>{{ sub() }}</p> }</div>
      <div class="action"><ng-content select="[action]" /></div>
    </header>
    <ng-content />
  `,
  styles: `
    :host { display: block; max-width: 1240px; }
    header { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-3); margin-bottom: var(--hy-4); }
    header > div { min-width: 0; }
    h1 { overflow-wrap: break-word; margin: 0; font-size: var(--hy-title); line-height: 1.15; letter-spacing: -.01em; }
    p { margin: var(--hy-1) 0 0; color: var(--hy-ink-2); }
    .action { display: flex; flex-wrap: wrap; gap: var(--hy-2); margin-left: auto; }
    .action:empty { display: none; }
  `,
})
export class PageComponent {
  readonly title = input.required<string>();
  readonly sub = input('');
}

import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * The shape of what is coming, so the page does not jump. It shows after 300 ms: a quick answer shows nothing in between.
 * `<hydra-loading />` for a list, `[lines]="2"` for a small card.
 */
@Component({
  selector: 'hydra-loading',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <span class="said" role="status">Chargement…</span>
    @for (i of rows(); track i) { <div class="row" aria-hidden="true"><i class="ic"></i><span><i></i><i class="short"></i></span></div> }
  `,
  styles: `
    :host { display: block; animation: come .2s .3s both; }
    .said { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .row { display: flex; align-items: center; gap: var(--hy-3); min-height: 64px; padding: var(--hy-3) var(--hy-4); }
    .row + .row { border-top: 1px solid var(--hy-line); }
    .row span { flex: 1; display: grid; gap: var(--hy-2); }
    i { display: block; height: var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-line); animation: breathe 1.4s infinite alternate; }
    .short { width: 45%; }
    .ic { flex: none; width: 40px; height: 40px; border-radius: var(--hy-r); }
    @keyframes come { from { opacity: 0; } }
    @keyframes breathe { to { opacity: .45; } }
    @media (prefers-reduced-motion: reduce) { i { animation: none; } }
  `,
})
export class LoadingComponent {
  readonly lines = input(4);
  protected readonly rows = computed(() => Array.from({ length: this.lines() }, (_, i) => i));
}

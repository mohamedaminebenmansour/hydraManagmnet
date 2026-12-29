import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/**
 * T357: the one way to wait. Under one second nothing shows, so a quick answer never blinks; then the shape of what is coming, so the page does not jump.
 * `<hydra-loading />` for a list, `[lines]="2"` for a small card; `shape="page"` for a whole page; `shape="small"` for a part of unknown size: a circle and a word.
 */
@Component({
  selector: 'hydra-loading',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '[class.small]': "shape() === 'small'" },
  template: `
    <span class="said" role="status">{{ text() }}</span>
    @if (shape() === 'small') { <b class="turn" aria-hidden="true"></b> }
    @else {
      @if (shape() === 'page') { <div class="top" aria-hidden="true"><i class="title"></i><i class="short"></i><div class="cards"><i></i><i></i><i></i></div></div> }
      @for (i of rows(); track i) { <div class="row" aria-hidden="true"><i class="ic"></i><span><i></i><i class="short"></i></span></div> }
    }
  `,
  styles: `
    :host { display: block; animation: come .2s 1s both; }
    :host(.small) { display: flex; flex-direction: row-reverse; justify-content: flex-end; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); color: var(--hy-ink-2); }
    :host(:not(.small)) .said { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .turn { flex: none; width: 1.2em; height: 1.2em; border: 2px solid var(--hy-line); border-top-color: var(--hy-brand); border-radius: 50%; animation: turn .9s linear infinite; }
    .row { display: flex; align-items: center; gap: var(--hy-3); min-height: 64px; padding: var(--hy-3) var(--hy-4); }
    .row + .row { border-top: 1px solid var(--hy-line); }
    .row span, .top { flex: 1; display: grid; gap: var(--hy-2); }
    .top { gap: var(--hy-3); margin-bottom: var(--hy-4); }
    .cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(160px, 1fr)); gap: var(--hy-3); }
    .cards i { height: 88px; border-radius: var(--hy-r-l); }
    i { display: block; height: var(--hy-3); border-radius: var(--hy-r-s); background: var(--hy-line); animation: breathe 1.4s infinite alternate; }
    .title { width: min(320px, 70%); height: var(--hy-6); }
    .short { width: 45%; }
    .ic { flex: none; width: 40px; height: 40px; border-radius: var(--hy-r); }
    @keyframes come { from { opacity: 0; } }
    @keyframes breathe { to { opacity: .45; } }
    @keyframes turn { to { transform: rotate(1turn); } }
    @media (prefers-reduced-motion: reduce) { i { animation: none; } .turn { animation-duration: 3s; } }
  `,
})
export class LoadingComponent {
  readonly shape = input<'list' | 'page' | 'small'>('list');
  readonly lines = input(4);
  readonly text = input('Chargement…');
  protected readonly rows = computed(() => Array.from({ length: this.lines() }, (_, i) => i));
}

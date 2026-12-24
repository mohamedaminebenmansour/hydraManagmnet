import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';

/** The dark squares as one drawing: « M x y h1v1h-1z » each. */
export const squares = (rows: string[]): string =>
  rows.map((r, y) => [...r].map((c, x) => (c === '1' ? `M${x} ${y}h1v1h-1z` : '')).join('')).join('');

/** An image to scan, from the lines of 0 and 1 of the server (`common/QrSquares`). Black on white in every theme: phones read it best. */
@Component({
  selector: 'hydra-qr',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <svg [attr.viewBox]="'0 0 ' + rows().length + ' ' + rows().length" role="img" [attr.aria-label]="label()" shape-rendering="crispEdges">
      <rect width="100%" height="100%" /><path [attr.d]="drawing()" /></svg>
  `,
  styles: `
    svg { display: block; width: min(220px, 70vw); margin: var(--hy-2) 0; border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    rect { fill: white; }
    path { fill: black; }
  `,
})
export class QrComponent {
  readonly rows = input.required<string[]>();
  /** What to scan it with, for a person who does not see it. */
  readonly label = input.required<string>();
  protected readonly drawing = computed(() => squares(this.rows()));
}

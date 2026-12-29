import { ChangeDetectionStrategy, Component, computed, input, signal } from '@angular/core';
import { placeSay } from '@app/shared/forms/stretch-words';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { GROUND_MODES, GroundMode, fifths, groundsOf } from './ground-words';
import { LinePoint } from './place.api';

/** T369: « Terre », « Rocher » or « Les deux », and the sand. Earth is written on the page, so that a rock forgotten is seen before sending. */
@Component({
  selector: 'app-ground-choice',
  imports: [ArabicComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div role="radiogroup" aria-label="Terre ou rocher" class="row">@for (m of modes; track m.mode) { <button type="button" role="radio" [attr.aria-checked]="mode() === m.mode" [class.on]="mode() === m.mode" (click)="mode.set(m.mode)">{{ m.label }}<hydra-ar [of]="m.label" /></button> }</div>
    @if (mode() === 'BOTH') {
      <p>Touchez les morceaux en rocher :</p>
      <div class="pieces" role="group" aria-label="Morceaux en rocher">@for (p of pieces(); track $index) {
        <button type="button" [attr.aria-pressed]="rock().has($index)" [class.on]="rock().has($index)" (click)="press($index)"><b>{{ rock().has($index) ? 'Rocher' : 'Terre' }}</b><small>jusqu'à {{ place(p.to) }}</small></button> }</div>
    }
    <label><input #s type="checkbox" [checked]="sand()" (change)="sand.set(s.checked)" /> <span>{{ mode() === 'BOTH' ? 'Sable mis dans le rocher' : 'Sable mis sur ce morceau' }}</span></label>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    .row { display: grid; grid-template-columns: repeat(3, 1fr); gap: var(--hy-2); }
    .pieces { display: grid; grid-template-columns: repeat(auto-fit, minmax(96px, 1fr)); gap: var(--hy-2); }
    button { min-height: 56px; padding: var(--hy-1); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    button.on { border-color: var(--hy-brand); background: var(--hy-brand); color: var(--hy-on-brand); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    small { display: block; font-size: var(--hy-text-s); font-weight: 400; }
    p { margin: 0; }
    label { display: flex; align-items: center; gap: var(--hy-3); min-height: var(--hy-touch); font-weight: 600; cursor: pointer; }
    input { width: 22px; height: 22px; }
  `,
})
export class GroundChoiceComponent {
  readonly from = input.required<number>();
  readonly to = input.required<number>();
  readonly points = input<LinePoint[]>([]);
  protected readonly modes = GROUND_MODES;
  protected readonly mode = signal<GroundMode>('EARTH');
  protected readonly rock = signal<ReadonlySet<number>>(new Set());
  protected readonly sand = signal(false);
  protected readonly pieces = computed(() => fifths(this.from(), this.to()));
  /** Read by the form when it saves. */
  readonly said = computed(() => groundsOf(this.mode(), this.from(), this.to(), this.rock(), this.sand()));

  protected place(pk: number): string { return placeSay(this.points(), pk); }
  protected press(i: number): void { this.rock.update(s => { const n = new Set(s); if (!n.delete(i)) n.add(i); return n; }); }
}

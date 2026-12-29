import { ChangeDetectionStrategy, Component, computed, effect, input, output, signal, untracked } from '@angular/core';
import { FieldComponent } from './field.component';
import { StretchBody, StretchLine, pkOf, stretchSay } from './stretch-words';

/**
 * T360 « Où ? »: the stretch of a quantity. What « Jusqu'où ? » said that day is one press; else the line, the step and two points.
 * Nothing is chosen for the person, except the only stretch said that day.
 */
@Component({
  selector: 'hydra-stretch',
  imports: [FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-field label="Où, sur la ligne" [for]="inputId()" [optional]="true" help="Les mêmes mètres ne comptent qu'une fois.">
      <select #w [id]="inputId()" class="hy-input" (change)="pick(w.value)">
        <option value="" [selected]="choice() === ''">Je ne dis pas où</option>
        @for (s of offered(); track $index) { <option [value]="'S' + $index" [selected]="choice() === 'S' + $index">{{ say(s) }}</option> }
        @for (l of lines(); track l.id) { <option [value]="l.id" [selected]="choice() === l.id">{{ offered().length ? 'Un autre endroit sur ' : 'Sur ' }}{{ l.name }}…</option> }
      </select>
    </hydra-field>
    @if (line(); as l) {
      <hydra-field label="Étape" [for]="inputId() + '-step'"><select #s [id]="inputId() + '-step'" class="hy-input" (change)="step.set(s.value)">@for (x of l.steps; track x) { <option [value]="x" [selected]="x === step()">{{ x }}</option> }</select></hydra-field>
      <div class="two">
        <hydra-field label="Depuis le point" [for]="inputId() + '-from'"><select #f [id]="inputId() + '-from'" class="hy-input" (change)="from.set(f.value)">@for (x of l.points; track x.label) { <option [value]="x.label" [selected]="x.label === from()">{{ x.label }}</option> }</select></hydra-field>
        <hydra-field label="Et après (m)" [for]="inputId() + '-fm'" [optional]="true"><input #a [id]="inputId() + '-fm'" class="hy-input num" inputmode="decimal" [value]="fromMore()" (input)="fromMore.set(a.value)" /></hydra-field>
        <hydra-field label="Jusqu'au point" [for]="inputId() + '-to'"><select #t [id]="inputId() + '-to'" class="hy-input" (change)="to.set(t.value)">@for (x of l.points; track x.label) { <option [value]="x.label" [selected]="x.label === to()">{{ x.label }}</option> }</select></hydra-field>
        <hydra-field label="Et après (m)" [for]="inputId() + '-tm'" [optional]="true"><input #b [id]="inputId() + '-tm'" class="hy-input num" inputmode="decimal" [value]="toMore()" (input)="toMore.set(b.value)" /></hydra-field>
      </div>
      <p role="status" [class.bad]="!value()">{{ value() ? say(value()!) : 'La fin doit être plus loin que le début.' }}</p>
    }
  `,
  styles: `
    :host, .two { display: grid; gap: var(--hy-3); min-width: 0; }
    .two { grid-template-columns: repeat(2, minmax(0, 1fr)); align-items: end; }
    select { min-width: 0; width: 100%; text-overflow: ellipsis; }
    .num { text-align: end; }
    p { margin: 0; font-weight: 600; } .bad { color: var(--hy-bad); }
  `,
})
export class StretchComponent {
  readonly inputId = input.required<string>();
  readonly lines = input.required<readonly StretchLine[]>();
  /** null: not said. undefined: being written, cannot be sent yet. */
  readonly said = output<StretchBody | null | undefined>();
  protected readonly offered = computed(() => this.lines().flatMap(l => l.seen));
  protected readonly choice = signal('');
  protected readonly line = computed(() => this.lines().find(l => l.id === this.choice()) ?? null);
  protected readonly step = signal('');
  protected readonly from = signal('');
  protected readonly fromMore = signal('');
  protected readonly to = signal('');
  protected readonly toMore = signal('');
  protected readonly value = computed<StretchBody | null | undefined>(() => {
    const l = this.line();
    if (!l) return this.choice().startsWith('S') ? this.offered()[+this.choice().slice(1)] ?? null : null;
    const fromPk = pkOf(l.points, this.from(), this.fromMore()), toPk = pkOf(l.points, this.to(), this.toMore());
    return fromPk !== null && toPk !== null && toPk > fromPk ? { lineId: l.id, step: this.step(), fromPk, toPk } : undefined;
  });

  constructor() {
    effect(() => { const one = this.offered().length === 1; untracked(() => this.choice.set(one ? 'S0' : '')); });
    effect(() => { const v = this.value(); untracked(() => this.said.emit(v)); });
  }

  protected say(s: StretchBody): string { return stretchSay(this.lines(), s); }
  protected pick(id: string): void {
    this.choice.set(id);
    const l = this.line();
    if (l) { this.step.set(l.steps[0] ?? ''); this.from.set(l.points[0].label); this.to.set(l.points.at(-1)!.label); this.fromMore.set(''); this.toMore.set(''); }
  }
}

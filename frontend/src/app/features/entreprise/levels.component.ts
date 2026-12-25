import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { FieldComponent } from '@app/shared/forms/field.component';
import { MoneyInputComponent } from '@app/shared/forms/money-input.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { Level } from './size-circuit.api';

/** The levels of a circuit, in order (T163, T164): a role and the amount up to which it decides alone. The last one has no limit and never leaves. */
@Component({
  selector: 'app-levels',
  imports: [ButtonComponent, FieldComponent, MoneyInputComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <ol [attr.aria-label]="label()">
      @for (l of levels(); track $index; let i = $index, last = $last) {
        <li>
          <hydra-field [label]="'Niveau ' + (i + 1)" [for]="inputId() + '-role-' + i">
            <select class="hy-input" [id]="inputId() + '-role-' + i" [value]="l.role" (change)="change(i, { role: $any($event.target).value })">
              @for (r of roles(); track r.code) { <option [value]="r.code" [selected]="r.code === l.role">{{ r.label }}</option> }
            </select>
          </hydra-field>
          @if (last) { <p>Décide sans limite. Ce dernier visa n'est jamais passé.</p> }
          @else {
            <hydra-field label="Décide jusqu'à (TND)" [for]="inputId() + '-upto-' + i"><hydra-money-input [inputId]="inputId() + '-upto-' + i" [value]="l.upTo" (valueChange)="change(i, { upTo: $event })" /></hydra-field>
            <hydra-button icon="remove" label="Enlever" (press)="remove(i)" />
          }
        </li>
      }
    </ol>
    @if (levels().length < 5) { <hydra-button icon="add" label="Ajouter un niveau" (press)="add()" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); justify-items: start; }
    ol { display: grid; gap: var(--hy-3); width: 100%; margin: 0; padding: 0; list-style: none; }
    li { display: grid; grid-template-columns: minmax(0, 1fr) minmax(0, 1fr) auto; gap: var(--hy-3); align-items: end; padding-bottom: var(--hy-3); border-bottom: 1px solid var(--hy-line); }
    p { align-self: center; grid-column: span 2; margin: 0; color: var(--hy-ink-2); }
    @media (max-width: 860px) { li { grid-template-columns: 1fr; align-items: start; } p { grid-column: auto; } }
  `,
})
export class LevelsComponent {
  readonly inputId = input.required<string>();
  readonly label = input('Les niveaux, dans l\'ordre');
  readonly roles = input.required<{ code: string; label: string }[]>();
  /** The amount under which nobody is asked: the first limit is above it. */
  readonly free = input(0);
  readonly levels = model.required<Level[]>();

  protected change(i: number, part: Partial<Level>): void { this.levels.update(list => list.map((l, n) => n === i ? { ...l, ...part } : l)); }
  protected remove(i: number): void { this.levels.update(list => list.filter((_, n) => n !== i)); }

  /** Before the last one: twice the limit below it, the first role not used yet. */
  protected add(): void {
    this.levels.update(list => {
      const before = list.length > 1 ? list[list.length - 2].upTo ?? 0 : this.free();
      const role = this.roles().find(r => !list.some(l => l.role === r.code))?.code ?? '';
      return [...list.slice(0, -1), { role, upTo: Math.max(before * 2, 1000) }, list[list.length - 1]];
    });
  }
}

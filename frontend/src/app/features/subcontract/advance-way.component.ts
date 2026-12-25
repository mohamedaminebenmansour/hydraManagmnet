import { ChangeDetectionStrategy, Component, computed, input, model } from '@angular/core';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AdvanceWay } from './subcontract.api';
import { ADVANCE_WAYS, advanceError, readNumber } from './subcontract-words';

/** T167 (AS5): the one question « Comment l'avance se reprend-elle ? », in the contract form and on the account. */
@Component({
  selector: 'app-advance-way',
  imports: [FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-field label="Comment l'avance se reprend-elle ?" for="aw-way" help="Recopiez ce que dit le contrat. HYDRA propose le montant à chaque situation.">
      <select #w id="aw-way" class="hy-input" (change)="way.set($any(w.value))">
        @for (o of ways; track o.value) { <option [value]="o.value" [selected]="o.value === way()">{{ o.label }}</option> }
      </select>
    </hydra-field>
    @if (way() !== 'ONCE') {
      <hydra-field [label]="way() === 'SHARE' ? 'Part de chaque situation (%)' : 'Montant par situation (TND)'" for="aw-value" [error]="tried() ? error() : null">
        <input #v id="aw-value" class="hy-input num" inputmode="decimal" [value]="value()" (input)="value.set(v.value)" />
      </hydra-field>
    }
  `,
  styles: `:host { display: grid; gap: var(--hy-4); }`,
})
export class AdvanceWayComponent {
  readonly way = model.required<AdvanceWay>();
  readonly value = model.required<string>();
  readonly tried = input(false);
  protected readonly ways = ADVANCE_WAYS;
  protected readonly error = computed(() => advanceError(this.way(), readNumber(this.value())));
}

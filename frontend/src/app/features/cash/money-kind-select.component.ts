import { Component, model } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SelectModule } from 'primeng/select';
import { MONEY_KIND_LABELS, MoneyKind } from '@app/core/models/cash.model';

/**
 * V1.1 (R2) — « Type d'argent » for money coming in. Only « Argent réel » is the company's money; a loan, a caution
 * or an advance must be given back, so the balance shows it apart (« dont non réel »). A transfer between our own
 * cash boxes is always « Mouvement interne » (set by the server), so this field is not shown for it.
 */
@Component({
  selector: 'app-money-kind-select',
  standalone: true,
  imports: [FormsModule, SelectModule],
  template: `
    <div class="field">
      <label for="mk-select">Type d'argent</label>
      <p-select inputId="mk-select" [options]="options" optionValue="value" optionLabel="label"
                [(ngModel)]="kind" styleClass="w-100" />
      <small class="field-hint">Un prêt, une caution ou une avance ne sont pas de l'argent gagné : ils seront à rendre.</small>
    </div>
  `,
})
export class MoneyKindSelectComponent {
  kind = model<MoneyKind>('REAL');
  options = (Object.keys(MONEY_KIND_LABELS) as MoneyKind[])
    .filter(k => k !== 'INTERNAL')
    .map(value => ({ value, label: MONEY_KIND_LABELS[value] }));
}

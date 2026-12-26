import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { InputTextModule } from 'primeng/inputtext';
import { SelectModule } from 'primeng/select';
import { FIELD_TYPE_OPTIONS, PayField } from '@app/core/models/voucher.model';
import { ButtonComponent } from '@app/shared/ui/button.component';

/** V1.9 (D150) — the list of fields a payment mode (or every bon) asks. Emits a new list at each change. */
@Component({
    selector: 'app-fields-editor',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [ButtonComponent, FormsModule, InputTextModule, SelectModule],
    template: `
    @for (f of fields(); track $index) {
      <div class="row">
        <input pInputText class="name" [ngModel]="f.label" (ngModelChange)="set($index, { label: $event })" maxlength="60"
               placeholder="Nom du champ" aria-label="Nom du champ" />
        <p-select [options]="types" optionLabel="label" optionValue="value" [ngModel]="f.type" appendTo="body"
                  (ngModelChange)="set($index, { type: $event })" ariaLabel="Type du champ" />
        <label class="chk"><input type="checkbox" [ngModel]="f.required" (ngModelChange)="set($index, { required: $event })" /> Obligatoire</label>
        <hydra-button label="Retirer" icon="remove" kind="quiet" (press)="remove($index)" />
        @if (f.key === 'ref') { <small>Sert aussi à retrouver la ligne du relevé bancaire.</small> }
        @if (f.type === 'CHOICE') {
          <input pInputText class="opts" [ngModel]="f.options.join(', ')" (change)="options($index, $event)"
                 placeholder="Choix séparés par une virgule : Banque A, Banque B" aria-label="Choix possibles" />
        }
      </div>
    }
    @if (fields().length < 8) {
      <hydra-button label="Ajouter un champ" icon="add" kind="quiet" (press)="add()" />
    }
  `,
    styles: [`
    .row { display: flex; align-items: center; gap: var(--hy-2); flex-wrap: wrap; padding: 6px 0; border-bottom: 1px solid var(--hy-line); }
    .name { flex: 1 1 180px; }
    .opts { flex: 1 1 100%; }
    .chk { display: inline-flex; align-items: center; gap: 6px; font-size: var(--hy-text); min-height: 32px; }
    small { flex: 1 1 100%; color: var(--hy-ink-2); }
  `]
})
export class FieldsEditorComponent {
  fields = input.required<PayField[]>();
  fieldsChange = output<PayField[]>();
  readonly types = FIELD_TYPE_OPTIONS;

  set(i: number, change: Partial<PayField>): void {
    this.fieldsChange.emit(this.fields().map((f, n) => n === i ? { ...f, ...change } : f));
  }

  options(i: number, e: Event): void {
    this.set(i, { options: (e.target as HTMLInputElement).value.split(',').map(o => o.trim()).filter(o => o) });
  }

  add(): void {
    this.fieldsChange.emit([...this.fields(), { key: null, label: '', type: 'TEXT', required: false, options: [] }]);
  }

  remove(i: number): void {
    this.fieldsChange.emit(this.fields().filter((_, n) => n !== i));
  }
}

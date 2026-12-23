import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { localDay } from '@app/core/models/payable.model';

export interface Paper { number: string; day: string }
export const newPaper = (): Paper => ({ number: '', day: localDay(new Date()) });
export const paperOk = (p: Paper): boolean => !!p.number.trim() && !!p.day;

/** Number and date of a certificate, the same two questions for the ones given and received. */
@Component({
  selector: 'app-paper-form',
  imports: [DateInputComponent, FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-field label="N° de l'attestation" for="pp-number" [help]="help()" [error]="tried() && !paper().number.trim() ? 'Recopiez le numéro.' : ''">
      <input #n id="pp-number" class="hy-input" maxlength="60" autocomplete="off" [value]="paper().number" (input)="paper.set({ number: n.value, day: paper().day })" />
    </hydra-field>
    <hydra-field label="Date de l'attestation" for="pp-day" [error]="tried() && !paper().day ? 'Indiquez la date.' : ''">
      <hydra-date-input inputId="pp-day" [value]="paper().day" (valueChange)="paper.set({ number: paper().number, day: $event })" />
    </hydra-field>
  `,
  styles: `:host { display: grid; grid-template-columns: repeat(auto-fit, minmax(200px, 1fr)); gap: var(--hy-3); align-items: start; }`,
})
export class PaperFormComponent {
  readonly paper = model.required<Paper>();
  readonly tried = input(false);
  readonly help = input('');
}

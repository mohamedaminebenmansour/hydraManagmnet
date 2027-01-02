import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { FuelFrom } from './site-day.api';

/** T444 (docs/modules/stock/gasoil-du-depot.md GD1, GD7): one question for all the litres of the sheet; the last answer is already chosen. */
@Component({
  selector: 'app-day-fuel',
  imports: [ArabicComponent, IconComponent, PhotosComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <h3 id="day-fuel-ask">D'où vient le gasoil ?<hydra-ar [of]="'D\\'où vient le gasoil ?'" /></h3>
    <div class="ways" role="group" aria-labelledby="day-fuel-ask">
      <button type="button" [attr.aria-pressed]="from() === 'STORE'" (click)="from.set('STORE')"><hydra-icon name="stock" /> <span>De notre dépôt<hydra-ar [of]="'De notre dépôt'" /></span></button>
      <button type="button" [attr.aria-pressed]="from() === 'STATION'" (click)="from.set('STATION')"><hydra-icon name="money" /> <span>D'une station<hydra-ar [of]="'D\\'une station'" /></span></button>
    </div>
    @if (from() === 'STORE') { <p>Le magasinier confirme la sortie. Vous n'écrivez rien de plus.</p> }
    @if (from() === 'STATION' && left() > 0) { <hydra-photos label="Ticket de la station" hint="facultatif" [pdf]="true" [max]="left()" [(files)]="files" /> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    p { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .ways { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-2); }
    button { display: inline-flex; align-items: center; justify-content: center; gap: var(--hy-2); min-height: var(--hy-touch-site); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line);
      border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 600 var(--hy-text)/1.2 var(--hy-font); cursor: pointer; }
    button[aria-pressed='true'] { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand); }
    button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
  `,
})
export class DayFuelComponent {
  readonly from = model<FuelFrom | ''>('');
  readonly files = model<File[]>([]);
  /** How many tickets this sheet may still take. */
  readonly left = input(3);
}

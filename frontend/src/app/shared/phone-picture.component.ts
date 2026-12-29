import { ChangeDetectionStrategy, Component, computed, input, output } from '@angular/core';
import { PictureComponent, PictureName } from '@app/shared/ui/picture.component';

/** What HYDRA chose for a trade, from the words of its name (docs/modules/field/images-telephone.md). */
export interface TradeRule { picture: PictureName; ar: string | null; en: string | null }

export const TRADE_PICTURES: Partial<Record<PictureName, string>> = {
  mason: 'Maçon', pipeman: 'Poseur de conduites', concrete: 'Béton et ferraillage', digger: 'Conducteur d\'engin', driver: 'Chauffeur', labour: 'Ouvrier',
};
export const WORK_PICTURES: Partial<Record<PictureName, string>> = {
  layPipe: 'Pose de conduite', dig: 'Fouille', backfill: 'Remblai', concrete: 'Béton', manhole: 'Regard', valve: 'Vanne', pump: 'Pompe', test: 'Essai', work: 'Autre travail',
};
/** T394: of a step. */
export const STEP_PICTURES: Partial<Record<PictureName, string>> = { ...WORK_PICTURES, mason: 'Maçon' };

/** T140 « Image sur le téléphone »: the picture chosen by HYDRA, or another one. null = HYDRA chooses. */
@Component({
  selector: 'app-phone-picture',
  imports: [PictureComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-picture [name]="chosen() ?? byRule()" />
    <select class="hy-input" [attr.aria-label]="label()" [disabled]="locked()" (change)="picked.emit($any($event.target).value || null)">
      <option value="" [selected]="!chosen()">Choisie par HYDRA : {{ words()[byRule()] }}</option>
      @for (n of names(); track n) { <option [value]="n" [selected]="n === chosen()">{{ words()[n] }}</option> }
    </select>
  `,
  styles: `
    :host { display: flex; align-items: center; gap: var(--hy-2); --picture: 44px; }
    select { flex: 1 1 0; min-width: 0; }
  `,
})
export class PhonePictureComponent {
  readonly label = input('Image sur le téléphone');
  readonly words = input.required<Partial<Record<PictureName, string>>>();
  readonly byRule = input.required<PictureName>();
  readonly chosen = input<PictureName | null>(null);
  readonly locked = input(false);
  readonly picked = output<PictureName | null>();
  protected readonly names = computed(() => Object.keys(this.words()) as PictureName[]);
}

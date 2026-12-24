import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** The drawings of `public/pictures`, the same as in the phone app. One drawing, one meaning; a wrong name does not build. */
export type PictureName = 'backfill' | 'concrete' | 'dig' | 'digger' | 'driver' | 'labour' | 'layPipe' | 'manhole' | 'mason'
  | 'pipeman' | 'pump' | 'test' | 'valve' | 'work';

/** `<hydra-picture name="work" />`: always with its word beside it. Small signs stay `hydra-icon`. */
@Component({
  selector: 'hydra-picture',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<img [src]="'/pictures/' + name() + '.svg'" alt="" width="56" height="56" />`,
  styles: `:host { display: inline-flex; } img { width: var(--picture, 56px); height: var(--picture, 56px); }`,
})
export class PictureComponent {
  readonly name = input.required<PictureName>();
}

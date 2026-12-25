import { ChangeDetectionStrategy, Component, input } from '@angular/core';

/** The drawings of `public/pictures`, the same as in the phone app. One drawing, one meaning; a wrong name does not build. */
export type PictureName = 'approve' | 'backfill' | 'bank' | 'bill' | 'bl' | 'clock' | 'collect' | 'concrete' | 'count' | 'danger' | 'delivery' | 'dig' | 'digger'
  | 'driver' | 'invoice' | 'labour' | 'layPipe' | 'manhole' | 'mason' | 'money' | 'order' | 'paper' | 'pay' | 'pipeman' | 'problem' | 'pump'
  | 'receipt' | 'say' | 'site' | 'stockout' | 'test' | 'transfer' | 'valve' | 'work';

/** `<hydra-picture name="pay" />`: for a daily act or a trade, always with its word beside it. Small signs stay `hydra-icon`. */
@Component({
  selector: 'hydra-picture',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `<img [src]="'/pictures/' + name() + '.svg'" alt="" width="56" height="56" />`,
  styles: `:host { display: inline-flex; } img { width: var(--picture, 56px); height: var(--picture, 56px); }`,
})
export class PictureComponent {
  readonly name = input.required<PictureName>();
}

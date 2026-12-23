import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { AskService } from './ask.service';
import { ButtonComponent } from './button.component';
import { PanelComponent } from './panel.component';

/** The window of `AskService`. Échap, « Annuler » and a click beside it mean no. */
@Component({
  selector: 'hydra-ask',
  imports: [ButtonComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let q = asker.question();
    <hydra-panel kind="window" [title]="q?.title ?? ''" [open]="!!q" (openChange)="!$event && asker.reply(false)">
      <p>{{ q?.text }}</p>
      <hydra-button foot kind="quiet" [label]="q?.no ?? 'Annuler'" (press)="asker.reply(false)" />
      <hydra-button foot [kind]="q?.danger ? 'danger' : 'main'" [label]="q?.yes ?? ''" (press)="asker.reply(true)" />
    </hydra-panel>
  `,
  styles: `p { margin: 0; }`,
})
export class AskComponent {
  protected readonly asker = inject(AskService);
}

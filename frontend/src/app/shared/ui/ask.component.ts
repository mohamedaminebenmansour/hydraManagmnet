import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AskService } from './ask.service';
import { ButtonComponent } from './button.component';
import { PanelComponent } from './panel.component';

/** The window of `AskService`. Échap, « Annuler » and a click beside it mean no. */
@Component({
  selector: 'hydra-ask',
  imports: [ButtonComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @let q = asker.question();
    <hydra-panel kind="window" [title]="q?.title ?? ''" [open]="!!q" (openChange)="!$event && asker.reply(false)">
      <p>{{ q?.text }}</p>
      @if (q?.why; as why) {
        <hydra-field [label]="why" for="ask-why" [help]="(q?.min ?? 3) > 3 ? q?.min + ' lettres au moins' : ''"><textarea #t id="ask-why" class="hy-input" rows="2" maxlength="300" [value]="asker.reason()" (input)="asker.reason.set(t.value)"></textarea></hydra-field>
      }
      <hydra-button foot kind="quiet" [label]="q?.no ?? 'Annuler'" (press)="asker.reply(false)" />
      <hydra-button foot [kind]="q?.danger ? 'danger' : 'main'" [label]="q?.yes ?? ''" [disabled]="!!q?.why && asker.reason().trim().length < (q?.min ?? 3)" (press)="asker.reply(true)" />
    </hydra-panel>
  `,
  styles: `p { margin: 0; } hydra-field { display: block; margin-top: var(--hy-3); }`,
})
export class AskComponent {
  protected readonly asker = inject(AskService);
}

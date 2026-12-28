import { NgTemplateOutlet } from '@angular/common';
import { ChangeDetectionStrategy, Component, TemplateRef, computed, input, output } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Decision } from '@app/core/services/decisions.service';
import { ACT, nameOf } from './decision-words';

/** T343: what is decided, opened beside the list, with its button. A file of its own: the home page brings it at the first « Voir » only (VI-2). */
@Component({
  selector: 'hydra-decision-look',
  imports: [NgTemplateOutlet, ButtonComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="name()" [open]="!!item()" (openChange)="$event || closed.emit()">
      @if (item(); as d) {
        <ng-container [ngTemplateOutlet]="look() ?? null" [ngTemplateOutletContext]="{ $implicit: d.subjectId }" />
      }
      @if (item(); as d) {
        <div foot class="group"><hydra-button [kind]="d.insteadOf ? 'plain' : 'main'" icon="approve" [label]="word()" [disabled]="busy() || !d.canApprove" (press)="approve.emit(d)" />
          <span>Pour refuser, fermez : « Refuser » demande la raison.</span></div>
      }
    </hydra-panel>
  `,
  styles: `.group { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); color: var(--hy-ink-2); }`,
})
export class DecisionLookComponent {
  readonly item = input.required<Decision | null>();
  readonly look = input<TemplateRef<unknown>>();
  readonly busy = input(false);
  readonly closed = output<void>();
  readonly approve = output<Decision>();
  protected readonly name = computed(() => { const d = this.item(); return d ? nameOf(d) : ''; });
  protected readonly word = computed(() => { const d = this.item(); return d ? ACT[d.act].button : ''; });
}

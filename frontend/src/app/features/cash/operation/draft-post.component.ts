import { ChangeDetectionStrategy, Component, input, output } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';

/**
 * T126 — the end of a draft receipt or transfer: « Valider », or why this person cannot.
 * The server decides: `refusal` is the sentence it would answer (SELF_POST_LIMIT, `OperationQuery.Draft.otherMustPost`).
 */
@Component({
  selector: 'app-draft-post',
  imports: [ButtonComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (!allowed()) {
      <p class="note"><hydra-icon name="rights" /> Seul un utilisateur autorisé peut comptabiliser cette opération — soumettez-la via un processus d'approbation.</p>
    } @else if (refusal(); as why) {
      <p class="note wait"><hydra-icon name="waiting" /> <span>{{ why }} Elle le trouve dans « Mes actions ».</span></p>
    } @else {
      <hydra-button label="Valider (poster)" icon="approve" kind="main" [busy]="busy()" (press)="post.emit()" />
    }
  `,
  styles: `
    :host { display: contents; }
    .note { flex: 1; min-width: 220px; display: flex; align-items: center; gap: var(--hy-2); margin: 0; padding: var(--hy-2) var(--hy-3);
      border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-muted); font-size: var(--hy-text-s); }
    .wait { border-color: var(--hy-wait); background: var(--hy-wait-soft); color: var(--hy-wait); }
  `,
})
export class DraftPostComponent {
  readonly allowed = input.required<boolean>();
  readonly refusal = input.required<string | null>();
  readonly busy = input(false);
  readonly post = output<void>();
}

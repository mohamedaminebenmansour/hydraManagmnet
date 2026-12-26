import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ReasonButtonComponent } from '@app/shared/forms/reason-button.component';
import { AskService } from '@app/shared/ui/ask.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { VoiceApi, VoicePart } from './voice.api';
import { dayHour } from './voice-words';

/** T186 (SK1): under one sound, « Message privé »; and in place of a hidden sound, the line that stays. */
@Component({
  selector: 'app-voice-private',
  imports: [ButtonComponent, IconComponent, ReasonButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (part().hidden; as h) {
      <p class="line"><hydra-icon [name]="h.erased ? 'remove' : 'private'" /><span>
        @if (h.erased) { <strong>Son supprimé</strong> {{ h.by ? 'par ' + h.by : 'par le délai de l\\'entreprise' }}, {{ at(h.at) }}. }
        @else { <strong>Message privé</strong>, masqué par {{ h.by }}, {{ at(h.at) }}. Personne ne peut l'écouter. }
        @if (h.why) { <br />« {{ h.why }} » }</span></p>
      @if (gerant() && !h.erased) {
        <div class="acts"><hydra-button kind="quiet" icon="redo" label="Remettre" [busy]="busy()" (press)="run('Son remis', api.show(message(), part().id))" />
          <hydra-button kind="quiet" icon="remove" label="Supprimer pour toujours" [busy]="busy()" (press)="erase()" /></div>
      }
    } @else if (listens()) {
      <hydra-reason-button [inputId]="'private-' + part().id" icon="private" label="Message privé" ask="Pourquoi masquer ce son ? Personne ne pourra plus l'écouter." [ready]="reasons" [busy]="busy()" (confirmed)="run('Son masqué', api.hide(message(), part().id, $event))" />
    }
    @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
  `,
  styles: `
    :host { display: grid; gap: var(--hy-1); } :host:empty { display: none; }
    p { margin: 0; }
    .line { display: flex; gap: var(--hy-2); padding: var(--hy-2) var(--hy-3); border-radius: var(--hy-r); background: var(--hy-surface-2); color: var(--hy-ink-2); }
    .line strong { color: var(--hy-ink); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .bad { color: var(--hy-bad); font-weight: 600; }
  `,
})
export class VoicePrivateComponent {
  protected readonly api = inject(VoiceApi);
  private readonly msgs = inject(MessageService);
  private readonly asker = inject(AskService);
  private readonly gone = inject(DestroyRef);
  readonly message = input.required<string>();
  readonly part = input.required<VoicePart>();
  readonly listens = input(false);
  readonly gerant = input(false);
  readonly changed = output<void>();
  protected readonly reasons = ['C\'est privé', 'Envoyé par erreur'];
  protected readonly at = dayHour;
  protected readonly busy = signal(false);
  protected readonly problem = signal('');

  protected async erase(): Promise<void> {
    if (await this.asker.ask({ title: 'Supprimer ce son pour toujours ?', text: 'Il ne reviendra pas. La ligne reste, avec la raison et votre nom.', yes: 'Supprimer', danger: true })) this.run('Son supprimé', this.api.erase(this.message(), this.part().id));
  }

  protected run(said: string, call: Observable<unknown>): void {
    if (this.busy()) return;
    this.busy.set(true); this.problem.set('');
    call.pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.msgs.add({ severity: 'success', summary: said }); this.changed.emit(); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'Rien n\'a changé. Réessayez.')); },
    });
  }
}

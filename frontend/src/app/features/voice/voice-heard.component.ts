import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { serverMessage } from '@app/core/services/bank.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { VoiceApi, VoiceHeard } from './voice.api';
import { dayHour } from './voice-words';

/** T186 (SK4): who heard, once a day per person. The gérant only, and only when he asks. */
@Component({
  selector: 'app-voice-heard',
  imports: [ButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (list(); as l) {
      <h3>Qui a écouté</h3>
      @if (l.length) { <ul>@for (h of l; track h.name + h.day) { <li>{{ h.name }}, {{ at(h.firstAt) }}</li> }</ul> } @else { <p>Personne n'a encore écouté ce message ici.</p> }
    } @else { <hydra-button kind="quiet" icon="person" label="Qui a écouté ?" [busy]="busy()" (press)="read()" /> }
    @if (problem()) { <p role="alert">{{ problem() }}</p> }
  `,
  styles: `:host { display: grid; gap: var(--hy-1); justify-items: start; } h3, p, ul { margin: 0; } h3 { font-size: var(--hy-text); } ul { padding-left: var(--hy-4); }`,
})
export class VoiceHeardComponent {
  private readonly api = inject(VoiceApi);
  private readonly gone = inject(DestroyRef);
  readonly message = input.required<string>();
  protected readonly list = signal<VoiceHeard[] | null>(null);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly at = dayHour;

  protected read(): void {
    this.busy.set(true); this.problem.set('');
    this.api.heard(this.message()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: l => { this.busy.set(false); this.list.set(l); },
      error: e => { this.busy.set(false); this.problem.set(serverMessage(e, 'La liste ne se charge pas. Réessayez.')); },
    });
  }
}

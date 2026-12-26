import { ChangeDetectionStrategy, Component, inject, input } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, of, switchMap } from 'rxjs';
import { VoiceSoundComponent } from './voice-sound.component';
import { VoiceApi } from './voice.api';
import { dayHour } from './voice-words';

/** T176 (VM-9) « Dit par… »: the voice a request or a problem comes from, one press away. Nothing when it was typed. */
@Component({
  selector: 'app-voice-origin',
  imports: [VoiceSoundComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @for (o of origins(); track o.id) {
      <div><p><b>Dit par {{ o.sender }}</b> le {{ at(o.saidAt) }}</p>
        @if (o.sound) { <app-voice-sound [message]="o.id" [part]="o.sound" [label]="'Voix de ' + o.sender" /> } @else if (o.erased) { <p class="hint">Son supprimé.</p> }</div>
    }
  `,
  styles: `:host, div { display: grid; gap: var(--hy-2); } :host:empty { display: none; } p { margin: 0; }`,
})
export class VoiceOriginComponent {
  private readonly api = inject(VoiceApi);
  readonly target = input.required<string>();
  protected readonly origins = toSignal(toObservable(this.target).pipe(switchMap(id => this.api.of(id).pipe(catchError(() => of([]))))), { initialValue: [] });
  protected readonly at = dayHour;
}

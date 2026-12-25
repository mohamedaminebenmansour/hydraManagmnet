import { ChangeDetectionStrategy, Component, input, output, signal } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { VoiceRecorderComponent } from '@app/shared/voice-recorder.component';
import { soundFile } from './voice-words';

/** T176: a word or a voice inside a message: the question, the answer, or what the person answered. */
@Component({
  selector: 'app-voice-say',
  imports: [ButtonComponent, VoiceRecorderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <label for="voice-say">{{ ask() }}</label>
    <textarea id="voice-say" class="hy-input" rows="2" maxlength="2000" [value]="words()" (input)="words.set($any($event.target).value)"></textarea>
    <app-voice-recorder (recorded)="voice.set($event)" (recording)="recording.set($event)" />
    @if (files()) { <label class="file"><input type="file" accept="audio/*,.opus,.ogg,.m4a" (change)="file.set($any($event.target).files[0] ?? null)" /> Ou la voix reçue sur WhatsApp</label> }
    <div class="acts"><hydra-button kind="main" icon="send" [label]="label()" [busy]="busy()" [disabled]="recording() || !(words().trim() || voice() || file())" (press)="send()" />
      <hydra-button kind="quiet" label="Annuler" (press)="left.emit()" /></div>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    label { font-weight: 600; }
    .file { display: grid; gap: var(--hy-1); color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .file input { min-height: var(--hy-touch); max-width: 100%; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class VoiceSayComponent {
  readonly ask = input.required<string>();
  readonly label = input.required<string>();
  /** The answer came on WhatsApp: its file can be added. */
  readonly files = input(false);
  readonly busy = input(false);
  readonly said = output<{ text: string; files: File[] }>();
  readonly left = output<void>();
  protected readonly words = signal('');
  protected readonly voice = signal<string | null>(null);
  protected readonly file = signal<File | null>(null);
  protected readonly recording = signal(false);

  protected send(): void {
    const v = this.voice(), f = this.file();
    this.said.emit({ text: this.words().trim(), files: [...(v ? [soundFile(v)] : []), ...(f ? [f] : [])] });
  }
}

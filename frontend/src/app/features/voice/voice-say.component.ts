import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { VoiceRecorderComponent } from '@app/shared/voice-recorder.component';
import { whatsAppLink, whatsAppNumber } from './voice-queue';
import { soundFile } from './voice-words';

/** T176: a word or a voice inside a message: the question, the answer, or what the person answered. */
@Component({
  selector: 'app-voice-say',
  imports: [ButtonComponent, IconComponent, VoiceRecorderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <label for="voice-say">{{ ask() }}</label>
    <textarea id="voice-say" class="hy-input" rows="2" maxlength="2000" [value]="words()" (input)="words.set($any($event.target).value)"></textarea>
    @if (whatsapp(); as w) {
      <label for="voice-phone">Son numéro WhatsApp <small>(facultatif, vu seulement par qui écoute)</small></label>
      <input id="voice-phone" class="hy-input" type="tel" inputmode="tel" autocomplete="off" maxlength="25" placeholder="Sans numéro, WhatsApp demande à qui" [value]="phone() ?? shown(w.phone)" (input)="phone.set($any($event.target).value)" />
      @if (number() === null) { <p class="bad" role="alert"><hydra-icon name="refused" /> Ce numéro n'est pas complet : 8 chiffres, ou l'indicatif du pays avec +.</p> }
      <p class="hint">WhatsApp s'ouvre avec ce texte. C'est vous qui appuyez sur Envoyer. HYDRA garde le texte ici.</p>
    } @else { <app-voice-recorder (recorded)="voice.set($event)" (recording)="recording.set($event)" /> }
    @if (files()) { <label class="file"><input type="file" accept="audio/*,.opus,.ogg,.m4a" (change)="file.set($any($event.target).files[0] ?? null)" /> Ou la voix reçue sur WhatsApp</label> }
    <div class="acts">@if (whatsapp()) { <hydra-button kind="main" icon="open" [label]="label() + ' sur WhatsApp'" [busy]="busy()" [disabled]="!words().trim() || number() === null" [why]="number() === null ? 'Corrigez le numéro.' : 'Écrivez le message.'" (press)="send(true)" /> }
      <hydra-button [kind]="whatsapp() ? 'plain' : 'main'" icon="send" [label]="whatsapp() ? 'C\\'est déjà dit' : label()" [busy]="busy()" [disabled]="recording() || !(words().trim() || voice() || file())" [why]="recording() ? 'Arrêtez le micro pour envoyer.' : 'Dites ou écrivez votre réponse.'" (press)="send()" />
      <hydra-button kind="quiet" label="Annuler" (press)="left.emit()" /></div>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-2); }
    label { font-weight: 600; }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    p { margin: 0; } .bad { color: var(--hy-bad); font-weight: 600; }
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
  /** T185: this person has no HYDRA: the words go by WhatsApp, sent there by the listener. */
  readonly whatsapp = input<{ phone: string | null } | null>(null);
  readonly busy = input(false);
  /** phone: only when it was changed; empty erases it. */
  readonly said = output<{ text: string; files: File[]; phone?: string }>();
  readonly left = output<void>();
  protected readonly words = signal('');
  protected readonly voice = signal<string | null>(null);
  protected readonly file = signal<File | null>(null);
  protected readonly recording = signal(false);
  /** Typed here; null: nothing typed. */
  protected readonly phone = signal<string | null>(null);
  protected readonly number = computed(() => this.phone() === null ? this.whatsapp()?.phone ?? '' : whatsAppNumber(this.phone()!));

  /** 21620123456 is read « +216 20 123 456 ». */
  protected shown(phone: string | null): string { return !phone ? '' : /^216\d{8}$/.test(phone) ? `+216 ${phone.slice(3, 5)} ${phone.slice(5, 8)} ${phone.slice(8)}` : '+' + phone; }

  protected send(open = false): void {
    const text = this.words().trim(), number = this.number(), typed = this.phone() !== null && number !== null ? number : undefined;
    if (open && number !== null) window.open(whatsAppLink(number, text), '_blank', 'noopener');
    const v = this.voice(), f = this.file();
    this.said.emit({ text, files: [...(v ? [soundFile(v)] : []), ...(f ? [f] : [])], ...(typed === undefined ? {} : { phone: typed }) });
  }
}

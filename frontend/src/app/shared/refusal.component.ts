import { ChangeDetectionStrategy, Component, computed, input, output, signal } from '@angular/core';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { VoiceRecorderComponent } from '@app/shared/voice-recorder.component';

/** What the server receives: a reason of the list, words, or both, and perhaps a voice (base64). */
export interface Refusal { code: string | null; reason: string | null; voice: string | null }

/** The codes of answer/RefuseReason; the phone says each one in the language of the person. */
const REASONS: { code: string; label: string; to: 'entry' | 'money' | 'both' }[] = [
  { code: 'PHOTO_UNCLEAR', label: 'Photo illisible', to: 'entry' }, { code: 'QUANTITY', label: 'Quantité à revoir', to: 'entry' },
  { code: 'ARTICLE', label: 'Mauvais article', to: 'entry' }, { code: 'PAPER_MISSING', label: 'Papier manquant', to: 'entry' },
  { code: 'WRONG_SITE', label: 'Mauvais chantier', to: 'entry' }, { code: 'TICKETS_FIRST', label: 'Envoyez d\'abord vos tickets', to: 'money' },
  { code: 'AMOUNT', label: 'Montant à revoir', to: 'both' }, { code: 'ALREADY_SENT', label: 'Déjà envoyé', to: 'both' }, { code: 'CALL', label: 'Appelez le bureau', to: 'both' },
];

/** T141 (docs/modules/field/refus.md): refuse in two presses, with a reason that a person who does not read French understands. */
@Component({
  selector: 'app-refusal',
  imports: [ButtonComponent, VoiceRecorderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <fieldset>
      <legend>Pourquoi ?</legend>
      <div class="reasons">
        @for (r of reasons(); track r.code) {
          <button type="button" [attr.aria-pressed]="code() === r.code" (click)="code.set(code() === r.code ? null : r.code)">{{ r.label }}</button>
        }
      </div>
    </fieldset>
    <label>Ajouter un mot <small>(facultatif si une raison est choisie)</small>
      <input class="hy-input" maxlength="400" [value]="words()" (input)="words.set($any($event.target).value)" /></label>
    <app-voice-recorder (recorded)="voice.set($event)" (recording)="speaking.set($event)" />
    <p>La raison choisie s'affiche sur le téléphone dans la langue de la personne. La voix aide ceux qui ne lisent pas.</p>
    <div class="do">
      <hydra-button kind="danger" icon="refused" label="Confirmer le refus" [busy]="busy()" [disabled]="!ready()" (press)="send()" />
      <hydra-button kind="quiet" label="Retour" [disabled]="busy()" (press)="back.emit()" />
    </div>
  `,
  styles: `
    :host { display: grid; gap: var(--hy-3); }
    fieldset { margin: 0; padding: 0; border: 0; min-width: 0; }
    legend, label { font-size: var(--hy-text-s); font-weight: 600; }
    legend { margin-bottom: var(--hy-2); }
    label { display: grid; gap: var(--hy-1); }
    small, p { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 400; }
    .reasons, .do { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .reasons button { min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: 500 var(--hy-text) var(--hy-font); cursor: pointer; }
    .reasons button[aria-pressed='true'] { border-color: var(--hy-brand); box-shadow: inset 0 0 0 1px var(--hy-brand); font-weight: 700; }
    .reasons button:focus-visible { outline: 3px solid var(--hy-focus); }
  `,
})
export class RefusalComponent {
  readonly to = input.required<'entry' | 'money'>();
  readonly busy = input(false);
  readonly refused = output<Refusal>();
  readonly back = output<void>();
  protected readonly reasons = computed(() => REASONS.filter(r => r.to === 'both' || r.to === this.to()));
  protected readonly code = signal<string | null>(null);
  protected readonly words = signal('');
  protected readonly voice = signal<string | null>(null);
  protected readonly speaking = signal(false);
  protected readonly ready = computed(() => (!!this.code() || !!this.words().trim()) && !this.speaking());

  protected send(): void { this.refused.emit({ code: this.code(), reason: this.words().trim() || null, voice: this.voice() }); }
}

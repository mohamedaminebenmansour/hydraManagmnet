import { ChangeDetectionStrategy, Component, DOCUMENT, DestroyRef, computed, effect, inject, input, model, signal, untracked } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { VoiceRecorderComponent } from '@app/shared/voice-recorder.component';
import { Trouble, TrialApi } from './trial.api';
import { frontVersion, plainAddress } from './trial-words';

/** T189 (docs/modules/trial/spec.md TR6 to TR8) « Un souci ? »: a word or a voice, from any page. What is added alone is shown before it leaves. */
@Component({
  selector: 'app-trouble-panel',
  imports: [ButtonComponent, FieldComponent, IconComponent, PanelComponent, StatusComponent, VoiceRecorderComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Un souci dans HYDRA ?" kind="sheet" [(open)]="open" [dirty]="dirty() || recording()">
      <div class="form">
        <hydra-field label="Qu'est-ce qui ne va pas ?" for="trouble-words"><textarea id="trouble-words" class="hy-input" rows="3" maxlength="1000" placeholder="Un mot suffit" [value]="words()" (input)="words.set($any($event.target).value)"></textarea></hydra-field>
        @if (open()) { <app-voice-recorder (recorded)="voice.set($event)" (recording)="recording.set($event)" /> }
        <p class="hint"><hydra-icon name="info" /> Part avec : la page {{ name() ? '« ' + name() + ' »' : address() }}, la largeur de l'écran, la version et l'heure. Aucun montant, aucune photo de l'écran.</p>
        @if (mine().length) {
          <h3>Vos derniers soucis</h3>
          <ul>
            @for (t of mine(); track t.id) {
              <li><hydra-status [tone]="t.doneAt ? 'ok' : t.answer ? 'info' : 'wait'" [label]="t.doneAt ? 'Réglé' : t.answer ? 'Répondu' : 'Envoyé'" /> <span>{{ t.words ?? 'Votre voix' }}</span>
                @if (t.answer) { <strong>{{ t.answer }}</strong> }</li>
            }
          </ul>
        }
      </div>
      <hydra-button foot kind="main" icon="send" label="Envoyer" [busy]="busy()" [disabled]="recording() || !dirty()" [why]="recording() ? 'Arrêtez le micro pour envoyer.' : 'Dites ou écrivez votre souci.'" (press)="send()" />
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-3); }
    h3, p { margin: 0; } h3 { font-size: var(--hy-text); }
    .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { display: grid; gap: var(--hy-2); margin: 0; padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    li span { overflow-wrap: anywhere; } li strong { flex: 1 1 100%; font-weight: 600; }
  `,
})
export class TroublePanelComponent {
  private readonly api = inject(TrialApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly doc = inject(DOCUMENT);
  readonly open = model(false);
  readonly url = input.required<string>();
  /** The name of the page in the menu: a word of HYDRA, never the title of a record. */
  readonly name = input<string | null>(null);
  protected readonly address = computed(() => plainAddress(this.url()));
  protected readonly words = signal('');
  protected readonly voice = signal<string | null>(null);
  protected readonly recording = signal(false);
  protected readonly busy = signal(false);
  protected readonly mine = signal<Trouble[]>([]);
  protected readonly dirty = computed(() => !!this.words().trim() || !!this.voice());
  /** One souci, one id: pressed twice, or sent again after a cut, it is the same one. */
  private id = crypto.randomUUID();

  constructor() {
    effect(() => {
      if (!this.open()) return;
      untracked(() => { this.words.set(''); this.voice.set(null); this.id = crypto.randomUUID(); });
      this.api.mine().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: list => this.mine.set(list), error: () => this.mine.set([]) });
    });
  }

  protected send(): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.say({ id: this.id, page: this.address(), pageName: this.name(), width: this.doc.defaultView?.innerWidth ?? 0, front: frontVersion(this.doc), words: this.words().trim() || null, voice: this.voice() })
      .pipe(takeUntilDestroyed(this.gone)).subscribe({
        next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Souci envoyé', detail: 'Le gérant le lit. Sa réponse sera ici, sous « Un souci ? ».' }); },
        error: e => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Non envoyé', detail: serverMessage(e, 'Rien n\'est perdu : essayez encore.') }); },
      });
  }
}

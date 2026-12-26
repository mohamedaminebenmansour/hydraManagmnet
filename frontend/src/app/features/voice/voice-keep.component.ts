import { DatePipe } from '@angular/common';
import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subject, catchError, debounceTime, of, switchMap } from 'rxjs';
import { FieldComponent } from '@app/shared/forms/field.component';
import { AlertComponent } from '@app/shared/ui/alert.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { VoiceApi, VoiceKeep } from './voice.api';

/** T186 (SK2): after how many months the sounds are deleted. Empty = never, and it says what the number would do before it is saved. */
@Component({
  selector: 'app-voice-keep',
  imports: [AlertComponent, ButtonComponent, DatePipe, FieldComponent, IconComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (keep(); as k) {
      @if (k.stuck.count > 0) {
        <hydra-alert tone="wait" [title]="(k.stuck.count === 1 ? '1 voix ne va' : k.stuck.count + ' voix ne vont') + ' pas dans le stockage'"
                     [text]="'Depuis le ' + (k.stuck.since | date: 'dd/MM/yyyy') + '. Rien n\\'est perdu : elles restent dans la base et s\\'écoutent. HYDRA réessaie une fois par jour. Demandez à la personne qui tient le serveur de regarder le stockage.'">
          @if (!k.stuck.seen) { <hydra-button kind="plain" label="J'ai compris" (press)="understood()" /> }
        </hydra-alert>
      }
      <h3>Combien de temps garder les sons</h3>
      <hydra-field label="Supprimer un son après (mois), vide = jamais" for="erase-months">
        <input id="erase-months" class="hy-input" type="number" min="1" max="120" placeholder="Jamais" [value]="months() ?? ''" (input)="type($any($event.target).value)" /></hydra-field>
      <p class="hint"><hydra-icon name="info" />
        @if (months() === null) { <span>Aucun son n'est supprimé. HYDRA en garde {{ k.sounds }}.</span> }
        @else if (k.asked === months()) {
          <span>{{ k.old === 0 ? 'Aucun son n\\'est' : k.old === 1 ? '1 son est' : k.old + ' sons sont' }} assez ancien{{ k.old > 1 ? 's' : '' }} aujourd'hui, sur {{ k.sounds }}. Un son supprimé ne revient pas.
            @if (k.months === months()) { La suppression {{ late(k) ? 'est active depuis' : 'commence' }} le {{ k.from | date: 'dd/MM/yyyy' }}. } @else { La suppression commencera sept jours après l'enregistrement. }
            Le délai compte depuis la fin du message, de la demande, du souci, ou depuis le refus. Rien n'est supprimé tant que la chose est ouverte ou contestée.</span>
        }</p>
      <p class="hint">Demandez à votre avocat combien de temps une voix peut, ou doit, être gardée.</p>
    }
  `,
  styles: `:host { display: grid; gap: var(--hy-2); } h3, p { margin: 0; } h3 { font-size: var(--hy-text); } .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); }`,
})
export class VoiceKeepComponent implements OnInit {
  private readonly api = inject(VoiceApi);
  private readonly gone = inject(DestroyRef);
  readonly typed = output<number | null>();
  protected readonly keep = signal<VoiceKeep | null>(null);
  protected readonly months = signal<number | null>(null);
  private readonly ask = new Subject<number>();

  constructor() {
    this.ask.pipe(debounceTime(250), switchMap(n => this.api.keep(n).pipe(catchError(() => of(null)))), takeUntilDestroyed()).subscribe(k => { if (k) this.keep.set(k); });
  }

  ngOnInit(): void { this.api.keep().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: k => { this.keep.set(k); this.months.set(k.months); }, error: () => {} }); }

  protected understood(): void { this.api.stuckSeen().pipe(takeUntilDestroyed(this.gone)).subscribe({ next: k => this.keep.set({ ...this.keep()!, stuck: k.stuck }), error: () => {} }); }
  protected late(k: VoiceKeep): boolean { return !!k.from && new Date(k.from) <= new Date(); }
  protected type(v: string): void {
    const n = v === '' ? null : Number(v);
    this.months.set(n); this.typed.emit(n);
    if (n !== null && n >= 1 && n <= 120) this.ask.next(n);
  }
}

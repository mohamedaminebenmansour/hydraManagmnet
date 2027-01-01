import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { qty } from '../field/site-day-words';
import { PlaceApi, RockPiece } from './place.api';

/** T399 (RC10): what the agent of the client wrote on the page. One answer for all the pieces of the page; those that have another answer are taken off, then answered alone. */
@Component({
  selector: 'app-rock-answer',
  imports: [ButtonComponent, FieldComponent, PanelComponent, PhotosComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="La réponse du client" [(open)]="open" [dirty]="!!agent() || !!files().length">
      <div class="form">
        <div role="group" aria-label="Quel rocher">@for (r of pieces(); track r.id) { <label class="check"><input type="checkbox" [checked]="chosen().includes(r.seenId!)" (change)="flip(r.seenId!)" /><span>{{ metres(r.metres) }} m <small><bdi>{{ r.line }}</bdi>, {{ r.where }}</small></span></label> }</div>
        <div role="radiogroup" aria-label="Sa réponse" class="kinds"><button type="button" role="radio" [attr.aria-checked]="accepted() === true" [class.on]="accepted() === true" (click)="accepted.set(true)">Accepté</button><button type="button" role="radio" [attr.aria-checked]="accepted() === false" [class.on]="accepted() === false" (click)="accepted.set(false)">Refusé</button></div>
        <hydra-field label="Qui a signé pour le client" for="ra-agent"><input #a id="ra-agent" class="hy-input" maxlength="120" autocomplete="off" [value]="agent()" (input)="agent.set(a.value)" /></hydra-field>
        @if (accepted() === false) { <hydra-field label="Pourquoi il refuse" for="ra-why"><input #w id="ra-why" class="hy-input" maxlength="300" [value]="reason()" (input)="reason.set(w.value)" /></hydra-field> }
        @if (own()) { <hydra-field label="Motif pour continuer" for="ra-self" [help]="own()"><input #o id="ra-self" class="hy-input" maxlength="300" [value]="self()" (input)="self.set(o.value)" /></hydra-field> }
        <hydra-photos label="La page signée" hint="Une photo de la page. Elle reste avec ce rocher." [max]="1" [(files)]="files" />
      </div>
      <hydra-button foot kind="main" icon="ok" label="Enregistrer la réponse" [busy]="busy()" [disabled]="!!missing()" [why]="missing()" (press)="save()" />
    </hydra-panel>
  `,
  styleUrl: './place-form.scss',
})
export class RockAnswerComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly projectId = input.required<string>();
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly pieces = signal<RockPiece[]>([]);
  protected readonly chosen = signal<string[]>([]);
  /** Nothing is proposed: the person reads the page. */
  protected readonly accepted = signal<boolean | null>(null);
  protected readonly agent = signal('');
  protected readonly reason = signal('');
  /** RP4: the company asks why one person measured and writes the answer. The words of the server, empty before it asks. */
  protected readonly own = signal('');
  protected readonly self = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly busy = signal(false);
  protected readonly metres = qty;
  protected readonly missing = computed(() => !this.chosen().length ? 'Choisissez au moins un rocher.' : this.accepted() === null ? 'Choisissez « accepté » ou « refusé ».' : !this.agent().trim() ? 'Écrivez qui a signé.' : this.accepted() === false && !this.reason().trim() ? 'Écrivez pourquoi il refuse.' : this.own() && this.self().trim().length < 3 ? 'Écrivez le motif.' : '');

  show(pieces: RockPiece[]): void {
    this.pieces.set(pieces); this.chosen.set(pieces.map(r => r.seenId!));
    this.accepted.set(null); this.agent.set(''); this.reason.set(''); this.own.set(''); this.self.set(''); this.files.set([]);
    this.open.set(true);
  }
  protected flip(id: string): void { this.chosen.update(all => all.includes(id) ? all.filter(x => x !== id) : [...all, id]); }
  protected save(): void {
    if (this.busy() || this.missing()) return;
    this.busy.set(true);
    this.api.answerRock({ projectId: this.projectId(), ids: this.chosen(), accepted: this.accepted()!, agent: this.agent(), reason: this.accepted() ? null : this.reason(), self: this.self().trim() || null }, this.files()[0] ?? null).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: 'Réponse du client enregistrée' }); this.saved.emit(); },
      error: err => { this.busy.set(false); if (err?.error?.code === 'CONTROL_REASON_NEEDED') { this.own.set(serverMessage(err, 'Votre entreprise demande une raison.')); return; } this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}

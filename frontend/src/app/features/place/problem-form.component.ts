import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { DatePipe } from '@angular/common';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { catchError, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { todayInTunis } from '../field/site-day-words';
import { PlaceApi, PlacePage, Problem } from './place.api';
import { instant, lasts, lostSay } from './problem-words';
import { Stretch, WhereComponent } from './where.component';

/** T267 (docs/modules/place/problemes.md): what is stuck, where, a photo. Two touches are enough; what worked last time is shown at once (T270). The words « qui est concerné », never « la faute de ». */
@Component({
  selector: 'app-problem-form',
  imports: [ArabicComponent, ButtonComponent, DateInputComponent, DatePipe, FieldComponent, PanelComponent, PhotosComponent, WhereComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Signaler un problème" [(open)]="open" [dirty]="!!kind() || !!text()">
      <div class="form">
        <div role="radiogroup" aria-label="Sorte de problème" class="kinds">@for (k of page().words.problems; track k) { <button type="button" role="radio" [attr.aria-checked]="k === kind()" [class.on]="k === kind()" (click)="choose(k)">{{ k }}<hydra-ar [of]="k" /></button> }</div>
        @if (before().length) {
          <section class="box" aria-label="Déjà vu"><h3>Déjà vu : ce qui a marché<hydra-ar of="Déjà vu : ce qui a marché" /></h3>
            <ul>@for (b of before(); track b.id) { <li>{{ b.solution }}<small>{{ b.solvedAt | date: 'dd/MM/yyyy' }}, {{ b.project }}{{ b.piece ?? b.line ? ', ' + (b.piece ?? b.line) : '' }} · réglé en {{ long(b.hours) }}{{ lost(b) ? ' · ' + lost(b) : '' }}</small></li> }</ul></section>
        }
        @if (piece(); as p) { <p class="where"><strong>{{ p.name }}</strong></p> } @else {<app-where [lines]="page().lines" [start]="start()" [optional]="true" (said)="where.set($event)" /> }
        <hydra-field label="En quelques mots" for="pf-text" [optional]="true"><textarea #t id="pf-text" class="hy-input" rows="3" maxlength="1000" placeholder="Ex. : l'eau monte plus vite que la pompe" [value]="text()" (input)="text.set(t.value)"></textarea></hydra-field>
        <hydra-photos label="Photo" [max]="3" [(files)]="files" />
        <details><summary>Autre heure, une personne, un sous-traitant</summary>
          <div class="form">
            <div class="two">
              <hydra-field label="Arrivé le" for="pf-day"><hydra-date-input inputId="pf-day" [(value)]="day" /></hydra-field>
              <hydra-field label="Vers" for="pf-hour" [optional]="true"><input #h id="pf-hour" class="hy-input" placeholder="14:30" maxlength="5" [value]="hour()" (input)="hour.set(h.value)" /></hydra-field>
            </div>
            @if (page().readers?.length) { <hydra-field label="Pour qui" for="pf-who" help="Seulement les personnes qui voient ce chantier."><select #w id="pf-who" class="hy-input" (change)="who.set(w.value)"><option value="">Le bureau choisira</option>@for (r of page().readers!; track r.id) { <option [value]="r.id" [selected]="r.id === who()">{{ r.name }}</option> }</select></hydra-field> }
            @if (page().words.parties.length) { <hydra-field label="Qui est concerné" for="pf-party" help="Pour le prévenir et retrouver le travail. HYDRA ne dit jamais à qui est la faute."><select #p id="pf-party" class="hy-input" (change)="party.set(p.value)"><option value="">Personne en particulier</option>@for (x of page().words.parties; track x.id) { <option [value]="x.id" [selected]="x.id === party()">{{ x.name }}</option> }</select></hydra-field> }
          </div></details>
        <label class="check"><input #u type="checkbox" [checked]="urgent()" (change)="urgent.set(u.checked)" /> Le travail est arrêté</label>
      </div>
      <hydra-button foot kind="main" icon="send" label="Signaler" [busy]="busy()" [disabled]="!kind() || where() === undefined" [why]="kind() ? 'Dites où.' : 'Choisissez le problème.'" (press)="save()" />
    </hydra-panel>
  `,
  styleUrl: './place-form.scss',
})
export class ProblemFormComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<PlacePage>();
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly piece = signal<{ id: string; name: string } | null>(null);
  protected readonly start = signal<Stretch | null>(null);
  protected readonly where = signal<Stretch | null | undefined>(null);
  protected readonly kind = signal('');
  protected readonly before = signal<Problem[]>([]);
  protected readonly text = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly day = signal('');
  protected readonly hour = signal('');
  protected readonly who = signal('');
  protected readonly party = signal('');
  protected readonly urgent = signal(false);
  protected readonly busy = signal(false);
  protected readonly long = lasts;
  protected readonly lost = lostSay;
  private id = '';
  private step: string | null = null;

  /** piece: « Réservoir — Voile 3 », instead of a line. */
  show(at: Stretch | null, step: string | null = null, piece: { id: string; name: string } | null = null): void {
    this.piece.set(piece);
    this.id = crypto.randomUUID();
    this.step = step;
    this.start.set(at); this.where.set(at);
    this.kind.set(''); this.before.set([]); this.text.set(''); this.files.set([]); this.day.set(todayInTunis()); this.hour.set(''); this.who.set(''); this.party.set(''); this.urgent.set(false);
    this.open.set(true);
  }

  protected choose(kind: string): void {
    this.kind.set(kind);
    this.before.set([]);
    this.api.before(this.page().projectId!, kind).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: b => { if (this.kind() === kind) this.before.set(b); }, error: () => undefined });
  }

  /** Said now unless another day or hour was written. A photo that does not leave does not lose the problem. */
  protected save(): void {
    const at = this.where(), now = this.day() === todayInTunis() && !this.hour().trim(), when = now ? null : instant(this.day(), this.hour());
    if (this.busy()) return;
    if (!now && !when) { this.msgs.add({ severity: 'warn', summary: 'L\'heure s\'écrit comme 14:30.' }); return; }
    this.busy.set(true);
    this.api.problem({ id: this.id, projectId: this.page().projectId!, kind: this.kind(), text: this.text().trim() || null, lineId: at?.line.id ?? null, step: this.step, fromPk: at?.from ?? null, toPk: at?.to ?? null, pieceId: this.piece()?.id ?? null, lat: null, lng: null, partyId: this.party() || null, happenedAt: when, assignedToId: this.who() || null, urgent: this.urgent() }).pipe(
      switchMap(({ id }) => this.files().reduce((chain, f) => chain.pipe(switchMap(left => this.api.problemPhoto(id, f).pipe(switchMap(() => of(left)), catchError(() => of(left + 1))))), of(0))),
      takeUntilDestroyed(this.gone)).subscribe({
      next: left => {
        this.busy.set(false); this.open.set(false);
        this.msgs.add(left ? { severity: 'warn', summary: 'Problème noté, mais une photo n\'est pas partie. Ajoutez-la dans la fiche.', life: 10000 } : { severity: 'success', summary: 'Problème noté. L\'heure et l\'endroit sont gardés.' });
        this.saved.emit();
      },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}

import { ChangeDetectionStrategy, Component, DestroyRef, inject, input, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { MeetingApi, MeetingPage } from './meeting.api';

const OUTSIDE = '-';

/** T229: one line to say what is decided, always open: « Entrée » adds it and the next one starts. Somebody of the chantier receives a task; the others are named. */
@Component({
  selector: 'app-decide',
  imports: [ButtonComponent, DateInputComponent, FieldComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <form (submit)="$event.preventDefault(); add()">
      <hydra-field class="wide" label="Décision" for="mt-what"><input #w id="mt-what" class="hy-input" maxlength="200" autocomplete="off" placeholder="Ex. : commander les tampons" [value]="what()" (input)="what.set(w.value)" /></hydra-field>
      <hydra-field label="Qui s'en occupe" for="mt-who"><select #q id="mt-who" class="hy-input" (change)="who.set(q.value)">
        <option value="" [selected]="!who()">Choisir</option>
        @for (x of page().people; track x.id) { <option [value]="x.id" [selected]="x.id === who()">{{ x.name }}</option> }
        <option value="-" [selected]="who() === '-'">Hors de la société…</option></select></hydra-field>
      @if (who() === '-') { <hydra-field label="Nom" for="mt-out"><input #o id="mt-out" class="hy-input" maxlength="120" placeholder="Client, bureau d'études…" [value]="outside()" (input)="outside.set(o.value)" /></hydra-field> }
      <hydra-field label="Pour le" for="mt-due" [optional]="true"><hydra-date-input inputId="mt-due" [value]="due()" (valueChange)="due.set($event ?? '')" /></hydra-field>
      <hydra-button type="submit" icon="add" label="Ajouter la décision" [busy]="busy()" />
      @if (problem()) { <p role="alert">{{ problem() }}</p> }
    </form>
  `,
  styles: `
    form { display: flex; flex-wrap: wrap; align-items: end; gap: var(--hy-3); padding: var(--hy-3) var(--hy-4); border-top: 1px solid var(--hy-line); background: var(--hy-ground); }
    hydra-field { flex: 1 1 170px; }
    .wide { flex: 3 1 280px; }
    select, input { width: 100%; }
    p { flex: 1 1 100%; margin: 0; color: var(--hy-bad); font-weight: 600; }
    @media print { form { display: none; } }
  `,
})
export class DecideComponent {
  private readonly api = inject(MeetingApi);
  private readonly gone = inject(DestroyRef);
  readonly page = input.required<MeetingPage>();
  readonly added = output<void>();
  private id = crypto.randomUUID();
  protected readonly what = signal('');
  protected readonly who = signal('');
  protected readonly outside = signal('');
  protected readonly due = signal('');
  protected readonly busy = signal(false);
  protected readonly problem = signal('');

  protected add(): void {
    const p = this.page(), out = this.who() === OUTSIDE;
    const wrong = this.what().trim().length < 3 ? 'Dites ce qui est décidé.' : !this.who() ? 'Choisissez qui s\'en occupe.' : out && this.outside().trim().length < 2 ? 'Dites le nom de cette personne.' : '';
    this.problem.set(wrong);
    if (wrong || this.busy()) return;
    this.busy.set(true);
    this.api.decide({ id: this.id, projectId: p.projectId!, heldOn: p.day, what: this.what().trim(), userId: out ? null : this.who(), outside: out ? this.outside().trim() : null, dueOn: this.due() || null })
      .pipe(takeUntilDestroyed(this.gone)).subscribe({
        next: () => { this.busy.set(false); this.id = crypto.randomUUID(); this.what.set(''); this.added.emit(); document.getElementById('mt-what')?.focus(); },
        error: err => { this.busy.set(false); this.problem.set(serverMessage(err, 'Rien n\'est enregistré. Réessayez.')); },
      });
  }
}

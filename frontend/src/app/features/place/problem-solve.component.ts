import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { todayInTunis } from '../field/site-day-words';
import { PlaceApi, Problem } from './place.api';
import { instant, numberOf } from './problem-words';

/** T268: what solved it, when, and if somebody knows: the hours lost and the cost. Empty is « nobody knows », never zero. */
@Component({
  selector: 'app-problem-solve',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="ended() ? 'Heures perdues et coût' : 'C\\'est réglé'" [(open)]="open" [dirty]="!!solution() || !!hours() || !!cost()">
      <div class="form">
        <p><b>{{ of()?.kind }}</b>@if (of()?.text; as t) {<small>{{ t }}</small>}</p>
        @if (!ended()) {
          <hydra-field label="Qu'est-ce qui l'a réglé ?" for="so-what" help="Quelques mots : ils aideront la prochaine fois, sur un autre chantier."><textarea #s id="so-what" class="hy-input" rows="3" maxlength="1000" placeholder="Ex. : pompe de 3 pouces laissée la nuit" [value]="solution()" (input)="solution.set(s.value)"></textarea></hydra-field>
          <div class="two">
            <hydra-field label="Réglé le" for="so-day"><hydra-date-input inputId="so-day" [(value)]="day" /></hydra-field>
            <hydra-field label="Vers" for="so-hour" [optional]="true"><input #h id="so-hour" class="hy-input" placeholder="16:00" maxlength="5" [value]="hour()" (input)="hour.set(h.value)" /></hydra-field>
          </div>
        }
        <div class="two">
          <hydra-field label="Heures perdues" for="so-lost" [optional]="true"><input #l id="so-lost" class="hy-input num" inputmode="decimal" [value]="hours()" (input)="hours.set(l.value)" /></hydra-field>
          <hydra-field label="Coût environ (TND)" for="so-cost" [optional]="true"><input #c id="so-cost" class="hy-input num" inputmode="decimal" [value]="cost()" (input)="cost.set(c.value)" /></hydra-field>
        </div>
        <small>Heures d'équipe : quatre personnes arrêtées trois heures font 12. Le coût est une note pour comprendre : il n'entre dans aucun compte.</small>
      </div>
      <hydra-button foot kind="main" icon="ok" [label]="ended() ? 'Enregistrer' : 'C\\'est réglé'" [busy]="busy()" [disabled]="!ended() && solution().trim().length < 5" why="Écrivez ce qui a été fait." (press)="save()" />
    </hydra-panel>
  `,
  styleUrl: './place-form.scss',
})
export class ProblemSolveComponent {
  private readonly api = inject(PlaceApi);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  readonly saved = output<void>();
  protected readonly open = signal(false);
  protected readonly of = signal<Problem | null>(null);
  protected readonly ended = computed(() => !this.of()?.open);
  protected readonly solution = signal('');
  protected readonly day = signal('');
  protected readonly hour = signal('');
  protected readonly hours = signal('');
  protected readonly cost = signal('');
  protected readonly busy = signal(false);

  show(p: Problem): void {
    const text = (n: number | null) => n === null ? '' : String(n).replace('.', ',');
    this.of.set(p);
    this.solution.set(''); this.day.set(todayInTunis()); this.hour.set(''); this.hours.set(text(p.lostHours)); this.cost.set(text(p.cost));
    this.open.set(true);
  }

  protected save(): void {
    const lost = numberOf(this.hours()), cost = numberOf(this.cost()), now = this.day() === todayInTunis() && !this.hour().trim(), when = this.ended() || now ? null : instant(this.day(), this.hour());
    if (this.busy()) return;
    if (Number.isNaN(lost) || Number.isNaN(cost)) { this.msgs.add({ severity: 'warn', summary: 'Écrivez un nombre, comme 12 ou 350.' }); return; }
    if (!this.ended() && !now && !when) { this.msgs.add({ severity: 'warn', summary: 'L\'heure s\'écrit comme 14:30.' }); return; }
    this.busy.set(true);
    this.api.solve(this.of()!.id, { solution: this.solution().trim() || null, solvedAt: when, lostHours: lost, cost }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(false); this.open.set(false); this.msgs.add({ severity: 'success', summary: this.ended() ? 'C\'est noté' : 'Réglé. La solution servira la prochaine fois.' }); this.saved.emit(); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: serverMessage(err, 'Rien n\'est enregistré. Réessayez.') }); },
    });
  }
}

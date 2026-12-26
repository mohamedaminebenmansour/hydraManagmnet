import { ChangeDetectionStrategy, Component, DestroyRef, effect, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { DatePipe } from '@angular/common';
import { Subscription } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { StatusComponent } from '@app/shared/ui/status.component';
import { CrewApi, CrewWeek } from './crew.api';
import { weekSay } from './crew-words';

/** T218 « Semaine vérifiée »: somebody read the sheets of the week and agrees. Changed after: it is said, with the days. */
@Component({
  selector: 'app-crew-weeks',
  imports: [ButtonComponent, DatePipe, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (weeks().length) {
      <section aria-labelledby="weeks-title">
        <h2 id="weeks-title">Semaines</h2>
        <ul>
          @for (w of weeks(); track w.from) {
            <li>
              <span class="what"><strong>Du {{ w.from | date: 'dd/MM' }} au {{ w.to | date: 'dd/MM' }}</strong><small>{{ say(w) }}</small></span>
              @if (!w.checkedAt) { <hydra-status tone="wait" label="À vérifier" /> }
              @else if (w.changed.length) { <hydra-status tone="wait" label="Changée après" /> }
              @else { <hydra-status tone="ok" label="Vérifiée" /> }
              @if (w.mayCheck && w.sheets && (!w.checkedAt || w.changed.length)) { <hydra-button icon="approve" [label]="w.checkedAt ? 'Vérifier de nouveau' : 'C\\'est juste'" [busy]="busy() === w.from" (press)="check(w)" /> }
            </li>
          }
        </ul>
        @if (error()) { <p role="alert">{{ error() }}</p> }
      </section>
    }
  `,
  styles: `
    section { margin-top: var(--hy-5); }
    h2 { margin: 0 0 var(--hy-2); font-size: var(--hy-text-l); }
    ul { margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); min-height: 60px; padding: var(--hy-2) var(--hy-4); }
    li + li { border-top: 1px solid var(--hy-line); }
    .what { display: grid; flex: 1 1 200px; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    p { color: var(--hy-bad); font-weight: 600; }
    @media print { hydra-button { display: none; } }
  `,
})
export class CrewWeeksComponent {
  readonly projectId = input.required<string>();
  readonly month = input.required<string>();
  private readonly api = inject(CrewApi);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  protected readonly weeks = signal<CrewWeek[]>([]);
  protected readonly busy = signal('');
  protected readonly error = signal('');
  protected readonly say = weekSay;

  constructor() { effect(() => this.load(this.projectId(), this.month())); }

  private load(projectId: string, month: string): void {
    this.request?.unsubscribe();
    this.request = this.api.weeks({ projectId, month }).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: w => this.weeks.set(w), error: err => this.error.set(serverMessage(err, 'Impossible de lire les semaines.')) });
  }
  protected check(w: CrewWeek): void {
    this.busy.set(w.from);
    this.error.set('');
    this.api.checkWeek(this.projectId(), w.from).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => { this.busy.set(''); this.load(this.projectId(), this.month()); },
      error: err => { this.busy.set(''); this.error.set(serverMessage(err, 'Rien n\'est enregistré. Réessayez.')); },
    });
  }
}

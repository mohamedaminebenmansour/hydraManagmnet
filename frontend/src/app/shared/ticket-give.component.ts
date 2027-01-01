import { ChangeDetectionStrategy, Component, effect, inject, input, model, output, signal, untracked } from '@angular/core';
import { MessageService } from 'primeng/api';
import { Observable } from 'rxjs';
import { TicketService, TicketTaker } from '@app/core/services/ticket.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';

/** T336, « Confier à… »: one touch opens the people who may have this ticket, one touch gives it. */
@Component({
  selector: 'app-ticket-give',
  imports: [ButtonComponent, ErrorComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel kind="window" title="Confier à…" [(open)]="open">
      @if (problem()) { <hydra-error [text]="problem()" (retry)="load()" /> }
      @else if (people(); as list) {
        <ul>
          @for (p of list; track p.id) {
            <li><button type="button" [disabled]="!!sending() || p.id === now()" (click)="give(p)">
              <hydra-icon [name]="sending() === p.id ? 'busy' : 'person'" />
              <span><strong><bdi>{{ p.name }}</bdi></strong><small>{{ p.id === now() ? 'Responsable actuel' : p.role }}</small></span>
            </button></li>
          } @empty { <li>Personne d'autre ne voit les signalements de ce chantier.</li> }
        </ul>
      } @else { <p role="status">Lecture des personnes…</p> }
      <hydra-button foot kind="quiet" label="Retour" (press)="open.set(false)" />
    </hydra-panel>
  `,
  styles: [`
    ul { list-style: none; margin: 0; padding: 0; display: grid; gap: var(--hy-2); }
    button { display: flex; align-items: center; gap: var(--hy-3); inline-size: 100%; min-block-size: var(--hy-touch); padding: var(--hy-2) var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r);
      background: var(--hy-surface); color: var(--hy-ink); font: inherit; text-align: start; cursor: pointer; }
    button:hover:not(:disabled) { border-color: var(--hy-brand); }
    button:disabled { background: var(--hy-ground); color: var(--hy-ink-2); cursor: default; }
    small { display: block; color: var(--hy-ink-2); }
  `],
})
export class TicketGiveComponent {
  private readonly api = inject(TicketService);
  private readonly msgs = inject(MessageService);

  readonly ticket = input.required<string>();
  /** T363: true from the problems of a chantier, where who checks the chantier may give too. */
  readonly place = input(false);
  /** Who has it now. */
  readonly now = input<string | null | undefined>(null);
  readonly open = model(false);
  readonly given = output<void>();

  protected readonly people = signal<TicketTaker[] | null>(null);
  protected readonly problem = signal('');
  protected readonly sending = signal('');

  constructor() { effect(() => { if (this.open()) untracked(() => this.load()); }); }

  protected load(): void {
    this.people.set(null);
    this.problem.set('');
    (this.place() ? this.api.problemPeople(this.ticket()) : this.api.people(this.ticket())).subscribe({ next: p => this.people.set(p), error: e => this.problem.set(e?.error?.message ?? 'Lecture impossible. Réessayez.') });
  }

  protected give(p: TicketTaker): void {
    if (this.sending()) { return; }
    this.sending.set(p.id);
    const sent: Observable<unknown> = this.place() ? this.api.giveProblem(this.ticket(), p.id) : this.api.give(this.ticket(), p.id);
    sent.subscribe({
      next: () => { this.sending.set(''); this.open.set(false); this.msgs.add({ severity: 'success', summary: `Confié à ${p.name}` }); this.given.emit(); },
      error: e => { this.sending.set(''); this.problem.set(e?.error?.message ?? 'Non enregistré. Réessayez.'); },
    });
  }
}

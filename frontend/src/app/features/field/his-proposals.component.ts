import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { dateText } from '@app/shared/forms/date-text';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { Idle } from './site-day.api';
import { qty } from './site-day-words';

/** T384, as GET /api/sub-proposals says it. problem: the label of its kind, null for people and machines. */
export interface HisProposal {
  id: string; projectId: string; contractId: string; company: string; kind: 'TEAM' | 'PROBLEM'; day: string;
  team: { trade: string; count: number; hours: number }[]; machines: { name: string; count: number; hours: number; idle: Idle | null }[]; problem: string | null; note: string | null;
}

const IDLE: Record<Idle, string> = { BREAKDOWN: 'en panne', WAITING: 'en attente', RAIN: 'arrêté par la pluie' };
const NO = [['COUNT', 'Le nombre n\'est pas juste'], ['ABSENT', 'Pas vu sur le chantier'], ['KNOWN', 'Déjà dit au bureau']] as const;

/** T384 (docs/modules/subcontract/compte-du-sous-traitant.md CS16 to CS18): what the subcontractors say of their day. One press and it counts; a no takes a reason of the list. Nothing to answer: nothing is shown. */
@Component({
  selector: 'app-his-proposals',
  imports: [ButtonComponent, ErrorComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    @if (failed()) { <hydra-error text="Impossible de lire ce que disent les sous-traitants." (retry)="load()" /> }
    @if (list().length) {
      <section aria-label="Ce que disent les sous-traitants">
        <h2>{{ list().length === 1 ? 'Un sous-traitant attend votre oui' : list().length + ' envois de sous-traitants attendent votre oui' }}</h2>
        <p>Rien ne compte avant votre réponse.</p>
        <ul>
          @for (p of list(); track p.id) {
            <li>
              <div class="said"><strong>{{ p.company }}, {{ date(p.day) }}</strong>
                @for (t of p.team; track t.trade) { <span>{{ num(t.count) }} {{ t.trade }}, {{ num(t.hours) }} h</span> }
                @for (m of p.machines; track m.name) { <span>{{ num(m.count) }} {{ m.name }}, {{ m.idle ? idle[m.idle] : num(m.hours) + ' h' }}</span> }
                @if (p.problem) { <span>Problème : {{ p.problem }}</span> }
                @if (p.note) { <span>« {{ p.note }} »</span> }</div>
              @if (refusing() === p.id) {
                <div class="acts" role="group" aria-label="Pourquoi non ?">
                  @for (r of no; track r[0]) { @if (p.kind === 'TEAM' || r[0] !== 'COUNT') { <hydra-button [label]="r[1]" [busy]="busy()" (press)="answer(p, false, r[0])" /> } }
                  <hydra-button kind="quiet" label="Retour" (press)="refusing.set(null)" /></div>
              } @else {
                <div class="acts"><hydra-button kind="main" [label]="p.kind === 'TEAM' ? 'Oui, c\\'est juste' : 'Oui, je le signale'" [busy]="busy()" (press)="answer(p, true)" />
                  <hydra-button kind="quiet" label="Non" (press)="refusing.set(p.id)" /></div>
              }
            </li>
          }
        </ul>
      </section>
    }
  `,
  styles: `
    section { display: grid; gap: var(--hy-2); padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); background: var(--hy-wait-soft); }
    h2, p, ul { margin: 0; }
    h2 { font-size: var(--hy-text-m); }
    p { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    ul { display: grid; gap: var(--hy-2); padding: 0; list-style: none; }
    li { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-3); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-surface); }
    .said { display: flex; flex: 1 1 260px; flex-wrap: wrap; gap: 0 var(--hy-3); min-width: 0; overflow-wrap: anywhere; }
    .said strong { flex-basis: 100%; }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class HisProposalsComponent {
  private readonly http = inject(HttpClient);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  /** A yes changed a sheet: the page reads it again. */
  readonly counted = output<void>();
  protected readonly no = NO;
  protected readonly idle = IDLE;
  protected readonly date = dateText;
  protected readonly num = qty;
  protected readonly list = signal<HisProposal[]>([]);
  protected readonly failed = signal(false);
  protected readonly busy = signal(false);
  protected readonly refusing = signal<string | null>(null);

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.http.get<HisProposal[]>('/api/sub-proposals').pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: l => this.list.set(l),
      // The company does not use the part « Sous-traitants »: nothing to say here.
      error: (e: HttpErrorResponse) => this.failed.set(e.status !== 403),
    });
  }

  protected answer(p: HisProposal, accepted: boolean, reason: string | null = null): void {
    this.busy.set(true);
    this.http.post(`/api/sub-proposals/${p.id}/answer`, { answerId: crypto.randomUUID(), accepted, reason }).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => {
        this.end(p);
        this.msgs.add({ severity: 'success', summary: !accepted ? `${p.company} lira votre réponse` : p.kind === 'TEAM' ? 'Ajouté à la fiche du jour' : 'Problème signalé' });
        if (accepted) this.counted.emit();
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Réponse non enregistrée', detail: serverMessage(e, 'Réessayez dans un instant.'), life: 8000 });
        if (e.status === 409 || e.status === 404) this.load();
      },
    });
  }

  private end(p: HisProposal): void {
    this.busy.set(false);
    this.refusing.set(null);
    this.list.update(l => l.filter(x => x.id !== p.id));
  }
}

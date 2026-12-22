import { ChangeDetectionStrategy, Component, DestroyRef, OnInit, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MyTask, roleLabel } from '@app/core/models/process.model';
import { ProcessService } from '@app/core/services/process.service';
import { dateText } from '@app/shared/forms/date-text';
import { stepStatusVisual } from '@app/shared/hydra-design';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { ProjectRoleAssigneesComponent } from './project-role-assignees.component';

const ORDER: Record<string, number> = { REJECTED: 0, RUNNING: 1, PENDING: 1 };
const rank = (p: MyTask) => ORDER[p.status] ?? 2;

/** « Visa Direction · chez MO-A (Direction) · étape 2 sur 3 »: what waits, and at whose desk. */
export function processDetail(p: MyTask): string {
  const since = p.createdAt ? `lancé le ${dateText(p.createdAt.slice(0, 10))}` : '';
  if (rank(p) === 2) return [stepStatusVisual(p.status).label, since].filter(Boolean).join(' · ');
  const who = p.currentAssigneeName || (p.currentAssigneeRole ? 'personne désignée' : '');
  return [p.currentStepName, rank(p) === 1 && who ? `chez ${who}${p.currentAssigneeRole ? ` (${roleLabel(p.currentAssigneeRole)})` : ''}` : '',
    p.totalSteps ? `étape ${p.currentStepOrder ?? '—'} sur ${p.totalSteps}` : '', since].filter(Boolean).join(' · ');
}

/** Tab « Processus » of a chantier: the refused ones first, then those that wait; the finished ones on demand. */
@Component({
  selector: 'app-site-processes',
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, ListRowComponent, ProjectRoleAssigneesComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="stack">
      <div><hydra-button label="Lancer un processus" icon="send" link="/processes/start" [params]="{ projectId: siteId() }" /></div>
      @if (failed()) { <hydra-error text="Impossible de lire les processus du chantier." (retry)="load()" /> }
      @else if (all()) {
        <div class="card">
          @for (p of shown(); track p.instanceId) {
            <hydra-list-row icon="todo" [title]="p.templateName || p.templateKey || 'Processus'" [detail]="detail(p)" [late]="p.status === 'REJECTED' ? 'Refusé' : ''" [link]="'/processes/' + p.instanceId" />
          } @empty { <hydra-empty icon="ok" text="Aucun processus en cours sur ce chantier." /> }
        </div>
        @if (finished() && !old()) { <div><hydra-button [label]="'Voir aussi les terminés (' + finished() + ')'" icon="history" kind="quiet" (press)="old.set(true)" /></div> }
      } @else { <p role="status">Chargement…</p> }
      <app-project-role-assignees [projectId]="siteId()" />
    </div>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
  `,
})
export class SiteProcessesComponent implements OnInit {
  private readonly processes = inject(ProcessService);
  private readonly destroyRef = inject(DestroyRef);
  readonly siteId = input.required<string>();
  protected readonly all = signal<MyTask[] | null>(null);
  protected readonly failed = signal(false);
  protected readonly old = signal(false);
  protected readonly shown = computed(() => (this.all() ?? []).filter(p => this.old() || rank(p) < 2).sort((a, b) => rank(a) - rank(b)));
  protected readonly finished = computed(() => (this.all() ?? []).filter(p => rank(p) === 2).length);
  protected readonly detail = processDetail;

  ngOnInit(): void { this.load(); }

  protected load(): void {
    this.failed.set(false);
    this.processes.listByProject(this.siteId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: l => this.all.set(l ?? []), error: () => this.failed.set(true) });
  }
}

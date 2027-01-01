import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { DialogModule } from 'primeng/dialog';
import { SelectModule } from 'primeng/select';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { MonthState, PeriodService } from '@app/core/services/period.service';
import { LoadErrorComponent } from '@app/shared/load-error.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { AskService } from '@app/shared/ui/ask.service';
import { CLOSED_FOR_GOOD } from './month-review.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** What the gérant / Direction may do on a month. Pure: tested in periods.component.spec.ts. */
export function monthAction(m: Pick<MonthState, 'month' | 'closed' | 'scope' | 'closedWith'>, today: Date, onChantier: boolean,
                            canReopen: boolean): 'CLOSE' | 'REOPEN' | 'NONE' {
  const current = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}`;
  if (m.closedWith) return 'NONE';
  if (!m.closed) return m.month <= current ? 'CLOSE' : 'NONE';
  // On a chantier page, a company-wide close is re-opened from the company view.
  if (onChantier && m.scope === 'COMPANY') return 'NONE';
  return canReopen ? 'REOPEN' : 'NONE';
}

/** API error → French message (the server already sends one). */
function apiMessage(err: unknown, fallback: string): string {
  const e = err as { error?: { message?: string } } | null;
  return e?.error?.message || fallback;
}

/** The close was refused for a reason the gérant may override (`47` M5, D140). */
export function canForceClose(err: unknown, isOwner: boolean): boolean {
  const code = (err as { error?: { code?: string } } | null)?.error?.code;
  return isOwner && ['TRANSIT_OPEN', 'BANK_UNEXPLAINED', 'GAP_OPEN', 'BOX_NOT_COUNTED', 'PREVIOUS_BLOCKED'].includes(code ?? '');
}

/**
 * F8 « Clôtures » (doc 36 P12, D136): the 12 months of a year for the company or one chantier.
 * A closed month refuses any purchase order dated in it; caisse joins in V1. Re-opening needs a reason and is recorded.
 */
@Component({
    selector: 'app-periods',
    changeDetection: ChangeDetectionStrategy.OnPush,
    imports: [LoadingComponent, PageComponent, ButtonComponent, FormsModule, RouterLink, DialogModule, SelectModule, LoadErrorComponent],
    template: `
    <hydra-page class="periods" title="Clôtures" sub="Un mois clôturé est figé, avec tous les mois d'avant : plus aucune opération ou commande datée jusqu'à ce mois ne peut être créée, validée ou modifiée.">

      <div class="bar">
        <div class="year">
          <hydra-button [label]="'' + (year() - 1)" icon="back" kind="quiet" (press)="setYear(year() - 1)" />
          <strong>{{ year() }}</strong>
          <hydra-button [label]="'' + (year() + 1)" icon="open" kind="quiet" (press)="setYear(year() + 1)" />
        </div>
        <label class="scope">
          <span>Périmètre</span>
          <p-select [options]="scopeOptions()" optionLabel="label" optionValue="value" [ngModel]="projectId()"
                    (ngModelChange)="setProject($event)" ariaLabel="Société ou chantier" />
        </label>
      </div>

      @if (error()) {
        <app-load-error message="Impossible de charger les clôtures." (retry)="load()" />
      } @else if (loading()) {
        <hydra-loading shape="page" />
      } @else {
        <div class="grid">
          @for (m of months(); track m.month) {
            <article class="month" [class.closed]="m.closed || m.closedWith">
              <h2>{{ m.label }}</h2>
              @if (m.closed) {
                <p class="state closed"><i class="pi pi-lock" aria-hidden="true"></i> Clôturé
                  @if (m.scope === 'COMPANY' && projectId()) { <span>(toute la société)</span> }</p>
                <p class="who">Par {{ m.closedBy }} le {{ day(m.closedAt) }}</p>
              } @else if (m.closedWith) {
                <p class="state closed"><i class="pi pi-lock" aria-hidden="true"></i> Fermé</p>
                <p class="who">Par la clôture de {{ m.closedWith }}</p>
              } @else {
                <p class="state open"><i class="pi pi-lock-open" aria-hidden="true"></i> Ouvert</p>
                @if (m.reopenedAt) {
                  <p class="who">Rouvert par {{ m.reopenedBy }} le {{ day(m.reopenedAt) }} : {{ m.reopenReason }}</p>
                }
              }
              @if (m.closed && canReview) {
                <a class="see" [routerLink]="['/clotures', m.month]" [queryParams]="scopeParams()">Voir le mois</a>
              }
              @switch (action(m)) {
                @case ('CLOSE') {
                  @if (canReview) {
                    <hydra-button label="Vérifier et clôturer" icon="approve" [params]="scopeParams()" [link]="'/clotures/' + m.month" />
                  } @else {
                  <hydra-button label="Clôturer" icon="private" [busy]="busy() === m.month" (press)="closeMonth(m)" />
                  }
                }
                @case ('REOPEN') {
                  <hydra-button label="Rouvrir" icon="private" (press)="askReopen(m)" />
                }
              }
            </article>
          }
        </div>
      }

      <p-dialog header="Rouvrir le mois" [(visible)]="reopenVisible" [modal]="true" [style]="{ width: '440px' }">
        <p class="hint">Rouvrir {{ reopenTarget()?.label }} permet à nouveau des saisies datées de ce mois. Le motif est enregistré.</p>
        <label class="reason-label" for="reopen-reason">Motif (obligatoire)</label>
        <textarea id="reopen-reason" class="reason" rows="3" [(ngModel)]="reopenReason"></textarea>
        <ng-template pTemplate="footer">
          <hydra-button label="Annuler" kind="quiet" (press)="reopenVisible.set(false)" />
          <hydra-button label="Rouvrir" icon="private" kind="main" [busy]="busy() === reopenTarget()?.month" [disabled]="!reopenReason.trim()" why="Écrivez le motif." (press)="confirmReopen()" />
        </ng-template>
      </p-dialog>

      <p-dialog header="Clôturer quand même ?" [(visible)]="forceVisible" [modal]="true" [style]="{ width: '440px' }">
        <p class="hint">{{ forceMessage() }}</p>
        <label class="reason-label" for="force-reason">Motif (obligatoire, enregistré)</label>
        <textarea id="force-reason" class="reason" rows="3" [(ngModel)]="forceReason"></textarea>
        <ng-template pTemplate="footer">
          <hydra-button label="Retour" kind="quiet" (press)="forceVisible.set(false)" />
          <hydra-button label="Clôturer quand même" icon="private" kind="main" [busy]="busy() === forceTarget()?.month" [disabled]="!forceReason.trim()" why="Écrivez le motif." (press)="confirmForce()" />
        </ng-template>
      </p-dialog>
    </hydra-page>
  `,
    styles: [`
    .periods { display: flex; flex-direction: column; gap: var(--hy-4); }
    .head h1 i { color: var(--hy-ink-2); }
    .bar { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-4); }
    .year { display: inline-flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1); font-size: var(--hy-text-l); }
    .scope { display: inline-flex; flex-wrap: wrap; max-width: 100%; align-items: center; gap: var(--hy-2); font-size: var(--hy-text-s); color: var(--hy-ink-2); font-weight: 600; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: var(--hy-3); }
    .month { border: 1px solid var(--hy-line); border-radius: var(--hy-r); padding: var(--hy-3); background: var(--hy-surface);
             display: flex; flex-direction: column; gap: 6px; align-items: flex-start; }
    .month.closed { background: var(--hy-ground); }
    .month h2 { margin: 0; font-size: var(--hy-text); text-transform: capitalize; }
    .state { margin: 0; font-weight: 700; font-size: var(--hy-text-s); display: inline-flex; align-items: center; gap: 6px; }
    .state.closed { color: var(--hy-ink-2); }
    .state.open { color: var(--hy-ok); }
    .state span { font-weight: 400; color: var(--hy-ink-2); }
    .who { margin: 0; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .see { color: var(--hy-brand-strong); font-weight: 600; font-size: var(--hy-text-s); }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text); }
    .reason-label { display: block; margin: var(--hy-3) 0 var(--hy-1); font-size: var(--hy-text-s); font-weight: 600; color: var(--hy-ink); }
    .reason { width: 100%; border: 1px solid var(--hy-line); border-radius: var(--hy-r-s); padding: var(--hy-2); font: inherit; }
  `]
})
export class PeriodsComponent {
  private periods = inject(PeriodService);
  private projects = inject(ProjectService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);
  private readonly asker = inject(AskService);

  year = signal(new Date().getFullYear());
  projectId = signal<string | null>(null);
  /** The review of a month opens on the same scope. */
  protected readonly scopeParams = computed((): Record<string, string> => { const id = this.projectId(); return id ? { projectId: id } : {}; });
  months = signal<MonthState[]>([]);
  loading = signal(true);
  error = signal(false);
  busy = signal<string | null>(null);
  private projectOptions = signal<{ value: string | null; label: string }[]>([]);
  scopeOptions = computed(() => [{ value: null, label: 'Toute la société' }, ...this.projectOptions()]);
  /** The page « Valider le mois » shows balances: without the treasury, the month closes from here. */
  canReview = this.auth.can(PERM.CASH_READ);
  canReopen = computed(() => this.auth.can(PERM.PERIOD_REOPEN));

  reopenVisible = signal(false);
  reopenTarget = signal<MonthState | null>(null);
  reopenReason = '';

  forceVisible = signal(false);
  forceTarget = signal<MonthState | null>(null);
  forceMessage = signal('');
  forceReason = '';

  constructor() {
    this.projects.moneyCarriers().pipe(takeUntilDestroyed()).subscribe({
      next: list => this.projectOptions.set(list.map(p => ({ value: p.id, label: p.name }))),
      error: () => this.projectOptions.set([]),
    });
    this.load();
  }

  action(m: MonthState): 'CLOSE' | 'REOPEN' | 'NONE' {
    return monthAction(m, new Date(), !!this.projectId(), this.canReopen());
  }

  day(iso: string | null): string {
    return iso ? new Date(iso).toLocaleDateString('fr-FR') : '—';
  }

  setYear(y: number): void { this.year.set(y); this.load(); }
  setProject(id: string | null): void { this.projectId.set(id); this.load(); }

  load(): void {
    this.loading.set(true);
    this.error.set(false);
    this.periods.year(this.year(), this.projectId()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: list => { this.months.set(list); this.loading.set(false); },
      error: () => { this.months.set([]); this.error.set(true); this.loading.set(false); },
    });
  }

  confirmForce(): void {
    const m = this.forceTarget();
    if (m && this.forceReason.trim()) this.closeMonth(m, this.forceReason.trim());
  }

  async closeMonth(m: MonthState, force: string | null = null): Promise<void> {
    // With a reason, the window « Clôturer quand même ? » was the question.
    if (!force && !await this.asker.ask({ title: `Clôturer ${m.label} ?`, yes: `Oui, clôturer ${m.label}`, text: CLOSED_FOR_GOOD })) return;
    this.busy.set(m.month);
    this.periods.close(m.month, this.projectId(), force).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => {
        this.replace(s); this.busy.set(null); this.forceVisible.set(false);
        this.msgs.add({ severity: 'success', summary: `${m.label} clôturé` });
      },
      error: err => {
        this.busy.set(null);
        if (!force && canForceClose(err, this.auth.me()?.isOwner === true)) {
          this.forceTarget.set(m);
          this.forceMessage.set(apiMessage(err, ''));
          this.forceReason = '';
          this.forceVisible.set(true);
          return;
        }
        this.msgs.add({ severity: 'error', summary: 'Clôture impossible', detail: apiMessage(err, 'Réessayez.') });
      },
    });
  }

  askReopen(m: MonthState): void {
    this.reopenTarget.set(m);
    this.reopenReason = '';
    this.reopenVisible.set(true);
  }

  confirmReopen(): void {
    const m = this.reopenTarget();
    if (!m || !this.reopenReason.trim()) return;
    this.busy.set(m.month);
    this.periods.reopen(m.month, this.projectId(), this.reopenReason.trim()).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: s => {
        this.replace(s); this.busy.set(null); this.reopenVisible.set(false);
        this.msgs.add({ severity: 'success', summary: `${m.label} rouvert` });
      },
      error: err => { this.busy.set(null); this.msgs.add({ severity: 'error', summary: 'Réouverture impossible', detail: apiMessage(err, 'Réessayez.') }); },
    });
  }

  private replace(s: MonthState): void {
    this.months.update(list => list.map(x => x.month === s.month ? s : x));
  }
}

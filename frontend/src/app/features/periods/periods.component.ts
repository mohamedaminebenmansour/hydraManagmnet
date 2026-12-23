import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { SelectModule } from 'primeng/select';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { ProjectService } from '@app/core/services/project.service';
import { MonthState, PeriodService } from '@app/core/services/period.service';
import { LoadErrorComponent } from '@app/shared/load-error.component';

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
    imports: [FormsModule, RouterLink, ButtonModule, DialogModule, SelectModule, LoadErrorComponent],
    template: `
    <section class="periods">
      <header class="head">
        <h1><i class="pi pi-lock" aria-hidden="true"></i> Clôtures</h1>
        <p>Un mois clôturé est figé, avec tous les mois d'avant : plus aucune opération ou commande datée jusqu'à ce mois ne peut être créée, validée ou modifiée.</p>
      </header>

      <div class="bar">
        <div class="year">
          <button pButton type="button" icon="pi pi-chevron-left" [text]="true" aria-label="Année précédente"
                  (click)="setYear(year() - 1)"></button>
          <strong>{{ year() }}</strong>
          <button pButton type="button" icon="pi pi-chevron-right" [text]="true" aria-label="Année suivante"
                  (click)="setYear(year() + 1)"></button>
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
        <p class="loading"><i class="pi pi-spin pi-spinner" aria-hidden="true"></i> Chargement…</p>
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
                <a class="see" [routerLink]="['/clotures', m.month]" [queryParams]="projectId() ? { projectId: projectId() } : {}">Voir le mois</a>
              }
              @switch (action(m)) {
                @case ('CLOSE') {
                  @if (canReview) {
                    <a pButton label="Vérifier et clôturer" icon="pi pi-list-check" size="small"
                       [routerLink]="['/clotures', m.month]" [queryParams]="projectId() ? { projectId: projectId() } : {}"></a>
                  } @else {
                  <button pButton type="button" label="Clôturer" icon="pi pi-lock" size="small" severity="warn"
                          [loading]="busy() === m.month" (click)="closeMonth(m)"></button>
                  }
                }
                @case ('REOPEN') {
                  <button pButton type="button" label="Rouvrir" icon="pi pi-lock-open" size="small" [outlined]="true"
                          (click)="askReopen(m)"></button>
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
          <p-button label="Annuler" [text]="true" (onClick)="reopenVisible.set(false)" />
          <p-button label="Rouvrir" icon="pi pi-lock-open" [disabled]="!reopenReason.trim()"
                    [loading]="busy() === reopenTarget()?.month" (onClick)="confirmReopen()" />
        </ng-template>
      </p-dialog>

      <p-dialog header="Clôturer quand même ?" [(visible)]="forceVisible" [modal]="true" [style]="{ width: '440px' }">
        <p class="hint">{{ forceMessage() }}</p>
        <label class="reason-label" for="force-reason">Motif (obligatoire, enregistré)</label>
        <textarea id="force-reason" class="reason" rows="3" [(ngModel)]="forceReason"></textarea>
        <ng-template pTemplate="footer">
          <p-button label="Retour" [text]="true" (onClick)="forceVisible.set(false)" />
          <p-button label="Clôturer quand même" icon="pi pi-lock" severity="warn" [disabled]="!forceReason.trim()"
                    [loading]="busy() === forceTarget()?.month" (onClick)="confirmForce()" />
        </ng-template>
      </p-dialog>
    </section>
  `,
    styles: [`
    .periods { display: flex; flex-direction: column; gap: 16px; }
    .head h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    .head h1 i { color: #475569; }
    .head p { margin: 0; color: #64748b; font-size: 14px; }
    .bar { display: flex; flex-wrap: wrap; align-items: center; gap: 16px; }
    .year { display: inline-flex; align-items: center; gap: 4px; font-size: 18px; }
    .scope { display: inline-flex; align-items: center; gap: 8px; font-size: 13px; color: #475569; font-weight: 600; }
    .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(200px, 1fr)); gap: 12px; }
    .month { border: 1px solid #e2e8f0; border-radius: 10px; padding: 12px; background: #fff;
             display: flex; flex-direction: column; gap: 6px; align-items: flex-start; }
    .month.closed { background: #f8fafc; }
    .month h2 { margin: 0; font-size: 15px; text-transform: capitalize; }
    .state { margin: 0; font-weight: 700; font-size: 13px; display: inline-flex; align-items: center; gap: 6px; }
    .state.closed { color: #475569; }
    .state.open { color: #16a34a; }
    .state span { font-weight: 400; color: #64748b; }
    .who { margin: 0; font-size: 12px; color: #64748b; }
    .loading { color: #64748b; }
    .see { color: #0f766e; font-weight: 600; font-size: 13px; }
    .hint { margin: 0; color: #475569; font-size: 14px; }
    .reason-label { display: block; margin: 12px 0 4px; font-size: 13px; font-weight: 600; color: #334155; }
    .reason { width: 100%; border: 1px solid #cbd5e1; border-radius: 6px; padding: 8px; font: inherit; }
  `]
})
export class PeriodsComponent {
  private periods = inject(PeriodService);
  private projects = inject(ProjectService);
  private auth = inject(AuthService);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  year = signal(new Date().getFullYear());
  projectId = signal<string | null>(null);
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
    this.projects.carriers().pipe(takeUntilDestroyed()).subscribe({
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

  closeMonth(m: MonthState, force: string | null = null): void {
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

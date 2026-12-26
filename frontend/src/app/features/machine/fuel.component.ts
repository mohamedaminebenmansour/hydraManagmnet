import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { qty, todayInTunis } from '@app/features/field/site-day-words';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { FuelLineComponent } from './fuel-line.component';
import { FUEL_LOOK, FuelApi, FuelPage, FuelRow, FuelState, monthStep, monthText } from './fuel.api';

/** T41 « Gasoil »: which litres of the month does nobody explain yet? One line per machine and chantier, and one for the store. */
@Component({
  selector: 'app-fuel',
  imports: [ButtonComponent, FilterBarComponent, FuelLineComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Gasoil" sub="Les litres mis dans le mois, contre les heures des fiches du jour.">
      <section class="stack">
        <div class="month" role="group" aria-label="Mois">
          <hydra-button icon="back" label="Avant" (press)="step(-1)" /><strong aria-live="polite">{{ name() }}</strong>
          <hydra-button icon="open" label="Après" [disabled]="month() >= now" (press)="step(1)" />
        </div>
        @if (page(); as p) {
          @if (p.total) {
            <p class="sum" [class.look]="p.open"><strong>{{ p.open ? num(p.toExplain) + ' L à expliquer, sur ' + p.open + (p.open > 1 ? ' lignes.' : ' ligne.') : 'Rien à expliquer.' }}</strong>
              <small>Sur les fiches : {{ num(p.litres) }} L pour {{ num(p.hours) }} h. Un écart jusqu'à {{ num(p.tolerance) }} % est accepté.</small></p>
          }
        }
        <hydra-filter-bar listKey="machine-fuel" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Engin, chantier…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()"
                    [statusVisual]="look" (clearFilters)="go(clear())" [emptyText]="'Aucun litre et aucune heure d\\'engin en ' + name() + '. Ils viennent des fiches du jour.'"
                    (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
      </section>
    </hydra-page>
    <app-fuel-line (saved)="saved($event)" />
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .month { display: flex; align-items: center; gap: var(--hy-4); }
    .sum { margin: 0; font-size: var(--hy-text-l); }
    .look strong { color: var(--hy-wait); }
    small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
  `,
})
export class FuelComponent {
  private readonly api = inject(FuelApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private readonly line = viewChild.required(FuelLineComponent);
  private request: Subscription | null = null;
  protected readonly columns: GridColumn[] = [
    { key: 'machine', label: 'Engin', card: 'title' }, { key: 'left', label: 'À expliquer', kind: 'num', card: 'amount' }, { key: 'state', label: 'État', kind: 'status' },
    { key: 'worked', label: 'Heures', kind: 'num' }, { key: 'put', label: 'Litres', kind: 'num' }, { key: 'wait', label: 'Litres attendus', kind: 'num' }, { key: 'rate', label: 'Litres par heure', kind: 'num' },
    { key: 'project', label: 'Chantier' },
  ];
  protected readonly now = todayInTunis().slice(0, 7);
  protected readonly month = signal(this.now);
  protected readonly name = computed(() => monthText(this.month()));
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<FuelPage | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly num = qty;
  protected readonly look = (s: string): StatusLook => FUEL_LOOK[s as FuelState];
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(r => ({
    ...r, id: `${r.projectId}|${r.machineId ?? ''}`, left: ['LEFT', 'NO_HOURS'].includes(r.state) ? `${qty(r.gap!)} L` : '', worked: r.hours === null ? '' : `${qty(r.hours)} h`, put: r.state === 'NO_LITRES' ? '' : `${qty(r.litres)} L`,
    wait: r.expected === null ? '?' : `${qty(r.expected)} L`, rate: r.perHour === null ? '' : qty(r.perHour),
  }) as unknown as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'status', label: 'État', icon: 'pi-question-circle', kind: 'select', options: Object.entries(FUEL_LOOK).map(([value, l]) => ({ value, label: l.label })) },
    { key: 'projectId', label: 'Chantier', icon: 'pi-building', kind: 'select', options: (this.page()?.sites ?? []).map(s => ({ value: s.id, label: s.name })) },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const asked = p.get('mois') ?? '';
      this.month.set(/^\d{4}-(0[1-9]|1[0-2])$/.test(asked) && asked < this.now ? asked : this.now);
      this.query.set(fromParams(p, ['status', 'projectId']));
      this.load();
    });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.page(this.month(), toApiParams(this.query())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery, month = this.month()): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: { ...toParams(q), ...(month === this.now ? {} : { mois: month }) } });
  }
  protected step(by: number): void { this.go({ ...this.query(), page: 0 }, monthStep(this.month(), by)); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected show(r: Record<string, unknown>): void { this.line().show(r as unknown as FuelRow, this.month()); }
  protected saved(done: string): void { this.load(); this.msgs.add({ severity: 'success', summary: 'Enregistré', detail: done }); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(this.month(), toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `gasoil-${this.month()}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

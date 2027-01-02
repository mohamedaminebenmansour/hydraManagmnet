import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { plain } from '@app/shared/forms/pick.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { ContractFormComponent } from './contract-form.component';
import { ContractModelsComponent } from './contract-models.component';
import { SubAccessComponent } from './sub-access.component';
import { ContractRow, SubcontractApi } from './subcontract.api';
import { STATES, stateLook } from './subcontract-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const KEYS = ['project', 'party', 'state'];

/**
 * T24 « Sous-traitants » (spec §8): one row per contract with its account, calculated by the server. Filters, total of the filtered rows,
 * « Exporter Excel ». A click opens the account.
 */
@Component({
  selector: 'app-contracts',
  imports: [LoadingComponent, ButtonComponent, ContractFormComponent, ContractModelsComponent, EmptyComponent, ErrorComponent, FilterBarComponent, GridComponent, PageComponent, SubAccessComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Sous-traitants" sub="Ce que chaque sous-traitant a fait, ce qu'on lui a donné, ce qu'il a reçu, et ce qui reste à payer.">
      <div action class="acts">
        <hydra-button icon="document" label="Modèles de contrat" (press)="models().show()" />
        @if (mayGive) { <hydra-button icon="key" label="Accès au téléphone" (press)="access().show()" /> }
        <hydra-button icon="compare" label="Égal ou pas ?" link="/egal" />
        @if (canWrite()) { <hydra-button icon="document" label="Papiers du mois" link="/papiers-du-mois" /> }
        @if (mayImport) { <hydra-button icon="export" label="Importer Excel" link="/importer/subs" /> }
        @if (canWrite()) { <hydra-button kind="main" icon="add" label="Nouveau contrat" (press)="form().show(null)" /> }
      </div>
      @if (failed()) { <hydra-error text="Impossible de lire les sous-traitants." (retry)="load()" /> }
      @else if (rows(); as all) {
        @if (all.length === 0) {
          <hydra-empty icon="work" text="Aucun contrat de sous-traitance. Un contrat : un sous-traitant, un chantier, ses prix par ligne."
                       [action]="canWrite() ? 'Nouveau contrat' : ''" (press)="form().show(null)" />
        } @else {
          <section class="stack">
            <hydra-filter-bar listKey="subcontracts" [query]="query()" [filters]="filters()" [total]="found().length" searchPlaceholder="Contrat, sous-traitant, chantier…"
                              [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
            <hydra-grid [columns]="columns" [rows]="page()" [total]="found().length" [page]="query().page" [size]="query().size" [totals]="totals()"
                        [filtered]="filtered()" (clearFilters)="go(clear())" [statusVisual]="look" emptyText="Aucun contrat pour ces filtres."
                        (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" />
          </section>
        }
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
    <app-contract-form (saved)="opened($event)" />
    <app-contract-models />
    <app-sub-access />
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }`,
})
export class ContractsComponent {
  private readonly api = inject(SubcontractApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly form = viewChild.required(ContractFormComponent);

  protected readonly models = viewChild.required(ContractModelsComponent);
  protected readonly access = viewChild.required(SubAccessComponent);
  protected readonly mayImport = inject(AuthService).can(PERM.SUBCONTRACT_VALIDATE);
  protected readonly mayGive = inject(AuthService).can(PERM.USER_UPDATE);

  protected readonly rows = signal<ContractRow[] | null>(null);
  protected readonly canWrite = signal(false);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly look = stateLook;

  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'reference', label: 'Contrat', sub: 'title' },
    { key: 'partyName', label: 'Sous-traitant', sub: 'projectName' }, { key: 'contractAmount', label: 'Montant du contrat', kind: 'money' },
    { key: 'works', label: 'Travaux validés', kind: 'money' }, { key: 'due', label: 'Dû', kind: 'money' }, { key: 'paid', label: 'Payé ou en circuit', kind: 'money' },
    { key: 'left', label: 'Reste à payer', kind: 'money' },
  ];

  protected readonly filters = computed<FilterDef[]>(() => {
    const all = this.rows() ?? [];
    const options = (key: 'projectName' | 'partyName') => [...new Set(all.map(r => r[key]))].sort().map(v => ({ value: v, label: v }));
    return [
      { key: 'project', label: 'Chantier', icon: 'pi-building', kind: 'multi', options: options('projectName') },
      { key: 'party', label: 'Sous-traitant', icon: 'pi-users', kind: 'multi', options: options('partyName') },
      { key: 'state', label: 'État', icon: 'pi-filter', kind: 'multi', options: Object.entries(STATES).map(([value, s]) => ({ value, label: s.label })) },
    ];
  });
  protected readonly found = computed(() => {
    const q = this.query(), words = plain(q.q.trim()).split(/\s+/).filter(Boolean);
    const p = q.f['project'] ?? [], t = q.f['party'] ?? [], s = q.f['state'] ?? [];
    return (this.rows() ?? []).filter(r => (!p.length || p.includes(r.projectName)) && (!t.length || t.includes(r.partyName)) && (!s.length || s.includes(r.state))
      && words.every(w => plain(`${r.reference} ${r.title} ${r.partyName} ${r.projectName}`).includes(w)));
  });
  protected readonly page = computed(() => {
    const { page, size } = this.query();
    return this.found().slice(page * size, (page + 1) * size).map(r => ({ ...r, title: r.title + (r.draft ? ' · attachement en brouillon' : '') }) as Record<string, unknown>);
  });
  /** Total of the filtered rows (FE-04), never of the page only. */
  protected readonly totals = computed(() => {
    const sum = (k: keyof ContractRow) => this.found().reduce((n, r) => n + (r[k] as number), 0);
    return { contractAmount: sum('contractAmount'), works: sum('works'), due: sum('due'), paid: sum('paid'), left: sum('left') };
  });
  protected readonly filtered = computed(() => isFiltered(this.query()));

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => this.query.set(fromParams(p, KEYS)));
    this.load();
  }

  load(): void {
    this.failed.set(false);
    this.api.list().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: r => { this.rows.set(r.rows); this.canWrite.set(r.canWrite); },
      error: () => { this.rows.set(null); this.failed.set(true); },
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected clear(): ListQuery { return cleared(this.query()); }

  protected open(r: Record<string, unknown>): void { void this.router.navigate(['/sous-traitants', r['id']]); }

  protected opened(id: string): void { void this.router.navigate(['/sous-traitants', id]); }

  protected exportExcel(): void {
    this.exporting.set(true);
    const q = this.query();
    this.api.export({ project: q.f['project'] ?? [], party: q.f['party'] ?? [], state: q.f['state'] ?? [], q: q.q.trim() }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'sous-traitants.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

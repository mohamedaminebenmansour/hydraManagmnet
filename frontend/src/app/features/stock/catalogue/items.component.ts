import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed, toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription, catchError, of } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { saveSheet } from '../quote/quotes.component';
import { CatalogueApi, ItemPage, itemLook, itemState } from './catalogue.api';

const KEYS = ['state', 'familyId', 'mainSize'];

/** « Articles » (T136): one line for one material, found by our name, our code, a code of before or the words of a supplier. */
@Component({
  selector: 'app-items',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Articles" sub="Un matériel, un seul article, quel que soit le nom que lui donne le fournisseur.">
      @if (writes) { <hydra-button action kind="main" icon="add" label="Nouvel article" link="/stock/articles/nouveau" /> }
      <div class="stack">
        @if (writes || sets) {
          <div class="acts">
            @if (writes) { <hydra-button icon="export" label="Importer Excel" link="/stock/articles/importer" /> }
            @if (sets) { <hydra-button icon="settings" label="Familles et caractéristiques" link="/stock/articles/reglages" /> }
          </div>
        }
        <hydra-filter-bar listKey="items" [query]="query()" [filters]="filters()" [total]="page()?.total ?? 0" searchPlaceholder="Vanne 100, code, nom du fournisseur…" [exporting]="exporting()"
                          (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="page()?.total ?? 0" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [statusVisual]="look"
                    emptyText="Aucun article ici." (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load(query())" />
      </div>
    </hydra-page>
  `,
  styles: `.stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); } .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }`,
})
export class ItemsComponent {
  private readonly api = inject(CatalogueApi);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly writes = this.auth.can(PERM.ITEM_WRITE);
  protected readonly sets = this.auth.can(PERM.ORG_SETTINGS);
  protected readonly look = itemLook;
  protected readonly columns: GridColumn[] = [
    { key: 'shown', label: 'État', kind: 'status' }, { key: 'name', label: 'Article', sub: 'familyName' }, { key: 'code', label: 'Code' }, { key: 'unit', label: 'Unité' },
    { key: 'names', label: 'Noms chez les fournisseurs', kind: 'num' },
  ];
  private readonly data = toSignal(this.api.form().pipe(catchError(() => of(null))), { initialValue: null });
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-tag', kind: 'select', options: [{ value: 'TO_COMPLETE', label: 'À compléter' }, { value: 'NO_FAMILY', label: 'Sans famille' }, { value: 'STOPPED', label: 'Retirés' }] },
    { key: 'familyId', label: 'Famille', icon: 'pi-box', kind: 'select', options: (this.data()?.families ?? []).map(f => ({ value: f.id, label: f.name })) },
    { key: 'mainSize', label: 'Taille (DN, DE, diamètre)', icon: 'pi-circle', kind: 'select', options: (this.data()?.sizes ?? []).map(s => ({ value: s, label: s.replace('.', ',') })) },
  ]);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly page = signal<ItemPage | null>(null);
  protected readonly rows = computed(() => (this.page()?.items ?? []).map(r => ({ ...r, shown: itemState(r) }) as Record<string, unknown>));
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { const q = fromParams(p, KEYS); this.query.set(q); this.load(q); });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }
  protected open(row: Record<string, unknown>): void { void this.router.navigate(['/stock/articles', row['id']]); }

  protected load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.api.list(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.page.set(p); this.loading.set(false); },
      error: () => { this.page.set(null); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => { saveSheet(blob, 'articles'); this.exporting.set(false); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

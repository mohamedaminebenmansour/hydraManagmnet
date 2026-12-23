import { HttpClient } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { partyRoles, partyTypeVisual } from '@app/core/models/cash.model';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent, StatusLook } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PartyMergeDialogComponent } from '../party-merge-dialog.component';
import { PartyCreateComponent } from './party-create.component';

/** Mirrors tn.hydra.cash.payable.PartyListQuery. The amounts are null without the right of « À payer ». */
export interface PartyRow {
  id: string; name: string; type: string; phone: string | null; taxId: string | null; state: 'ACTIVE' | 'BLOCKED' | 'INACTIVE'; owed: number | null; invoices: number | null; oldest: string | null; late: boolean;
  supplier?: boolean; sub?: boolean; sells?: string | null; missing?: string | null;
}
interface PartyPage { items: PartyRow[]; total: number; totalOwed: number | null; states: Record<string, number>; seesOwed: boolean }

const API = '/api/parties/list';
const KEYS = ['state', 'type', 'owed', 'todo'];
const TYPES = ['SUPPLIER', 'SUB', 'OTHER'];

/** « Bloqué », « En retard », « À payer », or « Inactif » : what matters about this party today. Nothing owed: no word. */
export function partyState(p: PartyRow): string {
  return p.state === 'BLOCKED' ? 'BLOCKED' : p.late ? 'LATE' : p.owed ? 'OWED' : p.state === 'INACTIVE' ? 'INACTIVE' : '';
}

const LOOKS: Record<string, StatusLook> = {
  LATE: { label: 'En retard', icon: 'pi-exclamation-triangle', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  OWED: { label: 'À payer', icon: 'pi-clock', color: 'var(--hy-wait)', soft: 'var(--hy-wait-soft)' },
  BLOCKED: { label: 'Bloqué', icon: 'pi-ban', color: 'var(--hy-bad)', soft: 'var(--hy-bad-soft)' },
  INACTIVE: { label: 'Inactif', icon: 'pi-history', color: 'var(--hy-ink-2)', soft: 'var(--hy-ground)' },
};

/** T75 (docs/modules/cash/tiers.md): everyone we work with, the ones we owe first. A click opens the party. */
@Component({
  selector: 'app-parties',
  imports: [ButtonComponent, FilterBarComponent, GridComponent, PageComponent, PartyCreateComponent, PartyMergeDialogComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Tiers" [sub]="seesOwed() ? 'Fournisseurs, sous-traitants et autres. Ceux à qui on doit d\\'abord.' : 'Fournisseurs, sous-traitants et autres.'">
      <div action class="actions">
        @if (isOwner()) { <hydra-button label="Doublons probables" icon="search" (press)="merging.set(true)" /> }
        @if (canCreate()) { <hydra-button label="Importer Excel" icon="export" link="/tresorerie/parties/importer" /> }
        @if (canCreate()) { <hydra-button label="Nouveau tiers" icon="add" kind="main" (press)="creating.set(true)" /> }
      </div>
      <div class="stack">
        <hydra-filter-bar listKey="parties" [query]="query()" [filters]="filters()" [counts]="{ state: states() }" [total]="total()" searchPlaceholder="Nom, téléphone, matricule, ce qu'il vend"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns()" [rows]="rows()" [total]="total()" [totals]="seesOwed() ? { owed: totalOwed() } : null" [page]="query().page" [size]="query().size" [loading]="loading()"
                    [error]="error()" [filtered]="filtered()" [statusVisual]="look" [emptyText]="filtered() ? 'Aucun tiers pour ces filtres.' : 'Aucun tiers pour le moment.'"
                    (rowClick)="open($any($event).id)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" (clearFilters)="go(clear())" />
      </div>
      <app-party-create [(open)]="creating" (created)="open($event.id)" />
      <app-party-merge-dialog [visible]="merging()" (visibleChange)="merging.set($event)" (merged)="load()" />
    </hydra-page>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .actions { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
  `,
})
export class PartiesComponent {
  private readonly http = inject(HttpClient);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly seesOwed = signal(false);
  protected readonly columns = computed<GridColumn[]>(() => [
    { key: 'name', label: 'Nom', sub: 'typeText' }, { key: 'today', label: 'Aujourd\'hui', kind: 'status' }, { key: 'phone', label: 'Téléphone' }, { key: 'taxId', label: 'Matricule fiscal', kind: 'mono' },
    { key: 'missing', label: 'À compléter' },
    ...(this.seesOwed() ? [{ key: 'oldest', label: 'Première échéance', kind: 'date' }, { key: 'owed', label: 'Factures à payer', kind: 'money' }] satisfies GridColumn[] : []),
  ]);
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-flag', kind: 'select', options: [{ value: 'ACTIVE', label: 'Actifs' }, { value: 'BLOCKED', label: 'Bloqués' }, { value: 'INACTIVE', label: 'Inactifs' }] },
    { key: 'type', label: 'Type', icon: 'pi-tag', kind: 'select', options: TYPES.map(value => ({ value, label: partyTypeVisual(value).label })) },
    { key: 'todo', label: 'Fiche', icon: 'pi-pencil', kind: 'select', options: [{ value: 'true', label: 'À compléter' }] },
    ...(this.seesOwed() ? [{ key: 'owed', label: 'Dette', icon: 'pi-wallet', kind: 'select', options: [{ value: 'true', label: 'On lui doit de l\'argent' }] }] satisfies FilterDef[] : []),
  ]);
  protected readonly canCreate = computed(() => this.auth.can(PERM.PARTY_MANAGE));
  protected readonly isOwner = computed(() => !!this.auth.me()?.isOwner);
  protected readonly creating = signal(false);
  protected readonly merging = signal(false);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly clear = () => cleared(this.query());
  protected readonly look = (s: string) => LOOKS[s];
  protected readonly rows = signal<Record<string, unknown>[]>([]);
  protected readonly states = signal<Record<string, number>>({});
  protected readonly total = signal(0);
  protected readonly totalOwed = signal<number | null>(null);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  private pending: Subscription | null = null;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.query.set(fromParams(p, KEYS)); this.load(); });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected open(id: string): void { void this.router.navigate(['/tresorerie/parties', id]); }

  protected load(): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.http.get<PartyPage>(API, { params: toApiParams(this.query()) }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => {
        this.seesOwed.set(p.seesOwed);
        this.rows.set(p.items.map(r => ({ ...r, today: partyState(r), typeText: [partyRoles(r), r.sells].filter(Boolean).join(' · ') })));
        this.states.set(p.states); this.total.set(p.total); this.totalOwed.set(p.totalOwed); this.loading.set(false);
      },
      error: () => { this.rows.set([]); this.total.set(0); this.error.set(true); this.loading.set(false); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.http.get(API + '/export', { params: toApiParams(this.query(), false), responseType: 'blob' }).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'tiers.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

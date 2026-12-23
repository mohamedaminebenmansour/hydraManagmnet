import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { Claim, ClaimApi } from './claim.api';
import { ClaimPanelComponent } from './claim-panel.component';
import { ClaimRulesComponent } from './claim-rules.component';
import { KINDS, STATES, claimKey, claimLook } from './claim-words';

const KEYS = ['project', 'state', 'kind'];

/** R-54-12 « Argent à réclamer »: what the contracts allow to ask and nobody asked, then what the clients answered. */
@Component({
  selector: 'app-claims',
  imports: [ButtonComponent, ClaimPanelComponent, ClaimRulesComponent, FilterBarComponent, GridComponent, MoneyComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Argent à réclamer" sub="Avance, prix, intérêts, arrêts causés par le client : ce que le marché permet de demander.">
      <div action>@if (rules) { <hydra-button icon="settings" label="Règles et taux" (press)="settings().show()" /> }</div>
      <section class="stack">
        <hydra-filter-bar listKey="claims" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views" searchPlaceholder="Chantier, client, raison…"
                          [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
        <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size" [loading]="loading()" [error]="error()" [filtered]="filtered()" (clearFilters)="go(clear())"
                    [statusVisual]="look" emptyText="Rien à réclamer. HYDRA lit la fiche contrat, les décomptes et les arrêts." (rowClick)="show($event)" (pageChange)="go({ ...query(), page: $event })" (retry)="load()" />
        @if ((amount() || accepted()) && !loading()) { <p class="sum"><span>Demandé ou à demander <strong><hydra-money [value]="amount()" /></strong></span><span>Accepté <strong><hydra-money [value]="accepted()" /></strong></span></p> }
      </section>
    </hydra-page>
    <app-claim-panel (changed)="load()" />
    <app-claim-rules (saved)="load()" />
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .sum { display: flex; flex-wrap: wrap; justify-content: flex-end; gap: var(--hy-2) var(--hy-5); margin: 0; color: var(--hy-ink-2); }
    .sum strong { color: var(--hy-ink); }
  `,
})
export class ClaimsComponent {
  private readonly api = inject(ClaimApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);
  protected readonly rules = inject(AuthService).can(PERM.ORG_SETTINGS);
  protected readonly panel = viewChild.required(ClaimPanelComponent);
  protected readonly settings = viewChild.required(ClaimRulesComponent);
  private request: Subscription | null = null;

  protected readonly look = claimLook;
  protected readonly views: ListView[] = [{ name: 'À réclamer', params: { state: 'FOUND,TO_ASK' } }, { name: 'Sans réponse', params: { state: 'WAITING' } }, { name: 'Acceptés', params: { state: 'ACCEPTED' } }];
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'kindText', label: 'Quoi', sub: 'why' }, { key: 'projectName', label: 'Chantier', sub: 'client' }, { key: 'askedOn', label: 'Demandé le', kind: 'date' },
    { key: 'due', label: 'Réponse avant le', kind: 'date' }, { key: 'acceptedAmount', label: 'Accepté', kind: 'money' }, { key: 'amount', label: 'Montant', kind: 'money' },
  ];
  protected readonly names = signal<string[]>([]);
  protected readonly query = signal<ListQuery>(emptyQuery());
  private readonly claims = signal<Claim[]>([]);
  protected readonly total = signal(0);
  protected readonly amount = signal(0);
  protected readonly accepted = signal(0);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly exporting = signal(false);
  protected readonly filtered = computed(() => isFiltered(this.query()));
  protected readonly rows = computed(() => this.claims().map(c => ({ ...c, id: claimKey(c), kindText: KINDS[c.kind], why: [c.reason ?? c.note, c.missing, c.dropReason && `Pas réclamé : ${c.dropReason}`].filter(Boolean).join(' ') }) as Record<string, unknown>));
  protected readonly filters = computed<FilterDef[]>(() => [
    { key: 'state', label: 'État', icon: 'pi-filter', kind: 'multi', options: [...Object.entries(STATES).map(([value, s]) => ({ value, label: s.label })), { value: 'LATE', label: 'Réponse en retard' }] },
    { key: 'kind', label: 'Quoi', icon: 'pi-tag', kind: 'multi', options: Object.entries(KINDS).map(([value, label]) => ({ value, label })) },
    { key: 'project', label: 'Chantier', icon: 'pi-building', kind: 'multi', options: this.names().map(v => ({ value: v, label: v })) },
  ]);

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
      const id = p.get('reclamation');
      if (id) { this.api.claim(id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: c => this.panel().show(c), error: () => {} }); this.go(this.query(), true); }
    });
    this.api.options().pipe(takeUntilDestroyed()).subscribe({ next: o => this.names.set(o.projects), error: () => {} });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.request = this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: p => { this.claims.set(p.rows.items); this.total.set(p.rows.total); this.amount.set(p.amount); this.accepted.set(p.accepted); this.loading.set(false); },
      error: () => { this.claims.set([]); this.total.set(0); this.loading.set(false); this.error.set(true); },
    });
  }

  protected go(q: ListQuery, replaceUrl = false): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q), replaceUrl }); }
  protected clear(): ListQuery { return cleared(this.query()); }
  protected show(r: Record<string, unknown>): void { const c = this.claims().find(x => claimKey(x) === r['id']); if (c) this.panel().show(c); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'argent-a-reclamer.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

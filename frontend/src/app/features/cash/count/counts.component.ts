import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { ButtonModule } from 'primeng/button';
import { DialogModule } from 'primeng/dialog';
import { Subscription } from 'rxjs';
import { formatAmount, formatDate } from '@app/core/models/cash.model';
import { CountRow, countLook, countState } from '@app/core/models/cash-count.model';
import { localDay } from '@app/core/models/payable.model';
import { serverMessage } from '@app/core/services/bank.service';
import { CashCountService } from '@app/core/services/cash-count.service';
import { CashService } from '@app/core/services/cash.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef, ListView } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toApiParams, toParams } from '@app/shared/list/list-query';

/** V1.4 (D144) — « Comptages »: every count of the boxes I see. A click shows it, and lets me sign it. */
@Component({
  selector: 'app-cash-counts',
  standalone: true,
  changeDetection: ChangeDetectionStrategy.OnPush,
  imports: [FormsModule, RouterLink, ButtonModule, DialogModule, FilterBarComponent, GridComponent],
  template: `
    <section class="page">
      <header class="head">
        <h1><i class="pi pi-calculator" aria-hidden="true"></i> Comptages de caisse</h1>
        <p>Un comptage ne se modifie jamais : en cas d'erreur, la caisse est comptée à nouveau.</p>
      </header>
      <nav class="tabs" aria-label="Comptages et écarts">
        <a class="on" aria-current="page" [routerLink]="'/tresorerie/comptages'"><i class="pi pi-calculator" aria-hidden="true"></i> Comptages</a>
        <a [routerLink]="'/tresorerie/ecarts'"><i class="pi pi-exclamation-triangle" aria-hidden="true"></i> Écarts</a>
      </nav>

      <hydra-filter-bar listKey="cash-counts" [query]="query()" [filters]="filters()" [total]="total()" [defaultViews]="views"
                        searchPlaceholder="N° PV, caisse ou personne…" [exporting]="exporting()"
                        (queryChange)="go($event)" (exportClick)="exportExcel()" />
      <p class="sum">Somme des écarts, lignes filtrées : <strong>{{ fmt(totalGap()) }}</strong></p>

      <hydra-grid [columns]="columns" [rows]="rows()" [total]="total()" [page]="query().page" [size]="query().size"
                  [loading]="loading()" [error]="error()" [statusVisual]="look" emptyText="Aucun comptage pour ces filtres."
                  (rowClick)="open($event)" (pageChange)="toPage($event)" (retry)="load(query())" />

      <p-dialog [header]="selected()?.number ?? 'Comptage surprise demandé'" [(visible)]="detailVisible" [modal]="true"
                [style]="{ width: 'min(560px, 96vw)' }">
        @if (selected(); as c) {
          <p><strong>{{ c.potName }}</strong> — détenteur : {{ c.holderName ?? 'aucun' }}<br>
            @if (c.status === 'COUNTED') { Compté par {{ c.countedByName }} le {{ date(c.countedAt) }} }
            @else { Demandé à {{ c.countedByName }} }</p>
          @if (c.requestNote) { <p class="muted">Message : {{ c.requestNote }}</p> }
          @if (c.status === 'COUNTED') {
            <ul class="facts">
              <li>Compté : <strong>{{ fmt(c.counted ?? 0) }}</strong></li>
              <li>Attendu : <strong>{{ fmt(c.expected ?? 0) }}</strong></li>
              <li>Écart : <strong>{{ fmt(c.gap ?? 0) }}</strong></li>
              <li>Dernière opération : {{ c.lastNumber ?? '—' }}</li>
            </ul>
            @if (pieces().length) {
              <p class="muted">Détail : @for (p of pieces(); track p) { <span class="piece">{{ p }}</span> }</p>
            }
          }
          @if (c.note) { <p class="muted">Remarque : {{ c.note }}</p> }
          @if (c.signNote) { <p class="muted">Réponse du détenteur : {{ c.signNote }}</p> }
          @if (c.handoverToName) {
            <p>Remise à <strong>{{ c.handoverToName }}</strong> : {{ c.handoverSigned ? 'signée' : 'à signer' }}</p>
          }
          @if (c.toSign) {
            @if (c.toSign === 'HOLDER') {
              <label class="lbl" for="sign-note">Si vous n'êtes pas d'accord, expliquez pourquoi</label>
              <textarea id="sign-note" rows="2" [(ngModel)]="signNote" maxlength="500"></textarea>
            } @else {
              <p class="muted">Vous recevez cette caisse. Si le montant est faux, comptez-la à nouveau avant de signer.</p>
            }
            <div class="actions">
              @if (c.toSign === 'HOLDER') {
                <p-button label="Pas d'accord" icon="pi pi-times" severity="danger" [outlined]="true" [loading]="busy()"
                          (onClick)="sign(c, false)" />
              }
              <p-button label="Signer" icon="pi pi-check" severity="success" [loading]="busy()" (onClick)="sign(c, true)" />
            </div>
          }
          @if (c.canCancel) {
            <div class="actions">
              <p-button label="Annuler la demande" icon="pi pi-ban" severity="secondary" [outlined]="true" [loading]="busy()"
                        (onClick)="cancel(c)" />
            </div>
          }
        }
      </p-dialog>
    </section>
  `,
  styles: [`
    .page { display: flex; flex-direction: column; gap: 12px; }
    .head h1 { margin: 0 0 4px; font-size: 22px; font-weight: 800; display: flex; align-items: center; gap: 10px; }
    .head p { margin: 0; color: #64748b; font-size: 14px; }
    .sum { margin: 0; color: #475569; }
    .tabs { display: flex; gap: 8px; }
    .tabs a { color: #475569; text-decoration: none; font-weight: 600; padding: 6px 12px; border-bottom: 3px solid transparent; }
    .tabs a.on { color: #0f766e; border-color: #0d9488; }
    .muted { color: #64748b; }
    .facts { list-style: none; padding: 0; display: grid; grid-template-columns: 1fr 1fr; gap: 6px; }
    .piece { margin-right: 10px; white-space: nowrap; }
    .lbl { display: block; font-weight: 600; font-size: 13px; margin-bottom: 4px; }
    textarea { width: 100%; font: inherit; border: 1px solid #cbd5e1; border-radius: 8px; padding: 8px; }
    .actions { display: flex; justify-content: flex-end; gap: 8px; margin-top: 12px; }
  `],
})
export class CashCountsComponent {
  private svc = inject(CashCountService);
  private cash = inject(CashService);
  private route = inject(ActivatedRoute);
  private router = inject(Router);
  private msgs = inject(MessageService);
  private destroyRef = inject(DestroyRef);

  readonly look = countLook;
  readonly views: ListView[] = [
    { name: 'À signer', params: { state: 'TO_SIGN' } },
    { name: 'Avec écart', params: { state: 'GAP' } },
  ];
  readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' },
    { key: 'number', label: 'N° PV', kind: 'mono' },
    { key: 'countedAt', label: 'Date', kind: 'date' },
    { key: 'potName', label: 'Caisse' },
    { key: 'kindLabel', label: 'Type' },
    { key: 'countedByName', label: 'Compté par' },
    { key: 'counted', label: 'Compté', kind: 'money' },
    { key: 'expected', label: 'Attendu', kind: 'money' },
    { key: 'gap', label: 'Écart', kind: 'money' },
  ];
  filters = computed<FilterDef[]>(() => [
    { key: 'potId', label: 'Caisse', icon: 'pi-wallet', kind: 'select',
      options: this.cash.pots().filter(p => p.type !== 'BANK').map(p => ({ value: p.id, label: p.name })) },
    { key: 'state', label: 'État', icon: 'pi-flag', kind: 'select', options: [
      { value: 'TO_SIGN', label: 'À signer' }, { value: 'GAP', label: 'Avec écart' }, { value: 'REQUESTED', label: 'Surprise à faire' }] },
    { key: 'kind', label: 'Type', icon: 'pi-tag', kind: 'select', options: [
      { value: 'REGULAR', label: 'Comptage du détenteur' }, { value: 'SURPRISE', label: 'Comptage surprise' }] },
    { key: 'from', label: 'Du', icon: 'pi-calendar', kind: 'date' },
    { key: 'to', label: 'Au', icon: 'pi-calendar', kind: 'date' },
  ]);

  query = signal<ListQuery>(emptyQuery());
  rows = signal<Record<string, unknown>[]>([]);
  total = signal(0);
  totalGap = signal(0);
  loading = signal(true);
  error = signal(false);
  exporting = signal(false);
  selected = signal<CountRow | null>(null);
  detailVisible = signal(false);
  busy = signal(false);
  signNote = '';
  fmt = (a: number) => formatAmount(a);
  date = (d: string | null) => formatDate(d ?? '');
  /** « 3 × 20 TND » */
  pieces = computed<string[]>(() => {
    const raw = this.selected()?.denominations;
    return raw ? Object.entries(JSON.parse(raw) as Record<string, number>).map(([v, n]) => `${n} × ${v} TND`) : [];
  });

  private pending: Subscription | null = null;

  constructor() {
    this.cash.loadPots().pipe(takeUntilDestroyed()).subscribe();
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const q = fromParams(p, ['potId', 'state', 'kind', 'from', 'to']);
      this.query.set(q);
      this.load(q);
    });
  }

  go(q: ListQuery): void {
    void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) });
  }

  toPage(page: number): void {
    this.go({ ...this.query(), page });
  }

  load(q: ListQuery): void {
    this.pending?.unsubscribe();
    this.loading.set(true);
    this.error.set(false);
    this.pending = this.svc.counts(toApiParams(q)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: page => {
        this.rows.set(page.items.map(c => ({
          ...c, state: countState(c), kindLabel: c.kind === 'SURPRISE' ? 'Surprise' : 'Détenteur',
        }) as unknown as Record<string, unknown>));
        this.total.set(page.total);
        this.totalGap.set(page.totalGap);
        this.loading.set(false);
      },
      error: () => {
        this.rows.set([]);
        this.total.set(0);
        this.totalGap.set(0);
        this.error.set(true);
        this.loading.set(false);
      },
    });
  }

  open(row: Record<string, unknown>): void {
    this.signNote = '';
    this.selected.set(row as unknown as CountRow);
    this.detailVisible.set(true);
  }

  sign(c: CountRow, agreed: boolean): void {
    if (!agreed && !this.signNote.trim()) {
      this.msgs.add({ severity: 'warn', summary: 'Expliquez pourquoi vous n\'êtes pas d\'accord.' });
      return;
    }
    this.run(this.svc.sign(c.id, agreed, this.signNote.trim() || null), 'Comptage signé');
  }

  cancel(c: CountRow): void {
    this.run(this.svc.cancel(c.id), 'Demande annulée');
  }

  private run(call: ReturnType<CashCountService['sign']>, ok: string): void {
    this.busy.set(true);
    call.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: () => {
        this.busy.set(false);
        this.detailVisible.set(false);
        this.msgs.add({ severity: 'success', summary: ok });
        this.load(this.query());
      },
      error: err => {
        this.busy.set(false);
        this.msgs.add({ severity: 'error', summary: 'Action impossible', detail: serverMessage(err, 'Réessayez.') });
      },
    });
  }

  exportExcel(): void {
    this.exporting.set(true);
    this.svc.exportCounts(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `comptages-${localDay(new Date())}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => {
        this.exporting.set(false);
        this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' });
      },
    });
  }
}

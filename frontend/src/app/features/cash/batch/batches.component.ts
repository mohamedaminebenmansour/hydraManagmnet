import { isBox } from '@app/core/models/cash.model';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { catchError, of } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { CashService } from '@app/core/services/cash.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { MoneyComponent } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { AdvancePerson, BatchApi, BatchPage, Waiting } from './batch.api';
import { day, rowState, stateLook } from './batch-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const KEYS = ['status', 'kind'];

/**
 * T25 « Relevés de caisse » (docs/modules/cash/caisse-chantier.md §4.1): the boxes whose tickets wait, then every relevé. One click on a box
 * prepares its relevé with all its tickets; the tickets are then checked together, never one by one.
 */
@Component({
  selector: 'app-cash-batches',
  imports: [LoadingComponent, ButtonComponent, ChoiceComponent, EmptyComponent, ErrorComponent, FieldComponent, FilterBarComponent, GridComponent, IconComponent,
    MoneyComponent, PageComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Relevés de caisse" sub="Les tickets d'une caisse se vérifient ensemble, puis la caisse est rechargée du même montant.">
      @if (data()?.canDraft) { <hydra-button action kind="main" icon="add" label="Nouveau relevé" (press)="openNew()" /> }
      @if (failed()) { <hydra-error text="Impossible de lire les relevés." (retry)="load()" /> }
      @else if (data(); as d) {
        <div class="stack">
          <section class="sentence" aria-label="En une phrase">
            @for (w of d.sentence; track $index) { <p>{{ w }}</p> }
          </section>

          <section aria-labelledby="rc-w">
            <h2 id="rc-w">À préparer</h2>
            @if (d.waiting.length) {
              <div class="cards">
                @for (w of d.waiting; track w.potId) {
                  <article class="card">
                    <header>
                      <strong>{{ w.potName }}</strong>
                      <span class="who"><hydra-icon name="person" /> {{ w.holderName ?? 'Sans porteur' }} · {{ w.projectName }}</span>
                    </header>
                    <p class="big"><hydra-money [value]="w.total" [unit]="true" /></p>
                    <p class="note">{{ w.tickets }} ticket{{ w.tickets > 1 ? 's' : '' }} depuis le {{ dayText(w.oldest) }}
                      @if (w.withoutAmount) { · {{ w.withoutAmount }} sans montant }</p>
                    @if (d.canDraft) {
                      <hydra-button kind="main" icon="open" [label]="w.draftId ? 'Ouvrir le relevé' : 'Préparer le relevé'" [busy]="busy() === w.potId"
                                    (press)="prepare(w)" />
                    }
                  </article>
                }
              </div>
            } @else { <div class="card"><hydra-empty icon="ok" text="Aucun ticket du terrain n'attend : tout est vérifié." /></div> }
          </section>

          <section aria-labelledby="rc-l">
            <h2 id="rc-l">Les relevés</h2>
            <hydra-filter-bar listKey="cash-batches" [query]="query()" [filters]="filters" [total]="d.total" searchPlaceholder="N° RC, caisse, chantier, personne…"
                              [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
            <hydra-grid [columns]="columns" [rows]="rows()" [total]="d.total" [page]="query().page" [size]="query().size" [statusVisual]="look"
                        [totals]="totals()" [filtered]="filtered()" (clearFilters)="go(clear())" [loading]="loading()"
                        emptyText="Aucun relevé pour ces filtres." (rowClick)="open($event)" (pageChange)="go({ ...query(), page: $event })" />
          </section>
        </div>
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>

    <hydra-panel title="Nouveau relevé" [(open)]="newOpen">
      <div class="form">
        <hydra-choice label="Pour" [options]="kinds" [value]="kind()" (valueChange)="kind.set($any($event))" />
        @if (kind() === 'BOX') {
          <hydra-field label="Caisse" for="rc-pot" [error]="tried() && !potId() ? 'Choisissez la caisse.' : ''"
                       help="Les tickets du terrain de son porteur entrent tout seuls ; ceux d'un papier se tapent ensuite.">
            <select #p id="rc-pot" class="hy-input" (change)="potId.set(p.value)">
              <option value="">Choisir…</option>
              @for (b of boxes(); track b.id) { <option [value]="b.id" [selected]="b.id === potId()">{{ b.name }}</option> }
            </select>
          </hydra-field>
        } @else {
          <hydra-field label="Personne" for="rc-party" [error]="tried() && !partyId() ? 'Choisissez la personne.' : ''"
                       help="Seules les personnes qui ont une avance ouverte sont proposées.">
            <select #q id="rc-party" class="hy-input" (change)="partyId.set(q.value)">
              <option value="">Choisir…</option>
              @for (a of people(); track a.partyId) { <option [value]="a.partyId" [selected]="a.partyId === partyId()">{{ a.name }} — {{ money(a.open) }} TND ouverts</option> }
            </select>
          </hydra-field>
          @if (!people().length) { <p class="note">Aucune avance ouverte. Une avance se donne avec « Payer », type d'argent « Avance à justifier ».</p> }
        }
      </div>
      <hydra-button foot kind="main" icon="ok" label="Créer le relevé" [busy]="busy() === 'new'" (press)="create()" />
    </hydra-panel>
  `,
  styles: `
    .stack, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .stack { gap: var(--hy-6); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .sentence { gap: var(--hy-1); padding: var(--hy-4); border-inline-start: 4px solid var(--hy-brand); border-radius: var(--hy-r-l); background: var(--hy-brand-soft); }
    .sentence p { margin: 0; font-size: var(--hy-text-l); line-height: 1.45; }
    .sentence p:first-child { font-weight: 700; }
    .cards { display: grid; grid-template-columns: repeat(auto-fill, minmax(260px, 1fr)); gap: var(--hy-3); }
    .card { display: grid; gap: var(--hy-2); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .card header { display: grid; gap: 2px; }
    .who, .note { color: var(--hy-ink-2); font-size: var(--hy-text-s); margin: 0; display: flex; gap: var(--hy-1); align-items: center; flex-wrap: wrap; }
    .big { margin: 0; font-size: var(--hy-title); font-weight: 700; }
    .form { display: grid; gap: var(--hy-5); }
    @media (max-width: 600px) { .sentence p { font-size: var(--hy-text); } }
  `,
})
export class CashBatchesComponent {
  private readonly api = inject(BatchApi);
  private readonly cash = inject(CashService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly data = signal<BatchPage | null>(null);
  protected readonly failed = signal(false);
  protected readonly loading = signal(false);
  protected readonly exporting = signal(false);
  protected readonly busy = signal<string | null>(null);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly newOpen = signal(false);
  protected readonly kind = signal<'BOX' | 'ADVANCE'>('BOX');
  protected readonly potId = signal('');
  protected readonly partyId = signal('');
  protected readonly tried = signal(false);
  protected readonly boxes = signal<{ id: string; name: string }[]>([]);
  protected readonly people = signal<AdvancePerson[]>([]);
  protected readonly dayText = day;
  protected readonly look = stateLook;
  protected readonly money = (n: number) => new Intl.NumberFormat('fr-FR', { minimumFractionDigits: 3, maximumFractionDigits: 3 }).format(n);

  protected readonly kinds: ChoiceOption[] = [
    { value: 'BOX', label: 'Une caisse', icon: 'money' }, { value: 'ADVANCE', label: 'L\'avance d\'une personne', icon: 'person' },
  ];
  protected readonly filters: FilterDef[] = [
    { key: 'status', label: 'État', icon: 'pi-filter', kind: 'select',
      options: [{ value: 'DRAFT', label: 'En préparation' }, { value: 'VALIDATED', label: 'Validés' }, { value: 'CANCELLED', label: 'Abandonnés' }] },
    { key: 'kind', label: 'Type', icon: 'pi-wallet', kind: 'select',
      options: [{ value: 'BOX', label: 'Caisse' }, { value: 'ADVANCE', label: 'Justification d\'avance' }] },
  ];
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'numberText', label: 'Numéro', sub: 'dateText' },
    { key: 'potName', label: 'Caisse', sub: 'holderName' }, { key: 'whereText', label: 'Chantier ou personne' },
    { key: 'tickets', label: 'Tickets', kind: 'num' }, { key: 'retained', label: 'Retenu', kind: 'money', card: 'amount' },
    { key: 'refillAmount', label: 'Recharge', kind: 'money' }, { key: 'validatedBy', label: 'Validé par' },
  ];

  protected readonly rows = computed(() => (this.data()?.items ?? []).map(r => ({
    ...r, state: rowState(r.status, r.refill), numberText: r.number ?? 'Brouillon',
    dateText: r.validatedAt ? `validé le ${day(r.validatedAt)}` : `créé le ${day(r.createdOn)}`,
    whereText: r.kind === 'ADVANCE' ? `Avance de ${r.partyName}` : r.projectName,
    holderName: r.holderName ?? 'Sans porteur', validatedBy: r.validatedBy ?? '—',
  } as Record<string, unknown>)));
  /** Total of the filtered relevés (FE-04), computed by the server on all pages. */
  protected readonly totals = computed(() => ({ retained: this.data()?.retainedTotal ?? 0 }));
  protected readonly filtered = computed(() => isFiltered(this.query()));

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => { this.query.set(fromParams(p, KEYS)); this.load(); });
  }

  load(): void {
    this.failed.set(false);
    this.loading.set(true);
    this.api.list(toApiParams(this.query())).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => { this.data.set(d); this.loading.set(false); },
      error: () => { this.data.set(null); this.failed.set(true); this.loading.set(false); },
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected clear(): ListQuery { return cleared(this.query()); }

  protected open(r: Record<string, unknown>): void { void this.router.navigate(['/tresorerie/releves', r['id']]); }

  protected prepare(w: Waiting): void {
    if (w.draftId) { void this.router.navigate(['/tresorerie/releves', w.draftId]); return; }
    this.busy.set(w.potId);
    this.api.create({ kind: 'BOX', potId: w.potId }).subscribe({
      next: c => { this.busy.set(null); void this.router.navigate(['/tresorerie/releves', c.id]); },
      error: err => { this.busy.set(null); this.msgs.add({ severity: 'error', summary: 'Relevé impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected openNew(): void {
    this.tried.set(false);
    this.cash.loadPots().pipe(catchError(() => of([]))).subscribe(list => this.boxes.set(list.filter(p => isBox(p) && p.active !== false)));
    this.api.advances({ size: '200' }).pipe(catchError(() => of(null))).subscribe(p => this.people.set(p?.items ?? []));
    this.newOpen.set(true);
  }

  protected create(): void {
    this.tried.set(true);
    const box = this.kind() === 'BOX';
    if (box ? !this.potId() : !this.partyId()) return;
    this.busy.set('new');
    this.api.create(box ? { kind: 'BOX', potId: this.potId() } : { kind: 'ADVANCE', partyId: this.partyId() }).subscribe({
      next: c => { this.busy.set(null); this.newOpen.set(false); void this.router.navigate(['/tresorerie/releves', c.id]); },
      error: err => { this.busy.set(null); this.msgs.add({ severity: 'error', summary: 'Relevé impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'releves-de-caisse.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

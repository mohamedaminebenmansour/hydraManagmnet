import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { serverMessage } from '@app/core/services/bank.service';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, cleared, emptyQuery, fromParams, isFiltered, toApiParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { MoneyComponent, moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { AdvanceOne, AdvancePage, BatchApi } from './batch.api';
import { MOVE_TEXT, day, lateLook, sinceText } from './batch-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const KEYS = ['state'];

/**
 * T25 « Avances ouvertes » (caisse-chantier.md §4.3, CB9): money given to a person before the tickets. One line per person: given, returned,
 * justified, still open. The open part is closed by tickets (a relevé of the advance) or by money given back.
 */
@Component({
  selector: 'app-cash-advances',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, FilterBarComponent, GridComponent, MoneyComponent, PageComponent, PanelComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Avances ouvertes" sub="L'argent donné avant les tickets : chaque personne justifie par ses tickets ou rend le reste.">
      <hydra-button action kind="main" icon="pay" label="Donner une avance" link="/tresorerie/operations/new" [params]="{ type: 'OUT', moneyKind: 'ADVANCE' }" />
      @if (failed()) { <hydra-error text="Impossible de lire les avances." (retry)="load()" /> }
      @else if (data(); as d) {
        <div class="stack">
          <section class="sentence" aria-label="En une phrase">
            <p>{{ d.openTotal > 0 ? money(d.openTotal) + ' TND donnés en avance restent à justifier.' : 'Aucune avance ne reste ouverte.' }}</p>
            @if (d.late) { <p>{{ d.late }} personne{{ d.late > 1 ? 's ont' : ' a' }} une avance de plus de {{ d.lateDays }} jours.</p> }
          </section>
          <hydra-filter-bar listKey="cash-advances" [query]="query()" [filters]="filters" [total]="d.total" searchPlaceholder="Personne…"
                            [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
          <hydra-grid [columns]="columns" [rows]="rows()" [total]="d.total" [page]="query().page" [size]="query().size" [statusVisual]="look"
                      [totals]="{ open: d.openTotal }" [filtered]="filtered()" (clearFilters)="go(clear())" [loading]="loading()"
                      emptyText="Aucune avance pour ces filtres." (rowClick)="openPerson($any($event['partyId']))" (pageChange)="go({ ...query(), page: $event })" />
        </div>
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>

    <hydra-panel [title]="one()?.person?.name ?? 'Avance'" [(open)]="personOpen">
      @if (one(); as o) {
        <div class="form">
          <dl class="figures">
            <div><dt>Donné</dt><dd><hydra-money [value]="o.person.given" /></dd></div>
            <div><dt>Rendu</dt><dd><hydra-money [value]="o.person.returned" /></dd></div>
            <div><dt>Justifié</dt><dd><hydra-money [value]="o.person.justified" /></dd></div>
            <div class="main"><dt>Reste ouvert</dt><dd><hydra-money [value]="o.person.open" [unit]="true" /></dd></div>
          </dl>
          <p class="note">{{ o.person.open > 0 ? 'Ouverte depuis le ' + since(o.person.since, o.person.days) : 'Rien ne reste à justifier.' }}</p>
          <h3>Mouvements</h3>
          <ul class="moves">
            @for (m of o.moves; track m.movementId) {
              <li>
                <span>{{ dayText(m.date) }}</span>
                <span><strong>{{ moveText(m.kind) }}</strong>
                  @if (m.batchId) { · <a [routerLink]="['/tresorerie/releves', m.batchId]">{{ m.batchNumber }}</a> }
                  @else if (m.number) { · <a [routerLink]="['/tresorerie/operations', m.movementId]">{{ m.number }}</a> }
                  @if (m.label) { <small>{{ m.label }}</small> }</span>
                <span class="num" [class.out]="m.kind === 'GIVEN'">{{ m.kind === 'GIVEN' ? '+' : '−' }}<hydra-money [value]="m.amount" /></span>
              </li>
            }
          </ul>
        </div>
      } @else { <hydra-loading shape="page" /> }
      <div foot class="foot">
        @if (one(); as o) {
          @if (o.canJustify && o.person.open > 0) {
            <hydra-button kind="main" icon="document" [label]="o.person.draftId ? 'Ouvrir le relevé en cours' : 'Justifier avec des tickets'"
                          [busy]="busy()" (press)="justify(o)" />
          }
          @if (o.canReceive && o.person.open > 0) {
            <hydra-button icon="receive" label="Encaisser le retour" link="/tresorerie/operations/new"
                          [params]="{ type: 'IN', partyId: o.person.partyId, moneyKind: 'ADVANCE' }" />
          }
        }
      </div>
    </hydra-panel>
  `,
  styles: `
    .stack { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .sentence { display: grid; gap: var(--hy-1); padding: var(--hy-4); border-inline-start: 4px solid var(--hy-brand); border-radius: var(--hy-r-l); background: var(--hy-brand-soft); }
    .sentence p { margin: 0; font-size: var(--hy-text-l); }
    .sentence p:first-child { font-weight: 700; }
    .form { display: grid; gap: var(--hy-3); }
    .figures { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-2); margin: 0; }
    .figures div { padding: var(--hy-3); border: 1px solid var(--hy-line); border-radius: var(--hy-r); }
    .figures .main { border-color: var(--hy-brand); background: var(--hy-brand-soft); }
    dt { color: var(--hy-ink-2); font-size: var(--hy-text-s); } dd { margin: 0; font-weight: 700; }
    h3 { margin: var(--hy-2) 0 0; font-size: var(--hy-text); }
    .note { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .moves { list-style: none; margin: 0; padding: 0; display: grid; }
    .moves li { display: grid; grid-template-columns: 90px minmax(0, 1fr) auto; gap: var(--hy-2); padding: var(--hy-2) 0; border-top: 1px solid var(--hy-line); }
    .moves small { display: block; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .num { text-align: end; font-variant-numeric: tabular-nums; white-space: nowrap; }
    .out { font-weight: 700; }
    .foot { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .foot:empty { display: none; }
    @media (max-width: 600px) { .sentence p { font-size: var(--hy-text); } }
  `,
})
export class CashAdvancesComponent {
  private readonly api = inject(BatchApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly data = signal<AdvancePage | null>(null);
  protected readonly one = signal<AdvanceOne | null>(null);
  protected readonly failed = signal(false);
  protected readonly loading = signal(false);
  protected readonly exporting = signal(false);
  protected readonly busy = signal(false);
  protected readonly personOpen = signal(false);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly money = moneyText;
  protected readonly dayText = day;
  protected readonly since = sinceText;
  protected readonly moveText = (k: keyof typeof MOVE_TEXT) => MOVE_TEXT[k];
  protected readonly look = (code: string) => lateLook(code === 'LATE', code === 'CLOSED' ? 0 : 1);

  protected readonly filters: FilterDef[] = [
    { key: 'state', label: 'État', icon: 'pi-filter', kind: 'select',
      options: [{ value: 'LATE', label: 'En retard' }, { value: 'CLOSED', label: 'Soldées' }, { value: 'ALL', label: 'Toutes' }] },
  ];
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'name', label: 'Personne' }, { key: 'sinceText', label: 'Ouverte depuis' },
    { key: 'given', label: 'Donné', kind: 'money' }, { key: 'returned', label: 'Rendu', kind: 'money' },
    { key: 'justified', label: 'Justifié', kind: 'money' }, { key: 'open', label: 'Reste ouvert', kind: 'money' },
  ];
  protected readonly rows = computed(() => (this.data()?.items ?? []).map(p => ({
    ...p, state: p.open <= 0 ? 'CLOSED' : p.late ? 'LATE' : 'OPEN', sinceText: sinceText(p.since, p.days),
  } as Record<string, unknown>)));
  protected readonly filtered = computed(() => isFiltered(this.query()));

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      this.query.set(fromParams(p, KEYS));
      this.load();
      const who = p.get('personne');
      if (who) this.openPerson(who);
    });
  }

  load(): void {
    this.failed.set(false);
    this.loading.set(true);
    this.api.advances(toApiParams(this.query())).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: d => { this.data.set(d); this.loading.set(false); },
      error: () => { this.data.set(null); this.failed.set(true); this.loading.set(false); },
    });
  }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected clear(): ListQuery { return cleared(this.query()); }

  protected openPerson(partyId: string): void {
    this.one.set(null);
    this.personOpen.set(true);
    this.api.advance(partyId).subscribe({
      next: o => this.one.set(o),
      error: err => { this.personOpen.set(false); this.msgs.add({ severity: 'error', summary: 'Avance illisible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected justify(o: AdvanceOne): void {
    if (o.person.draftId) { void this.router.navigate(['/tresorerie/releves', o.person.draftId]); return; }
    this.busy.set(true);
    this.api.create({ kind: 'ADVANCE', partyId: o.person.partyId }).subscribe({
      next: c => { this.busy.set(false); void this.router.navigate(['/tresorerie/releves', c.id]); },
      error: err => { this.busy.set(false); this.msgs.add({ severity: 'error', summary: 'Relevé impossible', detail: serverMessage(err, 'Réessayez.') }); },
    });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.exportAdvances(toApiParams(this.query(), false)).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, 'avances-ouvertes.xlsx');
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

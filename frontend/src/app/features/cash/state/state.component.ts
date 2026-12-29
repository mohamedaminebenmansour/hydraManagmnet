import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { MessageService } from 'primeng/api';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { plain } from '@app/shared/forms/pick.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { AccountGapComponent } from './account-gap.component';
import { AlertListComponent } from './alert-list.component';
import { AlertRulesComponent } from './alert-rules.component';
import { AlertSnoozeComponent } from './alert-snooze.component';
import { ALERTS, accountState, ago, day, stateLook } from './alert-words';
import { Account, MoneyAlert, MoneyState, StateApi } from './state.api';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const KEYS = ['type', 'state', 'alert', 'who'];

/** « État des comptes » (T29): what must be repaired first, then each account with its proof. One request; the lists are short, so the filters work here. */
@Component({
  selector: 'app-money-state',
  imports: [LoadingComponent, AccountGapComponent, AlertListComponent, AlertRulesComponent, AlertSnoozeComponent, ButtonComponent, ChoiceComponent, EmptyComponent, ErrorComponent,
    FilterBarComponent, GridComponent, PageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="État des comptes" sub="Chaque banque et chaque caisse, avec sa dernière preuve">
      <hydra-button action kind="quiet" icon="history" label="Soldes de départ" (press)="router.navigateByUrl('/soldes-de-depart')" />
      @if (canSettle) { <hydra-button action icon="settings" label="Régler les alertes" (press)="rules.show()" /> }
      @if (failed()) { <hydra-error text="Impossible de lire l'état des comptes." (retry)="load()" /> }
      @else if (state(); as s) {
        <div class="stack">
          <section aria-labelledby="st-a">
            <header><h2 id="st-a">À surveiller</h2>
              @if (others()) { <hydra-choice label="Voir les alertes" [options]="whose" [value]="who()" (valueChange)="param('who', $event)" /> }
              @if (one('alert'); as c) { <hydra-button kind="quiet" icon="close" [label]="'Seulement : ' + short(c)" (press)="param('alert', null)" /> }
            </header>
            @if (awake().length) {
              <app-alert-list [alerts]="awake()" [canSnooze]="s.canSnooze" (look)="openGap($event.subject)" (snooze)="later.show($event)" (resume)="resume($event)" />
            } @else { <div class="card"><hydra-empty icon="ok" [text]="nothing()" /></div> }
            @if (asleep().length) {
              <details><summary>{{ asleep().length === 1 ? '1 alerte reportée' : asleep().length + ' alertes reportées' }}</summary>
                <app-alert-list [alerts]="asleep()" [canSnooze]="s.canSnooze" (look)="openGap($event.subject)" (resume)="resume($event)" /></details>
            }
          </section>
          <section aria-labelledby="st-c">
            <h2 id="st-c">Comptes</h2>
            <hydra-filter-bar listKey="money-state" [query]="query()" [filters]="filters" [total]="found().length" searchPlaceholder="Compte, banque ou responsable…"
                              [exporting]="exporting()" (queryChange)="go($event)" (exportClick)="exportExcel()" />
            <hydra-grid [columns]="columns" [rows]="rows()" [total]="found().length" [page]="query().page" [size]="query().size" [statusVisual]="look"
                        emptyText="Aucun compte pour ces filtres." (rowClick)="openRow($event)" (pageChange)="go({ ...query(), page: $event })" />
          </section>
        </div>
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
    <app-account-gap [account]="chosen()" [(open)]="gapOpen" />
    <app-alert-snooze #later (done)="state.set($event)" />
    <app-alert-rules #rules (saved)="load()" />
  `,
  styles: `
    .stack, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .stack { gap: var(--hy-6); }
    header { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2) var(--hy-4); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    hydra-choice { width: 280px; }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    summary { width: fit-content; padding: var(--hy-3) 0; color: var(--hy-brand-strong); font-weight: 600; cursor: pointer; }
    p { color: var(--hy-ink-2); }
  `,
})
export class MoneyStateComponent {
  private readonly api = inject(StateApi);
  private readonly route = inject(ActivatedRoute);
  protected readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly canSettle = inject(AuthService).can(PERM.ORG_SETTINGS);
  protected readonly whose: ChoiceOption[] = [{ value: 'ME', label: 'Pour moi', icon: 'person' }, { value: 'ALL', label: 'Toutes', icon: 'todo' }];
  protected readonly filters: FilterDef[] = [
    { key: 'type', label: 'Type', icon: 'pi-wallet', kind: 'select', options: [{ value: 'BANK', label: 'Banques' }, { value: 'BOX', label: 'Caisses' }] },
    { key: 'state', label: 'État', icon: 'pi-exclamation-triangle', kind: 'select', options: [{ value: 'watch', label: 'À surveiller' }, { value: 'ok', label: 'En ordre' }] },
  ];
  protected readonly columns: GridColumn[] = [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'name', label: 'Compte', sub: 'under' }, { key: 'check', label: 'Dernière preuve', sub: 'checkAgo' },
    { key: 'balance', label: 'Solde (TND)', kind: 'money', card: 'amount' }, { key: 'rest', label: 'Inexpliqué (TND)', kind: 'money' }, { key: 'minimum', label: 'Minimum (TND)', kind: 'money' },
  ];
  protected readonly look = stateLook;

  protected readonly state = signal<MoneyState | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly query = signal<ListQuery>(emptyQuery());
  protected readonly chosen = signal<Account | null>(null);
  protected readonly gapOpen = signal(false);

  /** Some alerts are for somebody else: only then the choice « Pour moi / Toutes » says something. */
  protected readonly others = computed(() => (this.state()?.alerts ?? []).some(a => !a.mine));
  protected readonly who = computed(() => this.one('who') === 'ALL' ? 'ALL' : 'ME');
  private readonly mine = computed(() => { const c = this.one('alert'); return (this.state()?.alerts ?? []).filter(a => (!c || a.code === c) && (this.who() === 'ALL' || a.mine)); });
  protected readonly awake = computed(() => this.mine().filter(a => !a.snoozed));
  protected readonly asleep = computed(() => this.mine().filter(a => a.snoozed));
  protected readonly nothing = computed(() => this.one('alert') ? 'Aucune alerte de ce type.'
    : this.others() && this.who() === 'ME' ? 'Rien à surveiller pour vous.' : 'Rien à surveiller : vos comptes sont en ordre.');

  protected readonly found = computed(() => {
    const s = this.state(), type = this.one('type'), wanted = this.one('state'), q = plain(this.query().q.trim());
    return (s?.accounts ?? []).map(a => this.row(a, accountState(a, s!.alerts)))
      .filter(r => (!type || (r['type'] === 'BANK') === (type === 'BANK')) && (!wanted || (r['tone'] === 'ok') === (wanted === 'ok')) && (!q || plain(`${r['name']} ${r['under']}`).includes(q)));
  });
  protected readonly rows = computed(() => { const { page, size } = this.query(); return this.found().slice(page * size, (page + 1) * size); });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => this.query.set(fromParams(p, KEYS)));
    this.load();
  }

  protected load(): void {
    this.failed.set(false);
    this.api.read().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: s => this.state.set(s), error: () => { this.state.set(null); this.failed.set(true); } });
  }

  protected one(key: string): string | undefined { return this.query().f[key]?.[0]; }

  protected short(code: string): string { return ALERTS[code as MoneyAlert['code']]?.short ?? code; }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected param(key: string, value: string | null): void { void this.router.navigate([], { relativeTo: this.route, queryParams: { [key]: value }, queryParamsHandling: 'merge' }); }

  /** A bank opens the detail of its difference; a box has its own page, where it is counted. */
  protected openRow(r: Record<string, unknown>): void {
    if (r['type'] === 'BANK') this.openGap(r['id'] as string);
    else void this.router.navigate(['/tresorerie/caisses', r['id']]);
  }

  protected openGap(id: string): void {
    this.chosen.set(this.state()?.accounts.find(a => a.id === id) ?? null);
    this.gapOpen.set(this.chosen() != null);
  }

  protected resume(a: MoneyAlert): void {
    this.api.snooze(a, null, null).subscribe({ next: s => this.state.set(s), error: () => this.msgs.add({ severity: 'error', summary: 'Action impossible', detail: 'Réessayez.' }) });
  }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.api.export().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, `etat-comptes-${new Date().toISOString().slice(0, 10)}.xlsx`);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        this.exporting.set(false);
      },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Export impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }

  private row(a: Account, s: { state: string; tone: string }): Record<string, unknown> {
    const bank = a.type === 'BANK';
    return {
      ...s, id: a.id, type: a.type, name: a.name, under: bank ? a.bankName ?? '' : a.holderName ?? 'Sans responsable',
      check: a.lastCheck ? `${bank ? 'Relevé' : 'Comptage'} du ${day(a.lastCheck)}` : bank ? 'Aucun relevé' : 'Jamais comptée', checkAgo: a.lastCheck ? ago(a.lastCheck) : '',
      balance: a.balance, rest: bank ? a.gap?.rest : a.openGap, minimum: a.minimum,
    };
  }
}

import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { plain } from '@app/shared/forms/pick.component';
import { FilterBarComponent, FilterDef } from '@app/shared/list/filter-bar.component';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ListQuery, emptyQuery, fromParams, toParams } from '@app/shared/list/list-query';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { moneyText } from '@app/shared/ui/money.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { CompanyBoard, DashboardApi, DashSite, Decision } from './dashboard.api';
import { compareText, day, decisionDetail, decisionLink, decisionTitle, flowLink, siteLook, siteState, sourceLink, statementText } from './dashboard-words';
import { leftText } from '../source/source-words';
import { DashFigureComponent } from './figure.component';
import { lowLook, lowNote } from '../forecast/forecast-words';
import { StartMarkComponent } from '@app/features/depart/start-mark.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const KEYS = ['state'];

/**
 * T30 « Tableau de bord » of the company (docs/modules/cash/tableaux-de-bord.md §4.1): the sentence, six figures at most, the decisions,
 * the chantiers. One request; every figure is calculated by the server and opens the page that gives the same amount.
 */
@Component({
  selector: 'app-company-dashboard',
  imports: [LoadingComponent, StartMarkComponent, ButtonComponent, DashFigureComponent, EmptyComponent, ErrorComponent, FilterBarComponent, GridComponent, IconComponent, ListRowComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './company.component.html',
  styles: `
    .stack, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .stack { gap: var(--hy-6); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .sentence { gap: var(--hy-1); padding: var(--hy-4); border-inline-start: 4px solid var(--hy-brand); border-radius: var(--hy-r-l); background: var(--hy-brand-soft); }
    .sentence p { margin: 0; font-size: var(--hy-text-l); line-height: 1.45; }
    .sentence p:first-child { font-weight: 700; }
    .sentence .part { display: flex; gap: var(--hy-2); align-items: center; font-size: var(--hy-text); color: var(--hy-info); }
    .figures { grid-template-columns: repeat(3, minmax(0, 1fr)); }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .hint { margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .owed a { color: var(--hy-brand-strong); }
    .owed { display: flex; gap: var(--hy-2); align-items: center; margin-top: calc(-1 * var(--hy-4)); }
    hydra-button[kind="quiet"] { justify-self: start; }
    @media (max-width: 860px) { .figures { display: flex; flex-wrap: wrap; } .figures > * { flex: 1 1 40%; min-width: min-content; } .sentence p { font-size: var(--hy-text); } }
  `,
})
export class CompanyDashboardComponent {
  private readonly api = inject(DashboardApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly destroyRef = inject(DestroyRef);

  protected readonly filters: FilterDef[] = [
    { key: 'state', label: 'État', icon: 'pi-exclamation-triangle', kind: 'select',
      options: [{ value: 'alert', label: "Payé plus qu'encaissé" }, { value: 'short', label: 'Vit de la société' }, { value: 'ok', label: 'Vit de son argent' }] },
  ];
  protected readonly look = siteLook;
  protected readonly board = signal<CompanyBoard | null>(null);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly printing = signal(false);
  protected readonly query = signal<ListQuery>(emptyQuery());

  protected readonly sub = computed(() => {
    const b = this.board();
    return b ? `Chiffres calculés le ${day(b.today)}, chacun s'ouvre sur ses lignes` : "L'argent de la société en un coup d'œil";
  });
  /** T43: with a margin the table has no room for the signed amount: it goes under the name (its total stays in the Excel). */
  private readonly hasMargin = computed(() => !!this.board()?.sites.some(s => s.margin != null));
  protected readonly columns = computed<GridColumn[]>(() => [
    { key: 'state', label: 'État', kind: 'status' }, { key: 'name', label: 'Chantier', sub: 'who' },
    ...(this.hasMargin() ? [] : [{ key: 'market', label: 'Marché', kind: 'money' as const }]),
    ...(this.board()?.seesCost !== false ? [{ key: 'committed', label: 'Engagé HT', kind: 'money' as const }, { key: 'cost', label: 'Coût HT', kind: 'money' as const }] : []),
    { key: 'in', label: 'Encaissé TTC', kind: 'money' }, { key: 'out', label: 'Payé TTC', kind: 'money' }, { key: 'balance', label: 'Encaissé − payé', kind: 'money' },
    ...(this.hasMargin() ? [{ key: 'margin', label: 'Marge HT', kind: 'money' as const }] : []),
  ]);
  protected readonly found = computed(() => {
    const wanted = this.query().f['state']?.[0], q = plain(this.query().q.trim());
    return (this.board()?.sites ?? []).map(s => ({ ...s, state: siteState(s),
      who: [s.client, this.hasMargin() && s.market != null ? 'marché ' + moneyText(s.market) : ''].filter(Boolean).join(' · ') } as Record<string, unknown> & DashSite))
      .filter(s => (!wanted || (wanted === 'alert' ? s.alert : wanted === 'short' ? !s.alert && s.balance < 0 : s.balance >= 0))
        && (!q || plain(`${s.name} ${s.client ?? ''}`).includes(q)));
  });
  protected readonly rows = computed(() => { const { page, size } = this.query(); return this.found().slice(page * size, (page + 1) * size); });
  /** Total of the filtered lines (FE-04), never of the page only. */
  protected readonly totals = computed(() => {
    const sum = (k: keyof DashSite) => this.found().reduce((n, s) => n + ((s[k] as number | null) ?? 0), 0);
    return { market: sum('market'), committed: sum('committed'), cost: sum('cost'), in: sum('in'), out: sum('out'), balance: sum('balance'), margin: sum('margin') };
  });
  protected readonly statement = computed(() => { const b = this.board()!; return statementText(b.money.oldestBank, b.money.oldestStatement, b.today); });
  protected readonly watchWords = computed(() => {
    const w = this.board()!.watch;
    if (!w.red && !w.orange) return 'Rien';
    return [w.red ? `${w.red} rouge${w.red > 1 ? 's' : ''}` : '', w.orange ? `${w.orange} orange${w.orange > 1 ? 's' : ''}` : ''].filter(Boolean).join(', ');
  });
  /** T31: the state in words beside the colour, then the week and the minimum. */
  protected readonly lowText = computed(() => { const l = this.board()!.low; return l ? `${lowLook(l.state, l.minimum).label} · ${lowNote(l)}` : 'Sans point de départ, pas de point bas'; });
  protected readonly inLink = computed(() => { const m = this.board()!.month; return flowLink(m.from, m.to, 'IN'); });
  protected readonly outLink = computed(() => { const m = this.board()!.month; return flowLink(m.from, m.to, 'OUT'); });

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => this.query.set(fromParams(p, KEYS)));
    this.load();
  }

  protected load(): void {
    this.failed.set(false);
    this.api.company().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({ next: b => this.board.set(b), error: () => { this.board.set(null); this.failed.set(true); } });
  }

  protected readonly sourceLink = computed(() => { const m = this.board()!.month; return sourceLink(m.from, m.to); });
  protected readonly left = leftText;
  protected compare(now: number, before: number): string { const m = this.board()!.month; return compareText(now, before, m.beforeFrom, m.beforeTo); }
  protected tnd(v: number): string { return moneyText(v) + ' TND'; }
  protected title(d: Decision): string { return decisionTitle(d); }
  protected detail(d: Decision): string { return decisionDetail(d); }
  protected open(d: Decision) { return decisionLink(d); }

  protected go(q: ListQuery): void { void this.router.navigate([], { relativeTo: this.route, queryParams: toParams(q) }); }

  protected openSite(r: Record<string, unknown>): void { void this.router.navigate(['/projects', r['id'], 'tableau']); }

  protected exportExcel(): void {
    this.exporting.set(true);
    this.download(this.api.exportSites(), `chantiers-${this.board()?.today ?? ''}.xlsx`, () => this.exporting.set(false));
  }

  protected monday(): void {
    this.printing.set(true);
    this.download(this.api.monday(), `recap-semaine-${this.board()?.today ?? ''}.pdf`, () => this.printing.set(false));
  }

  private download(file: ReturnType<DashboardApi['monday']>, name: string, done: () => void): void {
    file.pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: blob => {
        const url = URL.createObjectURL(blob);
        triggerBrowserDownload(url, name);
        setTimeout(() => URL.revokeObjectURL(url), 10_000);
        done();
      },
      error: () => { done(); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { HttpErrorResponse } from '@angular/common/http';
import { ActivatedRoute } from '@angular/router';
import { GridColumn, GridComponent } from '@app/shared/list/grid.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { moneyText } from '@app/shared/ui/money.component';
import { DashboardApi, SiteBoard } from './dashboard.api';
import { compareText, day, flowLink, monthName } from './dashboard-words';
import { DashFigureComponent } from './figure.component';
import { SiteStateComponent } from './site-state.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/**
 * T30 dashboard of one chantier (docs/modules/cash/tableaux-de-bord.md §4.2). Each half of the figures needs its own right; the server
 * sends null for what the person may not read, and the page does not show it. T72: the first tab of the page of the chantier, which draws the title; what is
 * between its tags goes with the money. T43: the client's account and the margin, HT with HT, on the same days (TB11).
 */
@Component({
  selector: 'app-site-dashboard',
  imports: [ButtonComponent, LoadingComponent, DashFigureComponent, ErrorComponent, GridComponent, IconComponent, SiteStateComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  templateUrl: './site.component.html',
  styles: `
    .stack, section { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-3); }
    .stack { gap: var(--hy-6); }
    h2 { margin: 0; font-size: var(--hy-text-l); }
    .sentence { gap: var(--hy-1); padding: var(--hy-4); border-inline-start: 4px solid var(--hy-brand); border-radius: var(--hy-r-l); background: var(--hy-brand-soft); }
    .sentence.short { border-color: var(--hy-wait); background: var(--hy-wait-soft); }
    .sentence p { margin: 0; font-size: var(--hy-text-l); line-height: 1.45; }
    .sentence p:first-child { font-weight: 700; }
    .figures { display: grid; grid-template-columns: repeat(3, minmax(0, 1fr)); gap: var(--hy-3); }
    .hint { display: flex; gap: var(--hy-2); align-items: baseline; margin: 0; color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    @media (max-width: 860px) { .figures { display: flex; flex-wrap: wrap; } .figures > * { flex: 1 1 40%; min-width: min-content; } .sentence p { font-size: var(--hy-text); } }
  `,
})
export class SiteDashboardComponent {
  private readonly api = inject(DashboardApi);
  private readonly destroyRef = inject(DestroyRef);

  /** May this person fill the amount of the market? */
  readonly editable = input(false);
  protected readonly id = inject(ActivatedRoute).snapshot.paramMap.get('id') ?? '';
  protected readonly columns: GridColumn[] = [
    { key: 'label', label: 'Mois' }, { key: 'in', label: 'Encaissé TTC', kind: 'money' }, { key: 'out', label: 'Payé TTC', kind: 'money' },
    { key: 'net', label: 'Le mois', kind: 'money' }, { key: 'running', label: 'Depuis le début', kind: 'money' },
  ];
  protected readonly board = signal<SiteBoard | null>(null);
  protected readonly failed = signal<string | null>(null);

  /** The newest month first: it is the one read every week. */
  protected readonly monthRows = computed(() => [...(this.board()?.months ?? [])].reverse().map(m => ({ ...m, label: monthName(m.month) })));
  protected readonly inLink = computed(() => flowLink(null, this.board()!.today, 'IN', this.id));
  protected readonly outLink = computed(() => flowLink(null, this.board()!.today, 'OUT', this.id));
  protected readonly allLink = computed(() => flowLink(null, this.board()!.today, undefined, this.id));

  protected readonly worksNote = computed(() => {
    const p = this.board()!.account!.position;
    if (!p.asOf) return 'Aucun décompte émis';
    if (p.openedOn && !p.decomptes) return `Situation de départ au ${day(p.openedOn)}`;
    return `Au ${day(p.asOf)}, ${p.openedOn ? `départ au ${day(p.openedOn)} + ` : ''}${p.decomptes === 1 ? '1 décompte émis' : `${p.decomptes} décomptes émis`}`;
  });
  /** The margin says its day, its two sides, and the costs that came later. */
  protected readonly marginNote = computed(() => {
    const m = this.board()!.account!.margin;
    if (!m) return 'Après le premier décompte émis';
    return `${m.since ? `Du ${day(m.since)} au` : 'Au'} ${day(m.asOf)} : ${m.percent == null ? '' : `${m.percent} % des travaux · `}coûts ${this.money(m.cost)}`
      + (m.costAfter ? ` · coûts depuis, pas encore décomptés : ${this.money(m.costAfter)}` : '');
  });

  /** T244 (TB13): the rule of three in words, so that nobody reads it as a promise. */
  protected readonly endNote = computed(() => {
    const e = this.board()!.account!.atEnd;
    if (!e) return 'Il faut le montant du marché, des coûts, et entre 10 % et 100 % des travaux décomptés';
    return `Si le reste coûte comme le début : ${this.money(e.works)} de travaux − ${this.money(e.cost)} de coûts. Calculé sur ${e.done} % des travaux`;
  });

  constructor() { this.load(); }

  protected load(): void {
    this.failed.set(null);
    this.api.site(this.id).pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: b => this.board.set(b),
      error: (e: HttpErrorResponse) => { this.board.set(null); this.failed.set(e.status === 404 ? 'Chantier introuvable, ou vous ne le voyez pas.' : 'Impossible de lire le tableau du chantier.'); },
    });
  }

  protected money(v: number | null): string { return moneyText(v) + ' TND'; }

  protected compare(now: number | null, before: number | null): string {
    const b = this.board()!;
    return compareText(now, before, b.beforeFrom, b.beforeTo);
  }
}

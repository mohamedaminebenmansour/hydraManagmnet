import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { OrderLookComponent } from '@app/features/stock/order/order-look.component';
import { DecisionsComponent } from '@app/shared/approval/decisions.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { ListRowComponent } from '@app/shared/ui/list-row.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { homeTiles } from './home-acts';
import { Home, HomeApi, HomeMoney } from './home.api';
import { lineView } from './home-lines';
import { FirstMinuteComponent } from './first-minute.component';
import { HomeMoneyComponent } from './money-card.component';
import { HomeShortcutsComponent } from './shortcuts.component';
import { HomeTicketsComponent } from './tickets-card.component';
import { HomeWatchComponent } from './watch-card.component';
import { HomeWarningsComponent } from './warnings-card.component';
import { HomeYesterdayComponent } from './yesterday-card.component';
import { EveningCardComponent } from '@app/features/place/evening-card.component';
import { ReachedCardComponent } from '@app/features/place/reached-card.component';
import { WeekTodayComponent } from '@app/features/field/week/today-card.component';

/** T69: decided in the line, above the list. */
const DECIDED = ['CASH_MOVEMENT', 'PURCHASE_ORDER'];

/** Lines shown before « Voir tout » (T138): what is read in one look. */
const FIRST = 5;

/**
 * T19 (FRONT-V2.md §4, D155) « À faire aujourd'hui »: what waits for this person, late first, each line one click from the
 * work. One request; the server gives only what the person may see.
 */
@Component({
  selector: 'app-home',
  imports: [ButtonComponent, DecisionsComponent, FirstMinuteComponent, OrderLookComponent, EmptyComponent, ErrorComponent, ListRowComponent, LoadingComponent, PageComponent, HomeMoneyComponent, HomeShortcutsComponent, HomeTicketsComponent,
    HomeWarningsComponent, HomeWatchComponent, HomeYesterdayComponent, EveningCardComponent, ReachedCardComponent, WeekTodayComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="À faire aujourd'hui" [sub]="day">
      @if (home()?.start; as s) {
        <div class="card start"><hydra-list-row icon="start" title="Mise en route" [detail]="s.done + ' sur ' + s.total + ' : ce qui manque pour bien démarrer.'" link="/mise-en-route" /></div>
      }
      @if (first) { @defer (on immediate) { <app-first-minute class="reached" /> } }
      @if (acts.tiles.length) { <app-home-shortcuts [tiles]="acts.tiles" [rest]="acts.rest" /> }
      @if (says) { @defer (on immediate) { <app-reached-card class="reached" /> } }
      <div class="cols">
        <section class="todo" aria-label="À faire" [attr.aria-busy]="loading()">
          @if (error()) {
            <hydra-error text="Impossible de charger ce qui vous attend." (retry)="load()" />
          } @else if (loading()) {
            <div class="card"><hydra-loading /></div>
          } @else {
            @if (decides()) { <app-decisions [size]="5" more="/mes-actions" (waiting)="decisions.set($event?.total ?? null)"><ng-template let-id>@defer { <app-order-look [id]="id" /> } @placeholder { <hydra-loading shape="small" /> }</ng-template></app-decisions> }
            @if (lines().length) {
              <div class="card">
                @for (l of shown(); track l.code) {
                  <hydra-list-row [icon]="l.icon" [title]="l.title" [detail]="l.detail" [late]="l.late" [count]="l.count" [link]="l.link" [params]="l.params" />
                }
              </div>
              @if (hidden() > 0) {
                <hydra-button kind="quiet" icon="more" [label]="'Voir tout (' + lines().length + ')'" (press)="all.set(true)" />
              }
            } @else if (!decisions()) {
              <div class="card" [class.calm]="acts.tiles.length > 0"><hydra-empty icon="ok" [text]="calmText()" /></div>
            }
          }
        </section>
        <div class="side">
          @if (warned) { @defer (on immediate) { <app-home-warnings /> } }
          @if (seesDays) { @defer (on immediate) { <app-week-today /> } }
          @if (seesSites()) { @defer (on immediate) { <app-evening-card /><app-home-yesterday /> } }
          @if (home()?.tickets; as t) { <app-home-tickets [tickets]="t" /> }
          @if (watching()) { @defer (on immediate) { <app-home-watch [alerts]="home()?.alerts ?? []" [others]="home()?.othersWatch ?? 0" /> } }
          @if (home()?.money; as m) { @if (showsMoney(m)) { <app-home-money [money]="m" /> } }
          @if (home()?.sites; as sites) {
            <section class="card" aria-label="Mes chantiers">
              <h2>Mes chantiers</h2>
              @for (s of sites; track s.id) { <hydra-list-row icon="site" [title]="s.name" [link]="'/projects/' + s.id" /> }
              @empty { <p>Aucun chantier ne vous est affecté.</p> }
            </section>
          }
        </div>
      </div>
    </hydra-page>
  `,
  styles: `
    .start { margin-bottom: var(--hy-4); }
    app-home-shortcuts { margin-bottom: var(--hy-5); }
    .reached { margin-bottom: var(--hy-4); }
    .cols { display: grid; grid-template-columns: minmax(0, 1fr) 340px; align-items: start; gap: var(--hy-4); }
    .todo, .side { display: grid; grid-template-columns: minmax(0, 1fr); gap: var(--hy-4); }
    .todo > hydra-button { justify-self: start; }
    .card { border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    h2 { margin: 0; padding: var(--hy-4) var(--hy-4) var(--hy-2); font-size: var(--hy-text-l); }
    p { margin: 0; padding: var(--hy-4); color: var(--hy-ink-2); }
    @media (max-width: 860px) {
      .cols { grid-template-columns: minmax(0, 1fr); }
      /* Phone: the big buttons are already first (DESIGN-RULES §2); nothing to do = no empty card. */
      .side { display: contents; }
      .calm { display: none; }
    }
  `,
})
export class HomeComponent {
  private readonly auth = inject(AuthService);
  private readonly api = inject(HomeApi);
  private readonly destroyRef = inject(DestroyRef);
  private readonly can = (p: string) => this.auth.can(p);

  protected readonly day = new Date().toLocaleDateString('fr-FR', { weekday: 'long', day: 'numeric', month: 'long', year: 'numeric' });
  protected readonly acts = homeTiles(this.can, this.auth.me()?.isOwner ?? false);
  protected readonly home = signal<Home | null>(null);
  /** The card only with something in it: who must count first, or may read no total, sees no empty « Argent » (T34). */
  protected showsMoney(m: HomeMoney): boolean {
    return m.banks != null || m.boxes != null || m.countFirst || !!m.inTransit || m.toPay != null;
  }
  /** T219: the gérant, and who checks the work of their own chantiers. Not the office: it has other work first. */
  protected readonly seesDays = this.auth.can(PERM.SITE_DAY_READ);
  /** T253: who writes on site and reads its days; the gérant has « Ce soir » instead. */
  protected readonly says = this.seesDays && this.auth.can(PERM.FIELD_CREATE) && !this.auth.me()?.isOwner;
  protected readonly seesSites = computed(() => this.seesDays && (!!this.auth.me()?.isOwner || (!!this.home()?.sites && this.auth.can(PERM.FIELD_CHECK))));
  /** T375: who decides on the work of the chantiers; the server says if something real waits. */
  protected readonly first = this.seesDays && this.auth.can(PERM.FIELD_CHECK);
  /** T385: the server says which of the three this person reads. */
  protected readonly warned = this.auth.can(PERM.STOCK_VIEW) || this.auth.can(PERM.MACHINE_READ);
  protected readonly loading = signal(true);
  protected readonly error = signal(false);
  protected readonly all = signal(false);

  /** T69: how many wait in « À décider »; null while unknown: their lines then stay in the list, as before. */
  protected readonly decisions = signal<number | null>(null);
  protected readonly decides = computed(() => (this.home()?.lines ?? []).some(l => DECIDED.includes(l.code)));
  protected readonly lines = computed(() => (this.home()?.lines ?? []).filter(l => this.decisions() === null || !DECIDED.includes(l.code)).map(l => lineView(l, this.can)));
  protected readonly shown = computed(() => (this.all() ? this.lines() : this.lines().slice(0, FIRST)));
  protected readonly hidden = computed(() => this.lines().length - this.shown().length);
  protected readonly watching = computed(() => (this.home()?.alerts?.length ?? 0) + (this.home()?.othersWatch ?? 0) > 0);
  /** Alerts or a refused ticket are waiting: « tout est à jour » would contradict the card beside. */
  protected readonly calmText = computed(() => (this.watching() ? 'Rien à valider. Voyez « À surveiller ».'
    : this.home()?.tickets?.toFix.count ? 'Rien à valider. Un ticket refusé est à corriger.' : 'Rien à faire. Tout est à jour.'));

  constructor() { this.load(); }

  protected load(): void {
    this.loading.set(true);
    this.error.set(false);
    this.api.read().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: h => { this.home.set(h); this.loading.set(false); },
      error: () => { this.home.set(null); this.error.set(true); this.loading.set(false); },
    });
  }
}

import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, OnInit, computed, effect, inject, signal, untracked } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { NavigationEnd, Router, RouterLink, RouterOutlet } from '@angular/router';
import { toSignal } from '@angular/core/rxjs-interop';
import { Subscription, filter, map, tap } from 'rxjs';
import { until } from '@app/shared/hour-words';
import { AuthService } from '@app/core/auth.service';
import { resumePush } from '@app/core/push-start';
import { MODULE_MANIFESTS, MenuEntry } from '@app/core/modules/menu';
import { buildPlaces, groupsOf, locate } from '@app/core/modules/places';
import { simpler } from '@app/core/modules/simple-menu';
import { navAt, navOf, worksOnSite } from '@app/core/modules/site-menu';
import { PERM } from '@app/core/permissions';
import { MyActionsService } from '@app/core/services/my-actions.service';
import { OperationPanelService } from '@app/core/services/operation-panel.service';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { TabGroupsComponent } from '@app/shared/ui/tab-groups.component';
import { Tab, TabsComponent } from '@app/shared/ui/tabs.component';
import { AccountMenuComponent } from './account-menu.component';
import { BottomBarComponent } from './bottom-bar.component';
import { PageFinderComponent } from './page-finder.component';
import { OperationPanelComponent } from '../cash/operation/operation-panel.component';
import { SideNavComponent } from './side-nav.component';
import { backGuard } from '@app/shared/forms/typing';
import { rememberPage, titleOf } from '@app/core/recent-pages';
import { TroublePanelComponent } from '../trial/trouble-panel.component';

/** Menu narrowed on this computer (T67). */
const NARROW = 'hydra.menu.narrow';
function wasNarrow(): boolean {
  try { return localStorage.getItem(NARROW) === '1'; } catch { return false; }
}

/** Frame of every signed-in page: places on the left (at the bottom on a phone), search and account on top, tabs of the place. */
@Component({
  selector: 'app-shell',
  imports: [RouterOutlet, RouterLink, IconComponent, TabGroupsComponent, TabsComponent, AccountMenuComponent, BottomBarComponent,
    ButtonComponent, OperationPanelComponent, PageFinderComponent, SideNavComponent, TroublePanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { '(document:keydown.escape)': 'navOpen.set(false)' },
  templateUrl: './shell.component.html',
  styleUrl: './shell.component.scss',
})
export class ShellComponent implements OnInit {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly myActions = inject(MyActionsService);
  private readonly http = inject(HttpClient);
  private readonly manifests = inject(MODULE_MANIFESTS);

  /** Owner only: red banner when files are on non-persistent storage (GET /api/system/storage). */
  protected readonly storageNotPersistent = signal(false);
  protected readonly taskCount = signal(0);
  protected readonly tasksError = signal(false);
  /** The drawer on a phone; it closes when a page opens. */
  protected readonly navOpen = signal(false);
  /** Chosen by the person on this computer, never by the page or the mouse. */
  protected readonly narrow = signal(wasNarrow());

  /** T201: the band on every page of the support. */
  protected readonly support = computed(() => { const s = this.auth.me()?.support; return s ? { role: s.role, end: until(s.until) } : null; });
  protected readonly name = computed(() => this.auth.me()?.fullName ?? '');
  /** T71: the money form, above any page. */
  protected readonly operation = inject(OperationPanelService);
  protected readonly mayOperate = computed(() => this.auth.can(PERM.CASH_DRAFT));
  /** False for a moment after money was written: the page behind is made again and reads its figures. A page with typing not sent stays. */
  protected readonly page = signal(true);
  protected readonly seesProjects = computed(() => this.auth.can(PERM.PROJECT_READ));

  private readonly all = computed(() => buildPlaces(this.manifests,
    e => this.auth.can(e.perm) && !(e.part && this.auth.me()?.offModules?.includes(e.part)) && (!e.ownerOnly || !!this.auth.me()?.isOwner)
      && (!e.boxHolderOnly || !!this.auth.me()?.holdsCashBox), p => this.auth.can(p)).map(p => (this.auth.me()?.simpleMenu ? simpler(p) : p)));
  private readonly onSite = computed(() => worksOnSite(p => this.auth.can(p)));
  /** T76: the places, or the five pages of who works on site. */
  protected readonly places = computed(() => navOf(this.all().filter(p => p.code !== 'compte'), p => this.auth.can(p)));
  protected readonly accountPages = computed(() => this.all().find(p => p.code === 'compte')?.pages ?? []);
  /** Pages for « Ctrl K »: the menu and what is under the person's name. */
  protected readonly findable = this.all;

  private path = '';
  private reading?: ReturnType<typeof setTimeout>;
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly url = toSignal(this.router.events.pipe(
    filter(e => e instanceof NavigationEnd), tap(e => { this.navOpen.set(false); this.operation.asked.set(null); this.toTop(e.urlAfterRedirects); this.remember(e.urlAfterRedirects); }), map(e => e.urlAfterRedirects)),
    { initialValue: this.router.url });
  private readonly here = computed(() => locate(this.all(), this.url()));
  /** T189 « Un souci ? »: its panel is loaded at the first press. The page is named by its word in the menu, never by a record. */
  protected readonly trouble = signal(false);
  protected readonly pageName = computed(() => {
    const here = this.here();                                                     // « Liste » alone says nothing: the menu goes first
    return here ? [...new Set([here.place.label, here.page.tab.label])].join(', ') : null;
  });
  protected readonly current = computed(() => (this.onSite() ? navAt(this.places(), this.url()) : this.here()?.place.code ?? null));

  /** Tabs only on the pages of the menu: a fiche has its own title and its own way back. */
  protected readonly tabs = computed(() => {
    const here = this.here();
    if (!here?.exact || here.page.tab.ownTabs || here.place.code === 'compte' || here.place.pages.length < 2) return null;
    // These pages are words of the menu itself: the same words again above them would only take room.
    if (this.onSite() && here.place.code === 'chantiers') return null;
    const link = (p: MenuEntry): Tab => ({ label: p.tab.label, link: p.path, params: p.tab.opensOn?.params });
    const groups = groupsOf(here.place);
    const group = groups.find(g => g.label === here.page.tab.group);
    const pages = group?.pages ?? here.place.pages;
    return {
      place: here.place.label, current: here.page.path, main: pages.filter(p => !p.tab.more).map(link), more: pages.filter(p => p.tab.more).map(link),
      group: group?.label ?? '', groups: groups.map(g => ({ ...link(g.pages[0]), label: g.label })),
    };
  });

  private storageChecked = false;
  private counting: Subscription | null = null;

  /** Another page: the number is asked again, because the work may be done since. It starts at its top. A filter, or « back » in the browser, keeps the position. */
  private toTop(url: string): void {
    const path = url.split(/[?#]/)[0];
    if (this.path && path !== this.path) this.loadTaskCount();
    if (this.path && path !== this.path && !url.includes('#') && this.router.getCurrentNavigation()?.trigger !== 'popstate') window.scrollTo(0, 0);
    this.path = path;
  }

  /** T243: a page of the menu by its word, a record by its title, read once the page is written. */
  private remember(url: string): void {
    clearTimeout(this.reading);
    const path = url.split(/[?#]/)[0], user = this.auth.me()?.id;
    if (path === '/' || !user) return;
    const here = locate(this.all(), url);
    if (here?.exact) return rememberPage(user, { label: here.page.tab.label, detail: here.place.label, path });
    this.reading = setTimeout(() => {
      if (this.path === path && !this.host.nativeElement.querySelector('app-closed-page')) rememberPage(user, { label: titleOf(this.host.nativeElement.querySelector('main')), detail: here?.page.tab.label ?? 'Fiche', path });
    }, 1500);
  }

  constructor() {
    this.operation.ready.set(true);
    inject(DestroyRef).onDestroy(() => { clearTimeout(this.reading); this.operation.ready.set(false); this.operation.asked.set(null); });
    effect(() => { if (this.operation.saved()) untracked(() => this.again()); });
    effect(() => { if (this.myActions.changed()) untracked(() => this.loadTaskCount()); });
    const injector = inject(Injector);
    effect(() => void resumePush(injector, this.auth.me()?.id));                  // T184
    // Once the current user is known to be the owner, ask the backend (no banner for others).
    effect(() => {
      if (this.storageChecked || !this.auth.me()?.isOwner) return;
      this.storageChecked = true;
      this.http.get<{ type: string; persistent: boolean }>('/api/system/storage').subscribe({
        next: s => this.storageNotPersistent.set(s?.persistent === false),
        error: () => this.storageNotPersistent.set(false), // unknown: no banner
      });
    });
  }

  private again(): void {
    let here = this.router.routerState.snapshot.root;
    while (here.firstChild) here = here.firstChild;
    this.loadTaskCount();
    if (here.routeConfig?.canDeactivate?.some(g => g !== backGuard)) return;
    this.page.set(false);
    setTimeout(() => this.page.set(true));
  }

  ngOnInit(): void { this.loadTaskCount(); }

  protected loadTaskCount(): void {
    this.tasksError.set(false);
    this.counting?.unsubscribe();
    this.counting = this.myActions.count().subscribe({
      next: n => this.taskCount.set(n),
      error: () => { this.taskCount.set(0); this.tasksError.set(true); },
    });
  }

  protected fold(): void {
    this.narrow.update(n => !n);
    try { localStorage.setItem(NARROW, this.narrow() ? '1' : '0'); } catch { /* private mode: until the page is closed */ }
  }

  protected logout(): void { this.auth.logout(); }
}

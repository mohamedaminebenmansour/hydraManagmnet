import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { otherTeamSay } from '../field/crew/crew-words';
import { addDays, longDay, todayInTunis } from '../field/site-day-words';
import { EveningMapComponent } from './evening-map.component';
import { Evening, EveningSite, PlaceApi } from './place.api';
import { alertLine, closedSay, count, eveningSay, eveningText, newsSay, peopleSay, siteText, waitSay, workSay } from './place-words';

/** T249, T257, T258 « Ce soir » (docs/modules/place/ce-soir.md): the report of the day that nobody writes. What must be seen comes first; a chantier that said nothing is said. */
@Component({
  selector: 'app-evening',
  imports: [ArabicComponent, ButtonComponent, EmptyComponent, ErrorComponent, EveningMapComponent, IconComponent, LoadingComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Ce soir" sub="Tous les chantiers sur une page. Personne ne l'écrit : HYDRA lit ce que la journée a laissé.">
      <hydra-button action kind="main" icon="copy" label="Copier pour WhatsApp" [disabled]="!read()?.sites?.length" why="Rien à copier ce jour-là." (press)="copy()" />
      <div class="day" role="group" aria-label="Jour">
        <hydra-button icon="back" label="Avant" (press)="go(-1)" /><strong aria-live="polite">{{ name() }}</strong><hydra-button icon="open" label="Après" [disabled]="day() >= now" (press)="go(1)" />
        <hydra-button [icon]="map() ? 'todo' : 'map'" [label]="map() ? 'Voir la liste' : 'Voir la carte'" (press)="flip()" />
      </div>
      @if (failed()) { <hydra-error text="Impossible de lire la journée." (retry)="load()" /> }
      @else if (read(); as e) {
        @if (!e.sites.length) { <hydra-empty icon="site" text="Aucun chantier en cours pour vous." /> }
        @else {
          <p class="say"><strong>{{ say() }}.</strong>@if (!e.today) { Les alertes et les attentes ne se lisent que pour aujourd'hui. }</p>
          @if (map()) { <app-evening-map [evening]="e" [background]="e.background ?? false" /> }
          @else { @for (s of e.sites; track s.projectId) {
            <section class="card" [class.silent]="!s.news" [attr.aria-label]="s.name">
              <header><h2><bdi>{{ s.name }}</bdi></h2>
                @if (quiet(s); as q) { <span class="quiet"><hydra-icon name="waiting" /> {{ q }}</span> } @else if (people(s)) { <span class="who"><hydra-icon name="team" /> {{ people(s) }}</span> }</header>
              @if (closed(s); as c) { <p class="closed"><hydra-icon name="ok" /> {{ c }}</p> }
              @if (s.alerts.length) {
                <ul class="alerts">@for (a of alerts(s); track $index) { <li [class.bad]="a.bad"><a [routerLink]="a.link"><hydra-icon [name]="a.icon" /><span><b><bdi>{{ a.title }}</bdi></b>, {{ a.say }}</span></a></li> }
                  @if (s.more) { <li class="more">{{ more(s.more) }}</li> }</ul>
              }
              @if (s.teams?.length) { <ul class="works" aria-label="Sous-traitants">@for (t of s.teams; track t.name) { <li><hydra-icon [name]="t.unseen ? 'waiting' : 'team'" /> <span>{{ team(t) }}</span></li> }</ul> }
              @if (s.works.length || s.deliveries.length) {
                <ul class="works">@for (w of s.works; track $index) { <li><hydra-icon [name]="w.exact ? 'count' : 'read'" /> <span>{{ work(w) }}</span></li> }
                  @for (d of s.deliveries; track $index) { <li><hydra-icon name="delivery" /> <span>Reçu : {{ d }}</span></li> }</ul>
              }
              @if (s.waiting.length) {
                <h3>Qui attend quoi<hydra-ar of="Qui attend quoi" /></h3>
                <ul class="waits">@for (w of s.waiting; track w.id) { <li><a routerLink="/besoins"><b>{{ w.who }}</b> : {{ w.what }}<small>{{ wait(w) }}</small></a></li> }</ul>
              }
              <footer>
                @if (s.photos) { <hydra-button icon="photo" [label]="photos(s.photos)" [link]="'/fiches/' + s.projectId + '/' + e.day" /> }
                @else if (s.news) { <hydra-button icon="document" label="La journée" [link]="'/fiches/' + s.projectId + '/' + e.day" /> }
                @if (s.voices) { <hydra-button icon="voice" [label]="voices(s.voices)" link="/a-ecouter" [params]="{ projectId: s.projectId }" /> }
                <hydra-button kind="quiet" icon="map" label="Avancement" link="/avancement" [params]="{ chantier: s.projectId }" />
                <hydra-button kind="quiet" icon="copy" label="Copier" (press)="copy(s)" />
              </footer>
            </section>
          }
          }
          <p class="note">« Environ » : vu sur une photo ou sur la ligne, jamais un métrage. Les jours de stock se calculent avec les sorties des trois dernières semaines.</p>
        }
      } @else { <hydra-loading /> }
    </hydra-page>
  `,
  styleUrl: './evening.component.scss',
})
export class EveningComponent {
  private readonly api = inject(PlaceApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  protected readonly now = todayInTunis();
  protected readonly day = signal(this.now);
  protected readonly read = signal<Evening | null>(null);
  protected readonly failed = signal(false);
  protected readonly map = signal(false);
  protected readonly name = computed(() => this.day() === this.now ? 'Aujourd\'hui' : longDay(this.day()));
  protected readonly say = computed(() => { const e = this.read(); return e ? eveningSay(e) : ''; });
  protected readonly people = peopleSay;
  protected readonly team = otherTeamSay;
  protected readonly work = workSay;
  protected readonly closed = closedSay;
  protected readonly wait = waitSay;
  protected readonly alerts = (s: EveningSite) => s.alerts.map(alertLine);
  protected readonly quiet = (s: EveningSite) => newsSay(s, this.day());
  protected readonly more = (n: number) => `et ${count(n, 'autre chose', 'autres choses')} à regarder dans les pages du chantier`;
  protected readonly photos = (n: number) => count(n, 'photo', 'photos');
  protected readonly voices = (n: number) => `${count(n, 'message', 'messages')} à écouter`;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const d = p.get('jour') ?? '';
      this.day.set(/^\d{4}-\d{2}-\d{2}$/.test(d) && !Number.isNaN(Date.parse(d)) && d < this.now ? d : this.now);
      const map = p.get('vue') === 'carte', again = !this.read() || this.read()!.day !== this.day();
      this.map.set(map);
      if (again) this.load();
    });
  }

  protected go(n: number): void { const d = addDays(this.day(), n); void this.router.navigate([], { relativeTo: this.route, queryParams: { jour: d >= this.now ? null : d }, queryParamsHandling: 'merge' }); }
  protected flip(): void { void this.router.navigate([], { relativeTo: this.route, queryParams: { vue: this.map() ? null : 'carte' }, queryParamsHandling: 'merge' }); }
  protected load(): void {
    this.failed.set(false);
    this.request?.unsubscribe();
    this.request = this.api.evening(this.day()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: e => this.read.set(e), error: () => this.failed.set(true) });
  }
  /** Nothing leaves HYDRA: the person pastes the text where they want. */
  protected async copy(s?: EveningSite): Promise<void> {
    const e = this.read()!;
    try {
      await navigator.clipboard.writeText(s ? siteText(s, e.day) : eveningText(e));
      this.msgs.add({ severity: 'success', summary: 'Texte copié. Collez-le dans WhatsApp.' });
    } catch { this.msgs.add({ severity: 'error', summary: 'Le navigateur refuse la copie.' }); }
  }
}

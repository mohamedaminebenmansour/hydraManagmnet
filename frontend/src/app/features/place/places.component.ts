import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router } from '@angular/router';
import { Subscription } from 'rxjs';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { Tab, TabsComponent } from '@app/shared/ui/tabs.component';
import { FreeWorksComponent } from './free-works.component';
import { LinesComponent } from './lines.component';
import { PiecesComponent } from './pieces.component';
import { PlaceMapComponent } from './place-map.component';
import { PlaceSettingsComponent } from './place-settings.component';
import { PlaceApi, PlacePage } from './place.api';
import { ProblemsComponent } from './problems.component';
import { RockListComponent } from './rock-list.component';
import { RocksComponent } from './rocks.component';
import { StretchListComponent } from './stretch-list.component';
import { TrenchComponent } from './trench.component';

const VIEWS = [['lignes', 'Lignes'], ['verifier', 'À vérifier'], ['ouvrages', 'Ouvrages'], ['carte', 'Carte'], ['rocher', 'Rocher'], ['tranchee', 'Tranchée'], ['problemes', 'Problèmes']] as const;
type View = (typeof VIEWS)[number][0];

/** T250 to T256 « Avancement » (docs/modules/place/README.md): where the work is, on a line, on a structure, on a map. Seen every day, exact only when a person measures. */
@Component({
  selector: 'app-places',
  imports: [ButtonComponent, EmptyComponent, ErrorComponent, FieldComponent, FreeWorksComponent, LinesComponent, LoadingComponent, PageComponent, PiecesComponent, PlaceMapComponent, PlaceSettingsComponent, ProblemsComponent, RockListComponent, RocksComponent, StretchListComponent, TabsComponent, TrenchComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Avancement" sub="Où en est le travail. On le voit tous les jours ; on mesure quand il faut un papier.">
      <hydra-button action icon="evening" label="Ce soir" link="/ce-soir" />
      @if (failed()) { <hydra-error text="Impossible de lire l'avancement." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (!p.projectId) { <hydra-empty icon="site" text="Aucun chantier en cours pour vous." /> }
        @else {
          @if (p.sites.length > 1) { <hydra-field label="Chantier" for="pl-site"><select #s id="pl-site" class="hy-input" (change)="go(s.value)">@for (x of p.sites; track x.id) { <option [value]="x.id" [selected]="x.id === p.projectId">{{ x.name }}</option> }</select></hydra-field> }
          @else { <p class="site"><strong>{{ p.sites[0]?.name }}</strong></p> }
          <hydra-tabs label="Avancement" [tabs]="tabs()" [current]="view()" />
          @if (p.waiting?.length) { <app-free-works [page]="p" (changed)="load()" /> }
          @if (p.rocks?.length) { <app-rocks [page]="p" (changed)="load()" /> }
          <div class="view">
            @switch (view()) {
              @case ('ouvrages') { <app-pieces [page]="p" (changed)="load()" /> }
              @case ('carte') { <app-place-map [page]="p" (changed)="load()" /> }
              @case ('rocher') { <app-rock-list [page]="p" (changed)="load()" /> }
              @case ('verifier') { @defer (on immediate) { <app-stretch-list [projectId]="p.projectId" /> } @placeholder { <hydra-loading /> } }
              @case ('tranchee') { @defer (on immediate) { <app-trench [page]="p" /> } @placeholder { <hydra-loading /> } }
              @case ('problemes') { <app-problems [page]="p" (changed)="load()" /> }
              @default { <app-lines [page]="p" [asks]="asks()" (changed)="load()" /> }
            }
          </div>
          @if (p.setting.canSwitch) { <app-place-settings [setting]="p.setting" (saved)="load()" /> }
        }
      } @else { <hydra-loading /> }
    </hydra-page>
  `,
  styles: `
    hydra-field { display: block; max-width: 360px; margin-bottom: var(--hy-3); } select { width: 100%; }
    .site { margin: 0 0 var(--hy-2); }
    .view { margin-top: var(--hy-4); }
  `,
})
export class PlacesComponent {
  private readonly api = inject(PlaceApi);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly gone = inject(DestroyRef);
  private request?: Subscription;
  protected readonly page = signal<PlacePage | null>(null);
  protected readonly failed = signal(false);
  protected readonly site = signal('');
  protected readonly asks = signal(false);
  private readonly asked = signal<View | null>(null);
  /** Without a choice: what this chantier has. A reservoir alone does not open on an empty list of lines. */
  protected readonly view = computed<View>(() => this.asked() ?? (this.page()?.structures.length && !this.page()?.lines.length ? 'ouvrages' : 'lignes'));
  protected readonly tabs = computed<Tab[]>(() => VIEWS.map(([key, label]) => ({ key, label, link: '/avancement', params: { ...(this.site() ? { chantier: this.site() } : {}), vue: key } })));

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const v = p.get('vue'), site = p.get('chantier') ?? '';
      this.asks.set(p.get('dire') === '1');
      this.asked.set(VIEWS.find(([key]) => key === v)?.[0] ?? null);
      if (site === this.site() && this.page()) return;                       // another view of the same chantier: nothing to read again
      this.site.set(site);
      this.load();
    });
  }

  protected go(site: string): void { this.page.set(null); void this.router.navigate([], { relativeTo: this.route, queryParams: { chantier: site }, queryParamsHandling: 'merge' }); }
  protected load(): void {
    this.failed.set(false);
    this.request?.unsubscribe();
    this.request = this.api.page(this.site()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: () => this.failed.set(true) });
  }
}

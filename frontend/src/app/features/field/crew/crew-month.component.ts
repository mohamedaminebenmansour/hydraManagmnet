import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { MessageService } from 'primeng/api';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { triggerBrowserDownload } from '@app/core/services/document.service';
import { ChoiceComponent, ChoiceOption } from '@app/shared/forms/choice.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { EmptyComponent } from '@app/shared/ui/empty.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { qty, todayInTunis } from '../site-day-words';
import { monthName, monthPlus } from '../workforce.component';
import { CrewNamesComponent } from './crew-names.component';
import { CrewGridComponent } from './crew-grid.component';
import { CrewPersonsComponent } from './crew-persons.component';
import { CrewWeeksComponent } from './crew-weeks.component';
import { CrewApi, CrewMonth, CrewPersons } from './crew.api';
import { daySay, dayShort, people, phoneDays } from './crew-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T214 « Pointage » (PT-1 to PT-4): who worked, day by day, on one chantier. Read from the sheets of the day; a day without a sheet is in view and opens in one press. */
@Component({
  selector: 'app-crew-month',
  imports: [LoadingComponent, ButtonComponent, CrewGridComponent, ChoiceComponent, CrewNamesComponent, CrewPersonsComponent, CrewWeeksComponent, EmptyComponent, ErrorComponent, FieldComponent, IconComponent, PageComponent, RouterLink],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page title="Pointage" sub="Qui était là, jour par jour. Lu dans les fiches du jour : rien à recopier.">
      <ng-container ngProjectAs="[action]">
        <hydra-button icon="team" label="Nos gens" (press)="names.set(true)" />
        <hydra-button icon="document" label="Imprimer" [disabled]="empty()" why="Personne de pointé ce mois-ci." (press)="print()" />
        <hydra-button icon="export" label="Exporter Excel" [busy]="exporting()" [disabled]="empty()" why="Personne de pointé ce mois-ci." (press)="excel()" />
      </ng-container>
      <div class="view"><hydra-choice label="Voir le mois" [options]="views" [value]="view()" (valueChange)="go({ vue: $event || null, page: null, q: null })" /></div>
      <div class="pick">
        @if (page()?.sites?.length) {
          <hydra-field label="Chantier" for="cm-site"><select #s id="cm-site" class="hy-input" (change)="go({ chantier: s.value })">
            @for (x of page()!.sites; track x.id) { <option [value]="x.id" [selected]="x.id === page()!.projectId">{{ x.name }}</option> }</select></hydra-field>
          <div class="only"><hydra-button icon="filter" [label]="more() ? 'Moins de filtres' : 'Filtrer'" (press)="more.set(!more())" /></div>
          @if (!view()) {
          <hydra-field [class.extra]="!more() && !who()" label="Qui" for="cm-who"><select #w id="cm-who" class="hy-input" (change)="go({ qui: w.value || null })">
            <option value="">Tout le monde</option><option value="OURS" [selected]="who() === 'OURS'">Nos équipes</option><option value="TEAM" [selected]="who() === 'TEAM'">Sous-traitants</option></select></hydra-field> }
          <hydra-field [class.extra]="!more() && !asked()" label="Chercher" for="cm-q"><input #q id="cm-q" class="hy-input" type="search" [placeholder]="view() ? 'Nom, métier…' : 'Métier, sous-traitant…'" [value]="asked()" (change)="go({ q: q.value.trim() || null })" /></hydra-field>
        }
        <div class="month" role="group" aria-label="Mois">
          <hydra-button icon="back" label="Avant" (press)="go({ mois: plus(-1) })" /><strong aria-live="polite">{{ name(month()) }}</strong>
          <hydra-button icon="open" label="Après" [disabled]="month() >= now" (press)="go({ mois: plus(1) })" />
        </div>
      </div>
      @if (failed()) { <hydra-error text="Impossible de lire le pointage." (retry)="load()" /> }
      @else if (page(); as p) {
        @if (!p.sites.length) { <hydra-empty icon="team" text="Aucune fiche du jour. Le pointage se remplit tout seul dès la première fiche." />
          @if (canWrite()) { <div><hydra-button kind="main" icon="add" label="Écrire la première fiche" link="/fiches" /></div> } }
        @else {
          @if (view()) {
            @if (persons(); as x) {
              @if (!x.on) { <hydra-empty icon="team" text="HYDRA compte par métier, sans les noms. Avec les noms, vous voyez les jours de chacun." />
                <div><hydra-button kind="main" icon="team" label="Voir « Nos gens »" (press)="names.set(true)" /></div> }
              @else if (!x.total) { <hydra-empty icon="team" text="Personne ce mois. Les noms viennent des fiches du jour." /> }
              @else { <p class="say"><span><strong>{{ x.total }} personne{{ x.total > 1 ? 's' : '' }}</strong> : {{ num(x.days) }} journée{{ x.days > 1 ? 's' : '' }}, {{ num(x.hours) }} h{{ x.absences ? ', ' + x.absences + ' absence' + (x.absences > 1 ? 's' : '') : '' }}.</span></p>
                <app-crew-persons [page]="x" [days]="p.days" (go)="go({ page: $event ? '' + $event : null })" /> }
            } @else { <hydra-loading shape="small" /> }
          } @else {
          <p class="say"><strong>{{ num(p.personDays) }} journée{{ p.personDays > 1 ? 's' : '' }}</strong> de travail, {{ num(p.hours) }} h.
            @if (p.missing) { <span class="wait"><hydra-icon name="late" /> {{ p.missing }} jour{{ p.missing > 1 ? 's' : '' }} sans fiche.</span> } @else { <span class="ok"><hydra-icon name="ok" /> Aucun jour oublié.</span> }</p>
          @if (p.rows.length) { <app-crew-grid class="wide" [page]="p" (pick)="openDay($event)" /> } @else { <p class="wide none">Personne dans ce que vous cherchez.</p> }
          <ul class="days">
            @for (d of days(); track d.day) {
              <li [class.miss]="d.missing"><a [routerLink]="d.sheets ? ['/fiches', p.projectId, d.day] : ['/fiches']" [queryParams]="d.sheets ? {} : { nouveau: 1, jour: d.day, chantier: p.projectId }">
                <b>{{ short(d.day) }}</b>
                <span>@if (d.sheets) { <strong>{{ people(d.people) }}</strong><small>{{ say(d.day) }}</small> } @else if (d.missing) { <strong>Pas de fiche</strong><small>Touchez pour l'écrire</small> }
                  @else { <strong>Aujourd'hui</strong><small>Pas encore de fiche</small> }</span><hydra-icon name="open" /></a></li>
            }
          </ul>
          }
          <app-crew-weeks [projectId]="p.projectId!" [month]="month()" />
        }
      } @else { <hydra-loading shape="page" /> }
      @if (names()) { <app-crew-names [open]="true" (openChange)="names.set($event)" (changed)="load()" /> }
    </hydra-page>
  `,
  styles: `
    .view { max-width: 420px; margin-bottom: var(--hy-4); }
    .pick { display: flex; flex-wrap: wrap; gap: var(--hy-3) var(--hy-4); align-items: end; margin-bottom: var(--hy-4); }
    .pick hydra-field { flex: 0 1 220px; }
    .pick select, .pick input { width: 100%; }
    .month { display: flex; gap: var(--hy-2); align-items: center; }
    .month strong { min-width: 9em; text-align: center; }
    .say { display: flex; flex-wrap: wrap; gap: var(--hy-1) var(--hy-2); margin: 0 0 var(--hy-3); }
    .wait, .ok { display: inline-flex; align-items: center; gap: var(--hy-1); font-weight: 600; }
    .wait { color: var(--hy-wait); }
    .ok { color: var(--hy-ok); }
    .only { display: none; }
    .days { display: none; margin: 0; padding: 0; list-style: none; border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); overflow: hidden; }
    .days li + li { border-top: 1px solid var(--hy-line); }
    .days a { display: grid; grid-template-columns: 4.2em minmax(0, 1fr) auto; gap: var(--hy-3); align-items: center; min-height: var(--hy-touch); padding: var(--hy-3); color: inherit; text-decoration: none; }
    .days span { display: grid; overflow-wrap: anywhere; }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); }
    .miss { background: var(--hy-wait-soft); }
    .miss strong { color: var(--hy-wait); }
    @media (max-width: 900px) { .wide, .pick .extra { display: none; } .only { display: block; } .days { display: block; } .pick hydra-field { flex: 1 1 100%; } .month { width: 100%; justify-content: space-between; } .month strong { min-width: 0; } }
    @media print { .pick, .view { display: none; } .wide { display: block; } .days { display: none; } }
  `,
})
export class CrewMonthComponent {
  private readonly api = inject(CrewApi);
  private readonly auth = inject(AuthService);
  private readonly route = inject(ActivatedRoute);
  private readonly router = inject(Router);
  private readonly msgs = inject(MessageService);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  protected readonly now = todayInTunis().slice(0, 7);
  protected readonly month = signal(this.now);
  protected readonly site = signal('');
  protected readonly who = signal('');
  protected readonly asked = signal('');
  protected readonly page = signal<CrewMonth | null>(null);
  protected readonly names = signal(false);
  protected readonly views: ChoiceOption[] = [{ value: '', label: 'Par métier', icon: 'work' }, { value: 'personnes', label: 'Par personne', icon: 'person' }];
  /** '' = by trade, « personnes » = by name (T217). */
  protected readonly view = signal('');
  protected readonly persons = signal<CrewPersons | null>(null);
  protected readonly empty = computed(() => this.view() ? !this.persons()?.total : !this.page()?.rows?.length);
  private leaf = '0';
  /** On a phone the filters wait behind one button: the days come first. */
  protected readonly more = signal(false);
  protected readonly failed = signal(false);
  protected readonly exporting = signal(false);
  protected readonly days = computed(() => phoneDays(this.page()?.days ?? []));
  protected readonly canWrite = computed(() => this.auth.can(PERM.FIELD_CREATE));
  protected readonly num = qty;
  protected readonly name = monthName;
  protected readonly short = dayShort;
  protected readonly people = people;

  constructor() {
    this.route.queryParamMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const m = p.get('mois') ?? '';
      this.month.set(/^\d{4}-(0[1-9]|1[0-2])$/.test(m) ? m : this.now);
      this.site.set(p.get('chantier') ?? '');
      this.who.set(p.get('qui') ?? '');
      this.asked.set(p.get('q') ?? '');
      this.view.set(p.get('vue') === 'personnes' ? 'personnes' : '');
      this.leaf = p.get('page') ?? '0';
      this.load();
    });
  }

  protected say(day: string): string { return daySay(this.page()?.rows ?? [], day); }
  protected plus(n: number): string { return monthPlus(this.month(), n); }
  protected go(queryParams: Record<string, string | null>): void { void this.router.navigate([], { relativeTo: this.route, queryParams, queryParamsHandling: 'merge' }); }
  protected openDay(d: { day: string; sheets: number }): void {
    const project = this.page()!.projectId!;
    void (d.sheets ? this.router.navigate(['/fiches', project, d.day]) : this.router.navigate(['/fiches'], { queryParams: { nouveau: 1, jour: d.day, chantier: project } }));
  }
  protected print(): void { window.print(); }

  private params(): Record<string, string> {
    return { month: this.month(), ...(this.site() ? { projectId: this.site() } : {}), ...(this.who() && !this.view() ? { who: this.who() } : {}), ...(this.asked() ? { q: this.asked() } : {}) };
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.failed.set(false);
    const fail = () => { this.page.set(null); this.failed.set(true); };
    const both = this.request = new Subscription();   // a container of its own: the end of one read must not cancel the other
    both.add(this.api.month(this.params()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.page.set(p), error: fail }));
    if (this.view()) both.add(this.api.persons({ ...this.params(), page: this.leaf }).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.persons.set(p), error: fail }));
  }

  protected excel(): void {
    this.exporting.set(true);
    (this.view() ? this.api.exportPersons(this.params()) : this.api.export(this.params())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: blob => { const url = URL.createObjectURL(blob); triggerBrowserDownload(url, `pointage-${this.month()}.xlsx`); setTimeout(() => URL.revokeObjectURL(url), 10_000); this.exporting.set(false); },
      error: () => { this.exporting.set(false); this.msgs.add({ severity: 'error', summary: 'Téléchargement impossible', detail: 'Réessayez dans un instant.' }); },
    });
  }
}

import { crewNames } from './crew/crew-words';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { AuthService } from '@app/core/auth.service';
import { PERM } from '@app/core/permissions';
import { dateText } from '@app/shared/forms/date-text';
import { HistoryComponent } from '@app/shared/history/history.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { ErrorComponent } from '@app/shared/ui/error.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PageComponent } from '@app/shared/ui/page.component';
import { StatusComponent, Tone } from '@app/shared/ui/status.component';
import { NeedApi, NeedPromise } from '@app/features/need/need.api';
import { DayKind, DaySheet, DayStory, DayWork, SiteCondition, SiteDayApi, WHOLE } from './site-day.api';
import { addDays, idleText, lineText, longDay, qty, todayInTunis } from './site-day-words';
import { LoadingComponent } from '@app/shared/ui/loading.component';

/** T59 (FJ10) « La journée d'un chantier »: the sheet, the quantities, the photos, the deliveries and the stops of one day. Read only, no amount. */
@Component({
  selector: 'app-day-page',
  imports: [LoadingComponent, ButtonComponent, ErrorComponent, HistoryComponent, IconComponent, PageComponent, RouterLink, StatusComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-page [title]="story()?.projectName ?? 'Journée du chantier'" [sub]="title()">
      <div action class="acts">
        <hydra-button icon="document" label="Rapport du jour" [link]="'/rapport/' + site() + '/' + day()" />
        @if (mayWrite()) { <hydra-button kind="main" [icon]="mine() ? 'work' : 'add'" [label]="mine() ? 'Changer la fiche' : sheets().length ? 'Écrire une fiche' : 'Écrire la fiche'" link="/fiches" [params]="mine() ? write(sheets()[0]) : write()" /> }
      </div>
      <nav aria-label="Changer de jour">
        <hydra-button [link]="link(-1)" label="Jour d'avant" />
        @if (day() < today) { <hydra-button [link]="link(1)" label="Jour d'après" /> }
        @if (tests) { <hydra-button icon="count" link="/essais-chantier" [params]="{ nouveau: site(), jour: day() }" label="Essai" /> }
        @if (extras) { <hydra-button icon="add" link="/travaux-en-plus" [params]="{ nouveau: site(), jour: day() }" label="Travail en plus" /> }
        <hydra-button kind="quiet" icon="document" [link]="'/rapport/' + site() + '/' + day().slice(0, 7)" label="Rapport du mois" />
        <hydra-button kind="quiet" link="/fiches" [params]="{ projectId: site() }" label="Toutes les fiches" />
      </nav>
      @if (failed()) { <hydra-error text="Impossible de lire cette journée." (retry)="load()" /> }
      @else if (story(); as s) {
        <div class="cards">
          @for (x of s.stops; track x.id) {
            <p class="stop"><hydra-icon name="late" /> Chantier à l'arrêt : {{ x.cause }}@if (x.place) { , {{ x.place }} } (depuis le {{ date(x.from) }})</p>
          }
          @if (promised().length) {
            <section class="wide"><h2>Promis pour ce jour</h2>
              @for (p of promised(); track p.id) { <p class="line"><a routerLink="/besoins" [queryParams]="{ demande: p.id }">{{ p.quantity ? num(p.quantity) + ' × ' : '' }}{{ p.what }}</a>@if (p.words) { <em>{{ p.words }}</em> }</p> }
            </section>
          }
          <section>
            <h2>Travail fait</h2>
            @for (w of s.works; track w.entryId) {
              <p class="line">@if (writes) { <a [routerLink]="['/terrain', w.entryId]">{{ w.article ?? 'Travaux' }}</a> } @else { <span>{{ w.article ?? 'Travaux' }}</span> }<strong>{{ w.quantity == null ? 'photo ou note' : num(w.quantity) + ' ' + (w.uom ?? '') }}</strong>
                <hydra-status [tone]="look(w).tone" [label]="look(w).label" /></p>
            } @empty { <p class="none">Aucune quantité ce jour.</p> }
          </section>
          @for (f of sheets(); track f.day.id) {
            @if (sheets().length > 1 || f.day.teamName) {
              <h2 class="wide team"><hydra-icon name="person" /> {{ teamSay(f.day.teamName) }}
                @if (writes && f.day.canChange) { <hydra-button kind="quiet" icon="work" label="Changer" link="/fiches" [params]="write(f)" /> }</h2>
            }
            <section>
              <h2>Personnes <small>{{ num(f.day.peopleHours) }} h</small></h2>
              @for (l of of(f, 'PEOPLE'); track $index) { <p class="line"><span>{{ l.name }}@if (l.team) { <em>{{ l.team }}, sous-traitant</em> }@if (l.lentTo) { <em>À nous, prêté à {{ l.lentTo }}</em> }@if (l.article) { <em>{{ l.article }}</em> }@if (l.fuel) { <em>Gasoil : {{ num(l.fuel) }} litres</em> }</span><strong>{{ text(l) }}</strong>@if (l.idleReason) { <hydra-status tone="wait" [label]="idle(l.idleReason)" /> }</p> }
              @empty { <p class="none">Personne n'est écrit sur la fiche.</p> }
              @if (f.workers?.length) { <p class="none">{{ crew(f.workers!) }}</p> }
            </section>
            <section>
              <h2>Engins <small>{{ num(f.day.machineHours) }} h</small></h2>
              @for (l of of(f, 'MACHINE'); track $index) { <p class="line"><span>{{ l.name }}@if (l.team) { <em>{{ l.team }}, sous-traitant</em> }@if (l.lentTo) { <em>À nous, prêté à {{ l.lentTo }}</em> }@if (l.article) { <em>{{ l.article }}</em> }@if (l.fuel) { <em>Gasoil : {{ num(l.fuel) }} litres</em> }</span><strong>{{ text(l) }}</strong>@if (l.idleReason) { <hydra-status tone="wait" [label]="idle(l.idleReason)" /> }</p> }
              @empty { <p class="none">Aucun engin ce jour.</p> }
            </section>
            @if (f.fuel?.from) {
              <section><h2>Gasoil</h2>
                <p>{{ f.fuel!.from === 'STORE' ? 'Pris dans notre dépôt.' : 'Pris à une station.' }}@if (f.fuel!.toConfirm) { <em>{{ num(f.fuel!.toConfirm) }} litres attendent le magasinier.</em> }</p>
                @for (t of f.fuel!.tickets; track t; let i = $index) { <a [href]="ticket(t)" target="_blank" rel="noopener">Voir le ticket{{ f.fuel!.tickets.length > 1 ? ' ' + (i + 1) : '' }}</a> }
              </section>
            }
            @if (f.conditions?.length) { <section><h2>Conditions</h2><p>{{ said(f.conditions!) }}</p></section> }
            @if (f.day.note) { <section><h2>Note</h2><p>{{ f.day.note }}</p></section> }
          } @empty { <section><h2>Personnes et engins</h2><p class="none"><hydra-icon name="info" /> Pas de fiche ce jour.</p></section> }
          @if (s.deliveries; as d) {
            <section>
              <h2>Livraisons reçues</h2>
              @for (x of d; track x.id) { <p class="line"><span>{{ x.supplier ?? 'Sans fournisseur' }}@if (x.reference) { · {{ x.reference }} }<em>{{ x.items }}</em></span></p> }
              @empty { <p class="none">Aucune livraison ce jour.</p> }
            </section>
          }
          <section class="wide">
            <h2>Photos</h2>
            <div class="photos">@for (p of s.photos; track p.url) { <a [href]="p.url" target="_blank" rel="noopener"><img [src]="p.url" [alt]="p.title || 'Photo du chantier'" loading="lazy" /><small>{{ p.proof }}</small></a> }</div>
            @if (!s.photos.length) { <p class="none">Aucune photo ce jour.</p> }
          </section>
          @for (f of sheets(); track f.day.id) { <section class="wide noprint"><p class="none">Fiche{{ f.day.teamName ? ' de ' + f.day.teamName : '' }} écrite par {{ f.day.authorName }}.</p><hydra-history kind="SITE_DAY" [id]="f.day.id" [mark]="f" /></section> }
        </div>
      } @else { <hydra-loading shape="page" /> }
    </hydra-page>
  `,
  styles: `
    .acts, nav { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    nav { margin-bottom: var(--hy-4); }
    .cards { display: grid; grid-template-columns: repeat(auto-fit, minmax(min(340px, 100%), 1fr)); gap: var(--hy-3); align-items: start; }
    section { display: grid; gap: var(--hy-2); padding: var(--hy-4); border: 1px solid var(--hy-line); border-radius: var(--hy-r-l); background: var(--hy-surface); }
    .wide, .stop { grid-column: 1 / -1; }
    h2, p { margin: 0; }
    h2 { font-size: var(--hy-text-l); }
    small, em, .none { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-style: normal; font-weight: 500; }
    .team { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); margin-top: var(--hy-2); }
    em { display: block; }
    .line { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-1) var(--hy-3); padding: var(--hy-1) 0; }
    .line > :first-child { flex: 1 1 160px; min-width: 0; overflow-wrap: anywhere; }
    a { color: var(--hy-brand); font-weight: 600; }
    strong { font-variant-numeric: tabular-nums; }
    .stop { display: flex; gap: var(--hy-2); padding: var(--hy-3); border-radius: var(--hy-r); background: var(--hy-bad-soft); color: var(--hy-bad); font-weight: 600; }
    .photos { display: grid; grid-template-columns: repeat(auto-fill, minmax(150px, 1fr)); gap: var(--hy-2); }
    .photos img { width: 100%; height: 130px; object-fit: cover; border-radius: var(--hy-r); display: block; }
    @media print { nav, .acts, .noprint { display: none; } section { break-inside: avoid; } }
  `,
})
export class DayPageComponent {
  private readonly api = inject(SiteDayApi);
  private readonly needs = inject(NeedApi);
  private readonly gone = inject(DestroyRef);
  /** T164: the machines and the people somebody promised for this day; the sheet says what really came. */
  protected readonly promised = signal<NeedPromise[]>([]);
  protected readonly writes = inject(AuthService).can(PERM.FIELD_CREATE);
  protected readonly tests = inject(AuthService).can(PERM.TEST_NOTE);
  protected readonly extras = inject(AuthService).can(PERM.EXTRA_WRITE);
  protected said(list: readonly SiteCondition[]): string { return list.map(c => c.label).join(', ') + '.'; }
  private request: Subscription | null = null;
  protected readonly today = todayInTunis();
  protected readonly site = signal('');
  protected readonly day = signal('');
  protected readonly story = signal<DayStory | null>(null);
  protected readonly failed = signal(false);
  protected readonly title = computed(() => this.day() ? longDay(this.day()) : '');
  /** T162: the sheet of the whole chantier, then one per team. */
  protected readonly sheets = computed(() => this.story()?.sheet ? [this.story()!.sheet!, ...this.story()!.others ?? []] : []);
  /** One sheet, and this person changes it. With teams, each sheet has its own « Changer » and the button above writes the one of this person. */
  protected readonly mine = computed(() => this.sheets().length === 1 && this.sheets()[0].day.canChange);
  protected readonly mayWrite = computed(() => this.writes && !!this.story() && (this.sheets().length !== 1 || !!this.sheets()[0].day.teamName || this.sheets()[0].day.canChange));
  protected readonly date = dateText;
  protected readonly num = qty;
  protected readonly text = lineText;
  protected readonly idle = idleText;

  constructor() {
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(p => {
      const day = p.get('day') ?? '';
      this.site.set(p.get('projectId') ?? '');
      this.day.set(/^\d{4}-\d{2}-\d{2}$/.test(day) ? day : this.today);
      this.load();
    });
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.failed.set(false);
    this.promised.set([]);
    this.request = this.api.story(this.site(), this.day()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => { this.story.set(s); this.readPromised(); },
      error: () => { this.story.set(null); this.failed.set(true); },
    });
  }

  /** Only a help: without an answer the page of the day is complete. */
  private readPromised(): void {
    this.needs.promised(this.site(), this.day()).pipe(takeUntilDestroyed(this.gone)).subscribe({ next: p => this.promised.set(p), error: () => {} });
  }

  protected readonly ticket = (id: string) => this.api.ticket(id);
  protected readonly crew = crewNames;
  /** « Équipe Pose A », never « Équipe Équipe de pose ». */
  protected teamSay(name?: string | null): string { return !name ? 'Tout le chantier' : /^équipe/i.test(name) ? name : 'Équipe ' + name; }
  protected of(sheet: DaySheet, kind: DayKind) { return sheet.lines.filter(l => l.kind === kind); }
  protected write(sheet?: DaySheet) { return { nouveau: '1', chantier: this.site(), jour: this.day(), ...(sheet ? { equipe: sheet.day.teamId ?? WHOLE } : {}) }; }
  protected link(by: number): string { return `/fiches/${this.site()}/${addDays(this.day(), by)}`; }
  protected look(w: DayWork): { tone: Tone; label: string } {
    return w.status === 'ACCEPTED' ? { tone: 'ok', label: 'Accepté' } : w.status === 'REFUSED' ? { tone: 'bad', label: 'Refusé' } : w.status === 'NOTED' ? { tone: 'info', label: 'Noté' } : { tone: 'wait', label: 'À vérifier' };
  }
}

import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription, concat } from 'rxjs';
import { Choice } from '@app/core/models/site-entry.model';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { StretchComponent } from '@app/shared/forms/stretch.component';
import { StretchBody } from '@app/shared/forms/stretch-words';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { CrewPeopleComponent } from './crew/crew-people.component';
import { DraftWorker, draftWorkers, oneLess, workersBody, workersProblem } from './crew/crew-words';
import { DayConditionsComponent } from './day-conditions.component';
import { DayRowsComponent } from './day-rows.component';
import { DayStart, FuelFrom, NewDay, SiteDayApi, WHOLE } from './site-day.api';
import { DraftRow, DraftWork, copiedConditions, linesOf, crewRows, mainArticle, missingRows, notLent, num, qty, rowsOf, rowsProblem, todayInTunis } from './site-day-words';
import { DayFuelComponent } from './day-fuel.component';
import { ArabicComponent } from '@app/shared/ui/arabic.component';
import { LoadingComponent } from '@app/shared/ui/loading.component';

const MAX_FILES = 5;
/** On this phone: the chantier of the last sheet is proposed first. */
const LAST_SITE = 'hydra.fiche.chantier';

/**
 * T59 « Fiche du jour » (docs/modules/field/feuille-du-jour.md): one minute on a phone. The article of the day once, then who worked, which machines, what was done.
 * « Reprendre » copies the people and the machines of the last sheet, never a quantity. Without network the sheet stays on the phone.
 * T162 (equipe.md): who leads a team finds its people already written; the photos come first, what is rare is closed.
 */
@Component({
  selector: 'app-day-form',
  imports: [LoadingComponent, ArabicComponent, ButtonComponent, CrewPeopleComponent, DateInputComponent, DayConditionsComponent, DayFuelComponent, DayRowsComponent, FieldComponent, IconComponent, PanelComponent, PhotosComponent, StretchComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Fiche du jour" [(open)]="open" [dirty]="dirty() && !said()">
      @if (said(); as lines) {
        <div class="form">
          <p class="good"><hydra-icon name="ok" /> Fiche enregistrée.</p>
          @for (l of lines; track $index) { <p>{{ l }}</p> }
          <div><hydra-button icon="site" label="Voir la journée du chantier" [link]="'/fiches/' + site() + '/' + day()" /></div>
        </div>
      } @else {
        <div class="form" (input)="dirty.set(true)">
          @if (short()) {
            <p class="where"><hydra-icon name="site" /> <span><strong>{{ siteName() }}</strong>, aujourd'hui</span> <button type="button" class="again" (click)="places.set(true)">Changer</button></p>
          } @else {
          <div class="two">
            <hydra-field label="Chantier" for="day-site">
              <select id="day-site" class="hy-input" [disabled]="!!version()" (change)="pickSite($any($event.target).value)">
                @if (!site()) { <option value="">Choisir…</option> }
                @for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === site()">{{ s.label }}</option> }
              </select>
            </hydra-field>
            <hydra-field label="Jour" for="day-day"><hydra-date-input inputId="day-day" [value]="day()" [disabled]="!!version()" (valueChange)="pickDay($event)" /></hydra-field>
          </div>
          }
          @if (start(); as s) {
            @if (s.crews?.length && (s.crews!.length > 1 || !s.crew || places())) {
              <hydra-field label="Équipe" for="day-crew">
                <select id="day-crew" class="hy-input" (change)="pickCrew($any($event.target).value)">
                  @for (c of s.crews; track c.id) { <option [value]="c.id" [selected]="c.id === s.crew?.id">{{ c.name }}</option> }
                  <option [value]="whole" [selected]="!s.crew">Tout le chantier</option>
                </select>
              </hydra-field>
            } @else if (s.crew) { <p class="where"><hydra-icon name="person" /> <span>Équipe <strong>{{ s.crew.name }}</strong></span></p> }
            @if (s.written?.length) { <p class="hint"><hydra-icon name="info" /> Déjà écrit ce jour : {{ s.written!.join(', ') }}. Ne comptez pas ces personnes une deuxième fois.</p> }
            @if (locked()) {
              <p class="wait"><hydra-icon name="info" /> {{ s.today!.day.authorName }} a déjà écrit la fiche de ce jour. Seule cette personne, ou qui vérifie les saisies, peut la changer.</p>
              <div><hydra-button icon="read" label="Voir la journée" [link]="'/fiches/' + site() + '/' + day()" /></div>
            } @else {
              <hydra-photos label="Photos" hint="facultatives : le travail, le compteur d'un engin" [max]="max" [(files)]="files" />
              @if (last(); as l) {
                <div><hydra-button icon="redo" [label]="'Reprendre l\\'équipe du ' + date(s.before!.day.day)" (press)="copy()" /></div>
              }
              @if (s.articles.length) {
                <hydra-field label="Article du jour" for="day-article" [optional]="true" help="Le travail principal. Une ligne peut avoir un autre article.">
                  <select id="day-article" class="hy-input" (change)="main.set($any($event.target).value); dirty.set(true)">
                    <option value="">Tout le chantier</option>
                    @for (a of s.articles; track a.key) { <option [value]="a.key" [selected]="a.key === main()">{{ a.label }}</option> }
                  </select>
                </hydra-field>
              }
              @if (s.names?.on) { <app-crew-people [trades]="names('PEOPLE')" [(workers)]="workers" (workersChange)="dirty.set(true)" (added)="named($event)" /> }
              <app-day-rows id="day-people" [named]="!!s.names?.on" [names]="names('PEOPLE')" [articles]="s.articles" [teams]="s.teams ?? []" [main]="main()" [(rows)]="people" />
              <app-day-rows id="day-machines" [machine]="true" [names]="names('MACHINE')" [articles]="s.articles" [teams]="s.teams ?? []" [main]="main()" [(rows)]="machines" (rowsChange)="dirty.set(true)" />
              @if (burns()) { <app-day-fuel [left]="ticketsLeft()" [(from)]="fuelFrom" [(files)]="tickets" (fromChange)="dirty.set(true)" (filesChange)="dirty.set(true)" /> }
              @if (s.articles.length) {
                <section>
                  <h3>Quantité faite<hydra-ar [of]="'Quantité faite'" /></h3>
                  @for (w of s.today?.works ?? []; track w.entryId) {
                    <p class="hint">Déjà envoyé : {{ w.article ?? 'Hors bordereau' }}, {{ num(w.quantity) }} {{ w.uom }}</p>
                  }
                  @for (w of works(); track w.id; let i = $index) {
                    <div class="work">
                      <select class="hy-input" aria-label="Article fait" (change)="patchWork(i, { article: $any($event.target).value })">
                        <option value="" [selected]="!articleOf(w)">Choisir l'article…</option>
                        @for (a of s.articles; track a.key) { <option [value]="a.key" [selected]="a.key === articleOf(w)">{{ a.label }}</option> }
                      </select>
                      <label><input class="hy-input" inputmode="decimal" aria-label="Quantité faite" placeholder="0" [value]="w.quantity" (input)="patchWork(i, { quantity: $any($event.target).value })" />
                        {{ unit(articleOf(w)) }}</label>
                      @if (progress(articleOf(w)); as p) { <small>{{ p }}</small> }
                      @if (s.lines?.length && w.quantity.trim() && articleOf(w)) { <hydra-stretch class="whole" [inputId]="'day-where-' + i" [lines]="s.lines!" (said)="where(i, $event)" /> }
                    </div>
                  }
                  <div><hydra-button kind="quiet" icon="add" label="Un autre article fait" (press)="addWork('')" /></div>
                </section>
              }
              @if (s.conditions?.length) { <app-day-conditions [offered]="s.conditions!" [(chosen)]="conditions" (chosenChange)="dirty.set(true)" /> }
              <hydra-field label="Note" for="day-note" [optional]="true">
                <textarea #n id="day-note" class="hy-input" rows="2" maxlength="1000" [value]="note()" (input)="note.set(n.value)"></textarea>
              </hydra-field>
            }
          } @else if (failed()) {
            <p class="bad" role="alert"><hydra-icon name="late" /> Impossible de lire ce chantier. <button type="button" class="again" (click)="load()">Réessayer</button></p>
          } @else if (site() && day()) { <hydra-loading shape="small" /> }
          @if (problem()) { <p class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
        </div>
      }
      @if (said()) { <hydra-button foot kind="main" label="Fermer" (press)="open.set(false)" /> }
      @else if (start() && !locked()) { <hydra-button foot kind="main" icon="ok" label="Enregistrer la fiche" [busy]="busy()" (press)="save()" /> }
    </hydra-panel>
  `,
  styles: `
    .form { display: grid; gap: var(--hy-4); }
    .two { display: grid; grid-template-columns: 1fr 160px; gap: var(--hy-3); align-items: start; }
    section { display: grid; gap: var(--hy-2); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    select { min-width: 0; width: 100%; text-overflow: ellipsis; }
    .work { display: grid; grid-template-columns: minmax(0, 1fr) 150px; gap: var(--hy-1) var(--hy-2); }
    .work label { display: flex; align-items: center; gap: var(--hy-1); }
    .work label input { text-align: end; }
    .work small, .work .whole { grid-column: 1 / -1; }
    .where { display: flex; flex-wrap: wrap; align-items: center; gap: var(--hy-2); }
    .where span { min-width: 0; overflow-wrap: anywhere; }
    .where .again { min-height: var(--hy-touch); }
    .good, .wait, .bad { display: flex; gap: var(--hy-2); align-items: flex-start; font-weight: 600; }
    .good { color: var(--hy-ok); font-size: var(--hy-text-l); }
    .wait { color: var(--hy-wait); }
    .bad { color: var(--hy-bad); }
    .again { border: 0; background: none; color: var(--hy-brand); font: inherit; text-decoration: underline; cursor: pointer; }
    @media (max-width: 420px) { .two { grid-template-columns: 1fr; } }
  `,
})
export class DayFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(SiteDayApi);
  private readonly gone = inject(DestroyRef);
  private request: Subscription | null = null;
  private sheetId = '';

  protected readonly max = MAX_FILES;
  protected readonly open = signal(false);
  protected readonly sites = signal<readonly Choice[]>([]);
  protected readonly site = signal('');
  protected readonly day = signal('');
  protected readonly start = signal<DayStart | null>(null);
  protected readonly failed = signal(false);
  protected readonly main = signal('');
  protected readonly people = signal<DraftRow[]>([]);
  protected readonly machines = signal<DraftRow[]>([]);
  /** T216: our people by name, when the company keeps names. */
  protected readonly workers = signal<DraftWorker[]>([]);
  protected readonly works = signal<DraftWork[]>([]);
  protected readonly conditions = signal<readonly string[]>([]);
  protected readonly note = signal('');
  protected readonly files = signal<File[]>([]);
  /** T444: one question for all the litres of the sheet. */
  protected readonly fuelFrom = signal<FuelFrom | ''>('');
  protected readonly tickets = signal<File[]>([]);
  protected readonly burns = computed(() => this.machines().some(r => !!r.name.trim() && !!r.fuel?.trim()));
  protected readonly ticketsLeft = computed(() => 3 - (this.start()?.today?.fuel?.tickets.length ?? 0));
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly said = signal<string[] | null>(null);
  /** The sheet of this day exists and this person changes it. */
  protected readonly version = computed(() => this.start()?.today && !this.locked() ? String(this.start()!.today!.day.version) : '');
  protected readonly locked = computed(() => this.start()?.today?.day.canChange === false);
  protected readonly whole = WHOLE;
  /** The team asked for, '' = the one the server proposes. */
  private readonly crew = signal('');
  /** The person asked to change the chantier, the day or the team. */
  protected readonly places = signal(false);
  protected readonly siteName = computed(() => this.sites().find(s => s.id === this.site())?.label ?? '');
  /** One chantier and today: nothing to choose, one sentence says it. */
  protected readonly short = computed(() => !this.places() && this.sites().length === 1 && !!this.site() && this.day() === todayInTunis());
  protected readonly date = dateText;
  protected readonly num = qty;

  show(sites: readonly Choice[], site = '', day = todayInTunis(), crew = ''): void {
    this.crew.set(crew);
    this.places.set(false);
    this.sites.set(sites);
    const last = localStorage.getItem(LAST_SITE);
    this.site.set(site || (sites.length === 1 ? sites[0].id : sites.some(s => s.id === last) ? last! : ''));
    this.day.set(day);
    this.files.set([]);
    this.tickets.set([]);
    this.said.set(null);
    this.problem.set('');
    this.open.set(true);
    this.load();
  }

  protected pickSite(id: string): void { this.site.set(id); this.crew.set(''); this.load(); }
  protected pickCrew(id: string): void { this.crew.set(id); this.load(); }
  protected pickDay(day: string): void { this.day.set(day); this.load(); }

  protected load(): void {
    this.request?.unsubscribe();
    this.start.set(null);
    this.failed.set(false);
    if (!this.site() || !this.day()) return;
    this.request = this.api.start(this.site(), this.day(), this.crew()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => this.fill(s),
      error: () => this.failed.set(true),
    });
  }

  private fill(s: DayStart): void {
    const offered = new Set(s.articles.map(a => a.key)), teams = new Set((s.teams ?? []).map(t => t.id));
    this.sheetId = s.today?.day.id ?? crypto.randomUUID();
    this.main.set(mainArticle(s.today ?? s.before, offered));
    this.workers.set(s.names?.on ? draftWorkers(s.today?.workers ?? s.names.people) : []);
    this.people.set(s.today ? rowsOf(s.today, 'PEOPLE', this.main(), offered, teams) : s.crew ? this.workers().reduce((rows, w) => oneLess(rows, w.trade), crewRows(s.crew)) : []);
    this.machines.set(s.today ? rowsOf(s.today, 'MACHINE', this.main(), offered, teams) : s.crew && s.before ? this.lastMachines(s, offered, teams) : []);
    this.conditions.set((s.today?.conditions ?? []).map(c => c.id));
    this.note.set(s.today?.day.note ?? '');
    this.fuelFrom.set(s.today?.fuel?.from ?? s.fuelFrom ?? '');
    this.copied.set(false);
    this.works.set([]);
    if (!s.today?.works.length) this.addWork('');
    this.start.set(s);
    this.dirty.set(false);
  }

  /** Taken once: a line removed after it does not come back. */
  private readonly copied = signal(false);
  /** What the last sheet still has to give: the trades without a name, the people of the subcontractors, the machines. Null: nothing, or a sheet already written. */
  protected readonly last = computed(() => {
    const s = this.start();
    if (!s?.before || s.today || this.copied()) return null;
    const offered = new Set(s.articles.map(a => a.key)), teams = new Set((s.teams ?? []).map(t => t.id));
    // T364: our own people are already there by their name (rowsOf leaves their lines out).
    const people = missingRows(this.people(), notLent(rowsOf(s.before, 'PEOPLE', this.main(), offered, teams)), !!s.crew);
    const machines = missingRows(this.machines(), this.lastMachines(s, offered, teams));
    return people.length || machines.length ? { people, machines } : null;
  });

  /** FJ3: people and machines of the last sheet, added to what is already there. The person changes only what is different today. */
  protected copy(): void {
    const s = this.start()!, last = this.last();
    if (!last) return;
    this.copied.set(true);
    this.people.update(rows => [...rows, ...last.people]);
    this.machines.update(rows => [...rows, ...last.machines]);
    if (!this.conditions().length) this.conditions.set(copiedConditions(s.before!, new Set((s.conditions ?? []).map(c => c.id))));
    this.dirty.set(true);
  }

  protected named(trade: string): void { this.people.update(rows => oneLess(rows, trade)); }

  /** The machines of the last sheet, without its breakdowns nor its fuel. */
  private lastMachines(s: DayStart, offered: ReadonlySet<string>, teams: ReadonlySet<string>): DraftRow[] {
    return notLent(rowsOf(s.before!, 'MACHINE', this.main(), offered, teams)).map(r => ({ ...r, idle: '', fuel: '', hours: num(r.hours) === 0 ? '8' : r.hours }));
  }

  protected names(kind: 'PEOPLE' | 'MACHINE'): string[] { return (this.start()?.resources ?? []).filter(r => r.kind === kind).map(r => r.name).concat(kind === 'PEOPLE' ? this.start()?.trades ?? [] : []); }
  /** Until another one is chosen, the quantity is the one of the article of the day. */
  protected articleOf(w: DraftWork): string { return w.article || (w === this.works()[0] ? this.main() : ''); }
  protected unit(key: string): string { return this.start()?.articles.find(a => a.key === key)?.unit ?? ''; }
  protected progress(key: string): string {
    const a = this.start()?.articles.find(x => x.key === key);
    return a ? `Déjà accepté : ${qty(a.done)}${a.market == null ? '' : ` sur ${qty(a.market)}`} ${a.unit ?? ''}` : '';
  }
  protected addWork(article: string): void { this.works.update(w => [...w, { id: crypto.randomUUID(), article, quantity: '', where: null }]); }
  protected patchWork(i: number, change: Partial<DraftWork>): void { this.works.update(all => all.map((w, x) => x === i ? { ...w, ...change } : w)); this.dirty.set(true); }

  protected where(i: number, where: StretchBody | null | undefined): void { this.works.update(all => all.map((w, x) => x === i ? { ...w, where } : w)); }

  /** What to send, or the sentence that says what is missing. */
  private body(): NewDay | string {
    const wrong = workersProblem(this.workers()) || rowsProblem(this.people(), false) || rowsProblem(this.machines(), true);
    if (wrong) return wrong;
    if (this.burns() && !this.fuelFrom()) return 'Dites d\'où vient le gasoil : de notre dépôt, ou d\'une station.';
    const done = this.works().filter(w => w.quantity.trim());
    for (const w of done) {
      const q = num(w.quantity);
      if (q == null || Number.isNaN(q) || q <= 0) return 'Une quantité faite n\'est pas un nombre.';
      if (!this.articleOf(w)) return 'Choisissez l\'article de la quantité faite.';
      if (w.where === undefined) return 'Dites où est la quantité faite : la fin doit être plus loin que le début.';
    }
    const lines = [...linesOf(this.people(), 'PEOPLE', this.main()), ...linesOf(this.machines(), 'MACHINE', this.main())];
    if (!lines.length && !this.workers().length && !done.length && !this.note().trim() && !this.files().length) return 'Ajoutez au moins une équipe, un engin, une quantité, une photo ou une note.';
    const today = this.start()?.today, crew = this.start()?.crew;
    return { teamId: crew?.id ?? null, whole: !crew, id: this.sheetId, projectId: this.site(), day: this.day(), note: this.note().trim() || null, version: today ? today.day.version : null, lines, conditions: [...this.conditions()], ...(this.burns() ? { fuelFrom: this.fuelFrom() as FuelFrom } : {}),
      ...(this.start()?.names?.on ? { workers: workersBody(this.workers(), this.main()) } : {}),
      works: done.map(w => ({ id: w.id, articleId: this.articleOf(w), quantity: num(w.quantity)!, uom: this.unit(this.articleOf(w)) || null, ...(w.where ? { stretch: w.where } : {}) })) };
  }

  protected save(): void {
    const body = this.body();
    if (typeof body === 'string') { this.problem.set(body); return; }
    this.problem.set('');
    this.busy.set(true);
    this.api.save(body, this.files()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => { localStorage.setItem(LAST_SITE, body.projectId); this.sendTickets(r.sheet?.day?.id ?? body.id, r.said, body.fuelFrom === 'STATION' ? this.tickets() : []); },
      error: (e: unknown) => {
        this.busy.set(false);
        if (e instanceof HttpErrorResponse && e.status === 0) {
          this.api.keep({ projectName: this.sites().find(s => s.id === body.projectId)?.label ?? '', sheet: body });
          this.problem.set('Pas de réseau. La fiche est gardée sur ce téléphone : envoyez-la quand le réseau revient.' + (this.files().length || this.tickets().length ? ' Les photos ne sont pas gardées : laissez cette page ouverte, ou reprenez-les.' : ''));
        } else this.problem.set(serverMessage(e, 'La fiche n\'est pas enregistrée. Réessayez.'));
      },
    });
  }

  /** The sheet is written: a ticket that does not pass never makes it fail. */
  private sendTickets(sheet: string, said: string[], files: readonly File[]): void {
    const end = (more: string[]) => { this.busy.set(false); this.dirty.set(false); this.said.set([...said, ...more]); this.saved.emit(); };
    if (!files.length) { end([]); return; }
    concat(...files.map(f => this.api.addTicket(sheet, f))).pipe(takeUntilDestroyed(this.gone)).subscribe({
      complete: () => end(['Ticket de la station joint.']),
      error: (e: unknown) => end(['Le ticket n\'est pas joint : ' + serverMessage(e, 'rouvrez la fiche et recommencez.')]),
    });
  }
}

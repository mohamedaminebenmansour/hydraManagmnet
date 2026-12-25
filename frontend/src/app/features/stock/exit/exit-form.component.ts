import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, afterNextRender, computed, inject, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { Subscription, catchError, of, switchMap } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { PhotosComponent } from '@app/shared/forms/photos.component';
import { PickComponent, PickOption } from '@app/shared/forms/pick.component';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { num, qty, todayInTunis } from '@app/features/field/site-day-words';
import { ExitChoice, ExitKind, ExitPlace, ExitSaid, ExitStart, NewExit, StockExitApi } from './stock-exit.api';

const MAX_FILES = 5, LAST_PLACE = 'hydra.sortie.depot';
interface Line { itemId: string; quantity: string }

/** T117 (SX1 to SX6) « Sortie de matériel »: what leaves the store, for which article, who took it; for a loss the cause and a photo. The server checks the stock. */
@Component({
  selector: 'app-exit-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent, PhotosComponent, PickComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel title="Sortie de matériel" [(open)]="open" [dirty]="dirty()">
      <div class="form" (input)="dirty.set(true)">
        <div class="kinds" role="group" aria-label="Type de sortie">
          <button type="button" [attr.aria-pressed]="kind() === 'WORK'" (click)="kind.set('WORK')"><hydra-icon name="work" /> Pour le travail</button>
          <button type="button" [attr.aria-pressed]="kind() === 'LOSS'" (click)="kind.set('LOSS')"><hydra-icon name="problem" /> Perte ou casse</button>
        </div>
        <div class="two">
          <hydra-field label="Dépôt" for="exit-place">
            <select id="exit-place" class="hy-input" (change)="pickPlace($any($event.target).value)">
              @if (!place()) { <option value="">Choisir…</option> }
              @for (p of places(); track p.id) { <option [value]="p.id" [selected]="p.id === place()">{{ p.label }}</option> }
            </select>
          </hydra-field>
          <hydra-field label="Jour" for="exit-day"><hydra-date-input inputId="exit-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
        </div>
        @if (central()) {
          <hydra-field [label]="kind() === 'LOSS' ? 'Quel chantier porte la perte' : 'Pour quel chantier'" for="exit-site">
            <select id="exit-site" class="hy-input" (change)="site.set($any($event.target).value); load()">
              @if (!site()) { <option value="">Choisir…</option> }
              @for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === site()">{{ s.label }}</option> }
            </select>
          </hydra-field>
        }
        @if (start(); as s) {
          @if (!s.items.length) { <p class="hint">Ce dépôt est vide. Le matériel y entre avec une réception ou un transfert.</p> }
          @else {
            <section>
              <h3>Matériel</h3>
              @for (l of lines(); track $index; let i = $index) {
                <div class="line">
                  <hydra-pick [inputId]="'exit-item-' + i" [options]="options()" [chosen]="item(l.itemId)?.name ?? ''" placeholder="Chercher un matériel" (picked)="patch(i, { itemId: $event?.id ?? '' })" />
                  <label><input class="hy-input" inputmode="decimal" placeholder="0" [attr.aria-label]="'Quantité, ' + (item(l.itemId)?.name ?? 'matériel ' + (i + 1))" [value]="l.quantity"
                                (input)="patch(i, { quantity: $any($event.target).value })" /> {{ item(l.itemId)?.unit }}</label>
                  @if (lines().length > 1) { <hydra-button kind="quiet" icon="close" label="Retirer" (press)="drop(i)" /> }
                  @if (item(l.itemId); as it) { <small [class.bad]="tooMuch(l)">En stock ici : {{ num(it.inStock) }} {{ it.unit }}</small> }
                </div>
              }
              <div><hydra-button kind="quiet" icon="add" label="Un autre matériel" (press)="add()" /></div>
            </section>
            <hydra-field label="Article du bordereau" for="exit-article" [optional]="kind() === 'LOSS'" [help]="kind() === 'WORK' ? 'Le travail où ce matériel va. Il sera compté sur la page de l\\'article.' : ''">
              <select id="exit-article" class="hy-input" (change)="article.set($any($event.target).value); dirty.set(true)">
                <option value="" [selected]="!article()">Choisir…</option>
                <option value="ALL" [selected]="article() === 'ALL'">Tout le chantier</option>
                @for (a of s.articles; track a.id) { <option [value]="a.id" [selected]="article() === a.id">{{ a.label }}</option> }
              </select>
            </hydra-field>
            @if (kind() === 'WORK') {
              @if (s.teams.length) {
                <hydra-field label="Remis à" for="exit-team" [help]="team() && !said().length ? 'La sortie attend sur le compte du sous-traitant : son chef de projet décide s\\'il la déduit.' : ''">
                  <select id="exit-team" class="hy-input" (change)="team.set($any($event.target).value); dirty.set(true)">
                    <option value="">Notre équipe</option>
                    @for (t of s.teams; track t.id) { <option [value]="t.id" [selected]="team() === t.id">{{ t.label }}</option> }
                  </select>
                </hydra-field>
                @for (s of said(); track s.itemId) { <p class="said" [class.look]="s.who === 'HE' || s.who === 'ASK'"><hydra-icon [name]="s.who === 'HE' || s.who === 'ASK' ? 'late' : 'ok'" /> {{ s.text }}</p> }
              }
              @if (stays(); as s) { <p class="said"><hydra-icon name="info" /> {{ s }} : reste à son nom jusqu'à ce qu'il le pose ou le rende. Voir « Chez qui ? ».</p> }
              @if (!team()) {
                <hydra-field label="Pris par" for="exit-who">
                  <input #w id="exit-who" class="hy-input" maxlength="80" list="exit-whos" autocomplete="off" placeholder="Nom de la personne" [value]="receiver()" (input)="receiver.set(w.value)" />
                  <datalist id="exit-whos">@for (r of s.receivers; track r) { <option [value]="r"></option> }</datalist>
                </hydra-field>
              }
            } @else {
              <hydra-field label="Cause" for="exit-cause">
                <select id="exit-cause" class="hy-input" (change)="cause.set($any($event.target).value); dirty.set(true)">
                  <option value="" [selected]="!cause()">Choisir…</option>
                  @for (c of s.causes; track c.id) { <option [value]="c.id" [selected]="cause() === c.id">{{ c.label }}</option> }
                </select>
              </hydra-field>
            }
            <hydra-photos label="Photo" [hint]="kind() === 'LOSS' ? 'obligatoire. Pour un vol : le lieu, ou la déclaration' : 'facultative'" [max]="maxFiles" [pdf]="true" [(files)]="files" />
            <hydra-field label="Note" for="exit-note" [optional]="true"><input #n id="exit-note" class="hy-input" maxlength="500" [value]="note()" (input)="note.set(n.value)" /></hydra-field>
          }
        } @else if (failed()) { <p class="bad" role="alert"><hydra-icon name="late" /> Impossible de lire ce dépôt. <hydra-button kind="quiet" icon="redo" label="Réessayer" (press)="load()" /></p> }
        @if (problem()) { <p #alert class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
      </div>
      @if (start()?.items?.length) { <hydra-button foot kind="main" icon="ok" [label]="kind() === 'LOSS' ? 'Déclarer la perte' : 'Enregistrer la sortie'" [busy]="busy()" (press)="save()" /> }
    </hydra-panel>
  `,
  styles: `
    .form, section { display: grid; gap: var(--hy-3); }
    .form { gap: var(--hy-4); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    small, .hint { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    select { width: 100%; min-width: 0; text-overflow: ellipsis; }
    .two { display: grid; grid-template-columns: minmax(0, 1fr) 160px; gap: var(--hy-3); align-items: start; }
    .kinds { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-2); }
    .kinds button { display: inline-flex; align-items: center; justify-content: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line);
      border-radius: var(--hy-r); background: var(--hy-surface); color: var(--hy-ink); font: inherit; font-weight: 600; cursor: pointer; }
    .kinds button[aria-pressed='true'] { border-color: var(--hy-brand); background: var(--hy-brand-soft); color: var(--hy-brand); }
    .kinds button:focus-visible { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .line { display: grid; grid-template-columns: minmax(0, 1fr) 140px auto; gap: var(--hy-1) var(--hy-2); align-items: center; }
    .line label { display: flex; align-items: center; gap: var(--hy-1); }
    .line label input { min-width: 0; text-align: end; }
    .line small { grid-column: 1 / -1; }
    .bad { color: var(--hy-bad); font-weight: 600; }
    p.bad { display: flex; gap: var(--hy-2); align-items: flex-start; }
    .said { display: flex; gap: var(--hy-2); align-items: flex-start; font-size: var(--hy-text-s); color: var(--hy-ink-2); }
    .said.look { color: var(--hy-wait); font-weight: 600; }
    @media (max-width: 420px) { .two { grid-template-columns: 1fr; } .line { grid-template-columns: minmax(0, 1fr) 120px; } }
  `,
})
export class ExitFormComponent {
  readonly saved = output<void>();
  private readonly api = inject(StockExitApi);
  private readonly gone = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly alert = viewChild<ElementRef<HTMLElement>>('alert');
  private request: Subscription | null = null;
  private id = '';

  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly kind = signal<ExitKind>('WORK');
  protected readonly places = signal<ExitPlace[]>([]);
  protected readonly sites = signal<ExitChoice[]>([]);
  protected readonly place = signal('');
  protected readonly site = signal('');
  protected readonly day = signal('');
  protected readonly start = signal<ExitStart | null>(null);
  protected readonly failed = signal(false);
  protected readonly lines = signal<Line[]>([]);
  protected readonly article = signal('');
  protected readonly team = signal('');
  protected readonly receiver = signal('');
  protected readonly cause = signal('');
  protected readonly note = signal('');
  protected readonly files = signal<File[]>([]);
  /** T165: what his contract says of the articles written above, before they leave the store. */
  protected readonly said = signal<ExitSaid[]>([]);
  protected readonly maxFiles = MAX_FILES;
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly num = qty;
  protected readonly central = computed(() => this.places().some(p => p.id === this.place() && !p.projectId));
  protected readonly options = computed<PickOption[]>(() => (this.start()?.items ?? []).map(i => ({ id: i.id, label: i.name, detail: `${qty(i.inStock)} ${i.unit}` })));

  /** T144 (EM1): the followed material given to a subcontractor. */
  protected readonly stays = computed(() => this.team() ? this.lines().map(l => this.start()?.items.find(i => i.id === l.itemId)).filter(i => i?.followed).map(i => i!.name).join(', ') : '');

  constructor() {
    const asked = computed(() => {
      const place = this.places().find(p => p.id === this.place()), site = place?.projectId ?? this.site(), items = this.lines().map(l => l.itemId).filter(Boolean);
      return this.kind() === 'WORK' && this.team() && site && items.length ? [site, this.team(), ...items].join(' ') : '';
    });
    toObservable(asked).pipe(switchMap(a => {
      const [site, team, ...items] = a.split(' ');
      return a ? this.api.said(site, team, items).pipe(catchError(() => of([]))) : of([]);             // only words: the exit works without them
    }), takeUntilDestroyed()).subscribe(s => this.said.set(s));
  }

  /** place and item: known when the form is opened from a line of the stock. */
  show(place = '', item = ''): void {
    this.id = crypto.randomUUID();
    this.kind.set('WORK');
    this.day.set(todayInTunis());
    for (const s of [this.site, this.article, this.team, this.receiver, this.cause, this.note, this.problem]) s.set('');
    this.lines.set([{ itemId: item, quantity: '' }]);
    this.files.set([]);
    this.dirty.set(false);
    this.start.set(null);
    this.open.set(true);
    this.api.places().pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => {
        this.places.set(r.places);
        this.sites.set(r.projects);
        // The store asked, else the one used last on this device, else the only store of a chantier.
        const last = localStorage.getItem(LAST_PLACE), ofSites = r.places.filter(p => p.projectId);
        this.place.set([place, last].find(id => r.places.some(p => p.id === id)) ?? (r.places.length === 1 ? r.places[0].id : ofSites.length === 1 ? ofSites[0].id : ''));
        if (r.projects.length === 1) this.site.set(r.projects[0].id);
        if (!r.places.length) this.problem.set('Aucun dépôt où vous pouvez sortir du matériel.');
        this.load();
      },
      error: () => this.failed.set(true),
    });
  }

  protected pickPlace(id: string): void { this.place.set(id); this.lines.set([{ itemId: '', quantity: '' }]); this.load(); }

  protected load(): void {
    this.request?.unsubscribe();
    this.start.set(null);
    this.failed.set(false);
    if (!this.place() || (this.central() && !this.site())) return;
    this.request = this.api.start(this.place(), this.central() ? this.site() : null).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => {
        if (!s.articles.some(a => a.id === this.article()) && this.article() !== 'ALL') this.article.set('');
        if (!s.teams.some(t => t.id === this.team())) this.team.set('');
        this.start.set(s);
      },
      error: () => this.failed.set(true),
    });
  }

  protected item(id: string) { return this.start()?.items.find(i => i.id === id); }
  protected patch(i: number, change: Partial<Line>): void { this.lines.update(all => all.map((l, x) => x === i ? { ...l, ...change } : l)); this.dirty.set(true); }
  protected add(): void { this.lines.update(all => [...all, { itemId: '', quantity: '' }]); }
  protected drop(i: number): void { this.lines.update(all => all.filter((_, x) => x !== i)); }
  protected tooMuch(l: Line): boolean { return (num(l.quantity) ?? 0) > (this.item(l.itemId)?.inStock ?? 0); }

  /** The sentence that says what is missing, or ''. */
  private missing(): string {
    const lines = this.lines();
    for (const l of lines) {
      const name = this.item(l.itemId)?.name, n = num(l.quantity);
      if (!name) return 'Choisissez le matériel.';
      if (n == null || Number.isNaN(n) || n <= 0) return `« ${name} » : écrivez la quantité.`;
      if (this.tooMuch(l)) return `« ${name} » : il reste ${qty(this.item(l.itemId)!.inStock)} ${this.item(l.itemId)!.unit} dans ce dépôt.`;
    }
    if (new Set(lines.map(l => l.itemId)).size < lines.length) return 'Un matériel est écrit deux fois. Gardez une seule ligne.';
    if (this.kind() === 'WORK' && !this.article()) return 'Dites pour quel article, ou choisissez « Tout le chantier ».';
    if (this.kind() === 'WORK' && !this.team() && this.receiver().trim().length < 2) return 'Écrivez qui a pris le matériel.';
    if (this.kind() === 'LOSS' && !this.cause()) return 'Choisissez la cause de la perte.';
    if (this.kind() === 'LOSS' && !this.files().length) return 'Ajoutez une photo de la perte.';
    return '';
  }

  /** On a phone the sentence is under the fold: it is brought into view. */
  private say(problem: string): void {
    this.problem.set(problem);
    if (problem) afterNextRender(() => this.alert()?.nativeElement.scrollIntoView({ block: 'nearest' }), { injector: this.injector });
  }

  protected save(): void {
    const problem = this.missing(), loss = this.kind() === 'LOSS';
    this.say(problem);
    if (problem || this.busy()) return;
    const body: NewExit = {
      id: this.id, kind: this.kind(), locationId: this.place(), projectId: this.central() ? this.site() : null, day: this.day(),
      lines: this.lines().map(l => ({ itemId: l.itemId, quantity: num(l.quantity)! })), articleId: this.article() && this.article() !== 'ALL' ? this.article() : null, wholeSite: this.article() === 'ALL',
      partyId: loss ? null : this.team() || null, receiver: loss || this.team() ? null : this.receiver().trim(), causeId: loss ? this.cause() : null, note: this.note().trim() || null,
    };
    this.busy.set(true);
    this.api.save(body, this.files()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: () => {
        try { localStorage.setItem(LAST_PLACE, this.place()); } catch { /* only a comfort */ }
        this.busy.set(false);
        this.dirty.set(false);
        this.open.set(false);
        this.saved.emit();
      },
      error: e => { this.busy.set(false); this.say(serverMessage(e, 'La sortie n\'est pas enregistrée. Réessayez : elle ne sera pas comptée deux fois.')); },
    });
  }
}

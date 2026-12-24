import { HttpErrorResponse } from '@angular/common/http';
import { ChangeDetectionStrategy, Component, DestroyRef, computed, inject, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription } from 'rxjs';
import { Choice } from '@app/core/models/site-entry.model';
import { serverMessage } from '@app/core/services/bank.service';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { dateText } from '@app/shared/forms/date-text';
import { FieldComponent } from '@app/shared/forms/field.component';
import { compressImage } from '@app/shared/image-compress';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { DayConditionsComponent } from './day-conditions.component';
import { DayRowsComponent } from './day-rows.component';
import { DayStart, NewDay, SiteDayApi } from './site-day.api';
import { DraftRow, DraftWork, copiedConditions, linesOf, mainArticle, num, qty, rowsOf, rowsProblem, todayInTunis } from './site-day-words';

const MAX_FILES = 5;
/** On this phone: the chantier of the last sheet is proposed first. */
const LAST_SITE = 'hydra.fiche.chantier';

/**
 * T59 « Fiche du jour » (docs/modules/field/feuille-du-jour.md): one minute on a phone. The article of the day once, then who worked, which machines, what was done.
 * « Reprendre » copies the people and the machines of the last sheet, never a quantity. Without network the sheet stays on the phone.
 */
@Component({
  selector: 'app-day-form',
  imports: [ButtonComponent, DateInputComponent, DayConditionsComponent, DayRowsComponent, FieldComponent, IconComponent, PanelComponent],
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
          <div class="two">
            <hydra-field label="Chantier" for="day-site">
              <select id="day-site" class="hy-input" [disabled]="!!version()" (change)="pickSite($any($event.target).value)">
                @if (!site()) { <option value="">Choisir…</option> }
                @for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === site()">{{ s.label }}</option> }
              </select>
            </hydra-field>
            <hydra-field label="Jour" for="day-day"><hydra-date-input inputId="day-day" [value]="day()" [disabled]="!!version()" (valueChange)="pickDay($event)" /></hydra-field>
          </div>
          @if (start(); as s) {
            @if (locked()) {
              <p class="wait"><hydra-icon name="info" /> {{ s.today!.day.authorName }} a déjà écrit la fiche de ce jour. Seule cette personne, ou qui vérifie les saisies, peut la changer.</p>
              <div><hydra-button icon="read" label="Voir la journée" [link]="'/fiches/' + site() + '/' + day()" /></div>
            } @else {
              @if (s.before && !s.today && !people().length && !machines().length) {
                <div><hydra-button icon="redo" [label]="'Reprendre l\\'équipe du ' + date(s.before.day.day)" (press)="copy()" /></div>
              }
              @if (s.articles.length) {
                <hydra-field label="Article du jour" for="day-article" [optional]="true" help="Le travail principal. Une ligne peut avoir un autre article.">
                  <select id="day-article" class="hy-input" (change)="main.set($any($event.target).value); dirty.set(true)">
                    <option value="">Tout le chantier</option>
                    @for (a of s.articles; track a.key) { <option [value]="a.key" [selected]="a.key === main()">{{ a.label }}</option> }
                  </select>
                </hydra-field>
              }
              <app-day-rows id="day-people" [names]="names('PEOPLE')" [articles]="s.articles" [teams]="s.teams ?? []" [main]="main()" [(rows)]="people" />
              <app-day-rows id="day-machines" [machine]="true" [names]="names('MACHINE')" [articles]="s.articles" [teams]="s.teams ?? []" [main]="main()" [(rows)]="machines" />
              @if (s.conditions?.length) { <app-day-conditions [offered]="s.conditions!" [(chosen)]="conditions" (chosenChange)="dirty.set(true)" /> }
              @if (s.articles.length) {
                <section>
                  <h3>Quantité faite</h3>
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
                    </div>
                  }
                  <div><hydra-button kind="quiet" icon="add" label="Un autre article fait" (press)="addWork('')" /></div>
                </section>
              }
              <section>
                <h3>Photos <small>{{ files().length }}/{{ max }}</small></h3>
                <div class="pick">
                  <label><input type="file" accept="image/*" capture="environment" (change)="pick($event)" /><hydra-icon name="photo" /> Prendre une photo</label>
                  <label><input type="file" accept="image/jpeg,image/png,image/webp" multiple (change)="pick($event)" /><hydra-icon name="upload" /> Choisir</label>
                </div>
                @for (f of files(); track f.name + $index; let i = $index) {
                  <p class="file"><span>{{ f.name }}</span><hydra-button kind="quiet" icon="close" label="Retirer" (press)="dropFile(i)" /></p>
                }
              </section>
              <hydra-field label="Note" for="day-note" [optional]="true">
                <textarea #n id="day-note" class="hy-input" rows="2" maxlength="1000" [value]="note()" (input)="note.set(n.value)"></textarea>
              </hydra-field>
            }
          } @else if (failed()) {
            <p class="bad" role="alert"><hydra-icon name="late" /> Impossible de lire ce chantier. <button type="button" class="again" (click)="load()">Réessayer</button></p>
          } @else if (site() && day()) { <p role="status">Chargement…</p> }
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
    .work small { grid-column: 1 / -1; }
    .pick { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .pick label { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-4); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r);
      font-weight: 600; cursor: pointer; }
    .pick label:focus-within { outline: 3px solid var(--hy-focus); }
    .pick input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .file { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-2); }
    .file span { min-width: 0; overflow-wrap: anywhere; }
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
  protected readonly works = signal<DraftWork[]>([]);
  protected readonly conditions = signal<readonly string[]>([]);
  protected readonly note = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly dirty = signal(false);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly said = signal<string[] | null>(null);
  /** The sheet of this day exists and this person changes it. */
  protected readonly version = computed(() => this.start()?.today && !this.locked() ? String(this.start()!.today!.day.version) : '');
  protected readonly locked = computed(() => this.start()?.today?.day.canChange === false);
  protected readonly date = dateText;
  protected readonly num = qty;

  show(sites: readonly Choice[], site = '', day = todayInTunis()): void {
    this.sites.set(sites);
    const last = localStorage.getItem(LAST_SITE);
    this.site.set(site || (sites.length === 1 ? sites[0].id : sites.some(s => s.id === last) ? last! : ''));
    this.day.set(day);
    this.files.set([]);
    this.said.set(null);
    this.problem.set('');
    this.open.set(true);
    this.load();
  }

  protected pickSite(id: string): void { this.site.set(id); this.load(); }
  protected pickDay(day: string): void { this.day.set(day); this.load(); }

  protected load(): void {
    this.request?.unsubscribe();
    this.start.set(null);
    this.failed.set(false);
    if (!this.site() || !this.day()) return;
    this.request = this.api.start(this.site(), this.day()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => this.fill(s),
      error: () => this.failed.set(true),
    });
  }

  private fill(s: DayStart): void {
    const offered = new Set(s.articles.map(a => a.key)), teams = new Set((s.teams ?? []).map(t => t.id));
    this.sheetId = s.today?.day.id ?? crypto.randomUUID();
    this.main.set(mainArticle(s.today ?? s.before, offered));
    this.people.set(s.today ? rowsOf(s.today, 'PEOPLE', this.main(), offered, teams) : []);
    this.machines.set(s.today ? rowsOf(s.today, 'MACHINE', this.main(), offered, teams) : []);
    this.conditions.set((s.today?.conditions ?? []).map(c => c.id));
    this.note.set(s.today?.day.note ?? '');
    this.works.set([]);
    if (!s.today?.works.length) this.addWork('');
    this.start.set(s);
    this.dirty.set(false);
  }

  /** FJ3: people and machines of the last sheet. The person changes only what is different today. */
  protected copy(): void {
    const s = this.start()!, offered = new Set(s.articles.map(a => a.key)), teams = new Set((s.teams ?? []).map(t => t.id));
    this.people.set(rowsOf(s.before!, 'PEOPLE', this.main(), offered, teams));
    this.machines.set(rowsOf(s.before!, 'MACHINE', this.main(), offered, teams).map(r => ({ ...r, idle: '', fuel: '', hours: num(r.hours) === 0 ? '8' : r.hours })));
    this.conditions.set(copiedConditions(s.before!, new Set((s.conditions ?? []).map(c => c.id))));
    this.dirty.set(true);
  }

  protected names(kind: 'PEOPLE' | 'MACHINE'): string[] { return (this.start()?.resources ?? []).filter(r => r.kind === kind).map(r => r.name); }
  /** Until another one is chosen, the quantity is the one of the article of the day. */
  protected articleOf(w: DraftWork): string { return w.article || (w === this.works()[0] ? this.main() : ''); }
  protected unit(key: string): string { return this.start()?.articles.find(a => a.key === key)?.unit ?? ''; }
  protected progress(key: string): string {
    const a = this.start()?.articles.find(x => x.key === key);
    return a ? `Déjà accepté : ${qty(a.done)}${a.market == null ? '' : ` sur ${qty(a.market)}`} ${a.unit ?? ''}` : '';
  }
  protected addWork(article: string): void { this.works.update(w => [...w, { id: crypto.randomUUID(), article, quantity: '' }]); }
  protected patchWork(i: number, change: Partial<DraftWork>): void { this.works.update(all => all.map((w, x) => x === i ? { ...w, ...change } : w)); this.dirty.set(true); }

  protected async pick(e: Event): Promise<void> {
    const box = e.target as HTMLInputElement, chosen = Array.from(box.files ?? []).filter(f => f.type.startsWith('image/')).slice(0, MAX_FILES - this.files().length);
    box.value = '';
    const ready = await Promise.all(chosen.map(f => compressImage(f).catch(() => f)));
    this.files.update(all => [...all, ...ready].slice(0, MAX_FILES));
    this.dirty.set(true);
  }
  protected dropFile(i: number): void { this.files.update(all => all.filter((_, x) => x !== i)); }

  /** What to send, or the sentence that says what is missing. */
  private body(): NewDay | string {
    const wrong = rowsProblem(this.people(), false) || rowsProblem(this.machines(), true);
    if (wrong) return wrong;
    const done = this.works().filter(w => w.quantity.trim());
    for (const w of done) {
      const q = num(w.quantity);
      if (q == null || Number.isNaN(q) || q <= 0) return 'Une quantité faite n\'est pas un nombre.';
      if (!this.articleOf(w)) return 'Choisissez l\'article de la quantité faite.';
    }
    const lines = [...linesOf(this.people(), 'PEOPLE', this.main()), ...linesOf(this.machines(), 'MACHINE', this.main())];
    if (!lines.length && !done.length && !this.note().trim() && !this.files().length) return 'Ajoutez au moins une équipe, un engin, une quantité, une photo ou une note.';
    const today = this.start()?.today;
    return { id: this.sheetId, projectId: this.site(), day: this.day(), note: this.note().trim() || null, version: today ? today.day.version : null, lines, conditions: [...this.conditions()],
      works: done.map(w => ({ id: w.id, articleId: this.articleOf(w), quantity: num(w.quantity)!, uom: this.unit(this.articleOf(w)) || null })) };
  }

  protected save(): void {
    const body = this.body();
    if (typeof body === 'string') { this.problem.set(body); return; }
    this.problem.set('');
    this.busy.set(true);
    this.api.save(body, this.files()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: r => { this.busy.set(false); this.dirty.set(false); this.said.set(r.said); localStorage.setItem(LAST_SITE, body.projectId); this.saved.emit(); },
      error: (e: unknown) => {
        this.busy.set(false);
        if (e instanceof HttpErrorResponse && e.status === 0) {
          this.api.keep({ projectName: this.sites().find(s => s.id === body.projectId)?.label ?? '', sheet: body });
          this.problem.set('Pas de réseau. La fiche est gardée sur ce téléphone : envoyez-la quand le réseau revient.' + (this.files().length ? ' Les photos ne sont pas gardées : laissez cette page ouverte, ou reprenez-les.' : ''));
        } else this.problem.set(serverMessage(e, 'La fiche n\'est pas enregistrée. Réessayez.'));
      },
    });
  }
}

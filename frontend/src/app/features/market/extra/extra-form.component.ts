import { ChangeDetectionStrategy, Component, DestroyRef, ElementRef, Injector, afterNextRender, inject, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Subscription } from 'rxjs';
import { serverMessage } from '@app/core/services/bank.service';
import { num, qty, todayInTunis } from '@app/features/field/site-day-words';
import { DateInputComponent } from '@app/shared/forms/date-input.component';
import { FieldComponent } from '@app/shared/forms/field.component';
import { compressImage } from '@app/shared/image-compress';
import { ButtonComponent } from '@app/shared/ui/button.component';
import { IconComponent } from '@app/shared/ui/icon.component';
import { PanelComponent } from '@app/shared/ui/panel.component';
import { Extra, ExtraApi, ExtraChoice, ExtraStart, NewExtra } from './extra.api';

const MAX_FILES = 5, LAST_SITE = 'hydra.travail-en-plus.chantier';

/** T122 (TP1 to TP4) « Travail en plus »: what was done that is not in the contract, who asked for it, and the photo. No price here: the office gives it. */
@Component({
  selector: 'app-extra-form',
  imports: [ButtonComponent, DateInputComponent, FieldComponent, IconComponent, PanelComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <hydra-panel [title]="old() ? 'Corriger le travail en plus' : 'Travail en plus'" [(open)]="open" [dirty]="dirty()">
      <div class="form" (input)="dirty.set(true)">
        <div class="two">
          <hydra-field label="Chantier" for="ex-site">
            @if (old(); as o) { <input id="ex-site" class="hy-input" [value]="o.projectName" disabled /> } @else {
              <select id="ex-site" class="hy-input" (change)="site.set($any($event.target).value); load()">
                @if (!site()) { <option value="">Choisir…</option> }
                @for (s of sites(); track s.id) { <option [value]="s.id" [selected]="s.id === site()">{{ s.label }}</option> }
              </select> }
          </hydra-field>
          <hydra-field label="Jour du travail" for="ex-day"><hydra-date-input inputId="ex-day" [value]="day()" (valueChange)="day.set($event)" /></hydra-field>
        </div>
        @if (start(); as s) {
          @if (!old()) {
            <section>
              <h3>Photo <small>{{ needPhoto() ? 'obligatoire : demain le travail sera peut-être caché' : 'facultative' }}</small></h3>
              <div class="pick">
                <label><input type="file" accept="image/*" capture="environment" (change)="pick($event)" /><hydra-icon name="photo" /> Prendre une photo</label>
                <label><input type="file" accept="image/jpeg,image/png,image/webp,application/pdf" multiple (change)="pick($event)" /><hydra-icon name="upload" /> Choisir</label>
              </div>
              @for (f of files(); track f.name + $index; let i = $index) {
                <p class="file"><span>{{ f.name }}</span><hydra-button kind="quiet" icon="close" label="Retirer" (press)="dropFile(i)" /></p>
              }
            </section>
          }
          <hydra-field label="Quel travail" for="ex-what"><input #w id="ex-what" class="hy-input" maxlength="300" placeholder="Ex. : casser un ancien regard sous la route" [value]="what()" (input)="what.set(w.value)" /></hydra-field>
          <hydra-field label="Pourquoi il n'était pas prévu" for="ex-cause">
            <select id="ex-cause" class="hy-input" (change)="cause.set($any($event.target).value); dirty.set(true)">
              <option value="" [selected]="!cause()">Choisir…</option>
              @for (c of s.causes; track c.id) { <option [value]="c.id" [selected]="cause() === c.id">{{ c.label }}</option> }
            </select>
          </hydra-field>
          <hydra-field label="Article du bordereau" for="ex-article" help="Le même travail existe dans le bordereau ? Choisissez-le : son prix sera repris.">
            <select id="ex-article" class="hy-input" (change)="pickArticle($any($event.target).value)">
              <option value="" [selected]="!article()">Pas dans le bordereau</option>
              @for (a of s.articles; track a.id) { <option [value]="a.id" [selected]="article() === a.id">{{ a.label }}</option> }
            </select>
          </hydra-field>
          <div class="two">
            <hydra-field label="Quantité" for="ex-qty"><input #q id="ex-qty" class="hy-input num" inputmode="decimal" placeholder="0" [value]="quantity()" (input)="quantity.set(q.value)" /></hydra-field>
            <hydra-field label="Unité" for="ex-unit"><input #u id="ex-unit" class="hy-input" maxlength="20" list="ex-units" autocomplete="off" placeholder="ML, M3, heure…" [value]="unit()" (input)="unit.set(u.value)" /></hydra-field>
          </div>
          <datalist id="ex-units">@for (x of units; track x) { <option [value]="x"></option> }</datalist>
          <hydra-field label="Demandé par" for="ex-by" [optional]="true" help="Le nom de la personne du client. Vide : personne ne l'a demandé, vous l'avez trouvé sur place.">
            <input #b id="ex-by" class="hy-input" maxlength="80" list="ex-askers" autocomplete="off" [value]="askedBy()" (input)="askedBy.set(b.value)" />
          </hydra-field>
          <datalist id="ex-askers">@for (r of s.askers; track r) { <option [value]="r"></option> }</datalist>
          <hydra-field label="N° de l'ordre écrit" for="ex-order" [optional]="true" help="Ordre de service, PV, e-mail. Pas encore reçu ? Vous l'ajouterez après."><input #o id="ex-order" class="hy-input" maxlength="80" [value]="orderRef()" (input)="orderRef.set(o.value)" /></hydra-field>
          <hydra-field label="Lieu" for="ex-place" [optional]="true"><input #p id="ex-place" class="hy-input" maxlength="120" placeholder="Rue, point kilométrique…" [value]="place()" (input)="place.set(p.value)" /></hydra-field>
          @if (s.teams.length) {
            <hydra-field label="Fait par" for="ex-team">
              <select id="ex-team" class="hy-input" (change)="team.set($any($event.target).value); dirty.set(true)">
                <option value="">Notre équipe</option>
                @for (t of s.teams; track t.id) { <option [value]="t.id" [selected]="team() === t.id">{{ t.label }}</option> }
              </select>
            </hydra-field>
          }
          <hydra-field label="Note" for="ex-note" [optional]="true"><input #n id="ex-note" class="hy-input" maxlength="500" [value]="note()" (input)="note.set(n.value)" /></hydra-field>
        } @else if (failed()) { <p class="bad" role="alert"><hydra-icon name="late" /> Impossible de lire ce chantier. <hydra-button kind="quiet" icon="redo" label="Réessayer" (press)="load()" /></p> }
        @if (problem()) { <p #alert class="bad" role="alert"><hydra-icon name="refused" /> {{ problem() }}</p> }
      </div>
      @if (start()) {
        <div foot class="acts">
          <hydra-button [kind]="twin() ? 'plain' : 'main'" icon="ok" label="Enregistrer" [busy]="busy()" (press)="save(false)" />
          @if (twin()) { <hydra-button kind="main" icon="approve" label="C'est un autre travail" [busy]="busy()" (press)="save(true)" /> }
        </div>
      }
    </hydra-panel>
  `,
  styles: `
    .form, section { display: grid; gap: var(--hy-3); }
    .form { gap: var(--hy-4); }
    h3, p { margin: 0; }
    h3 { font-size: var(--hy-text); }
    small { color: var(--hy-ink-2); font-size: var(--hy-text-s); font-weight: 500; }
    select { width: 100%; min-width: 0; text-overflow: ellipsis; }
    .two { display: grid; grid-template-columns: 1fr 1fr; gap: var(--hy-3); align-items: start; }
    .num { text-align: end; }
    .pick, .acts { display: flex; flex-wrap: wrap; gap: var(--hy-2); }
    .pick label { display: inline-flex; align-items: center; gap: var(--hy-2); min-height: var(--hy-touch); padding: 0 var(--hy-3); border: 1px solid var(--hy-field-line); border-radius: var(--hy-r); background: var(--hy-surface);
      font-weight: 600; cursor: pointer; }
    .pick label:focus-within { outline: 3px solid var(--hy-focus); outline-offset: 1px; }
    .pick input { position: absolute; width: 1px; height: 1px; overflow: hidden; clip-path: inset(50%); }
    .file { display: flex; align-items: center; justify-content: space-between; gap: var(--hy-2); }
    .file span { min-width: 0; overflow-wrap: anywhere; }
    .bad { display: flex; gap: var(--hy-2); align-items: flex-start; color: var(--hy-bad); font-weight: 600; }
  `,
})
export class ExtraFormComponent {
  readonly saved = output<Extra>();
  private readonly api = inject(ExtraApi);
  private readonly gone = inject(DestroyRef);
  private readonly injector = inject(Injector);
  private readonly alert = viewChild<ElementRef<HTMLElement>>('alert');
  private request: Subscription | null = null;
  private id = '';

  protected readonly units = ['ML', 'M2', 'M3', 'U', 'KG', 'heure', 'jour', 'forfait'];
  protected readonly open = signal(false);
  protected readonly dirty = signal(false);
  protected readonly old = signal<Extra | null>(null);
  protected readonly sites = signal<ExtraChoice[]>([]);
  protected readonly needPhoto = signal(true);
  protected readonly site = signal('');
  protected readonly day = signal('');
  protected readonly start = signal<ExtraStart | null>(null);
  protected readonly failed = signal(false);
  protected readonly what = signal('');
  protected readonly cause = signal('');
  protected readonly article = signal('');
  protected readonly quantity = signal('');
  protected readonly unit = signal('');
  protected readonly askedBy = signal('');
  protected readonly orderRef = signal('');
  protected readonly place = signal('');
  protected readonly team = signal('');
  protected readonly note = signal('');
  protected readonly files = signal<File[]>([]);
  protected readonly busy = signal(false);
  protected readonly problem = signal('');
  protected readonly twin = signal(false);

  /** site and day: known when the form is opened from the sheet of a day. */
  show(sites: ExtraChoice[], needPhoto: boolean, site = '', day = ''): void {
    let last = '';
    try { last = localStorage.getItem(LAST_SITE) ?? ''; } catch { /* only a comfort */ }
    this.sites.set(sites);
    this.needPhoto.set(needPhoto);
    this.fill(null);
    this.site.set([site, last].find(id => sites.some(s => s.id === id)) ?? (sites.length === 1 ? sites[0].id : ''));
    if (day) this.day.set(day);
    this.load();
  }

  edit(e: Extra): void { this.fill(e); this.site.set(e.projectId); this.load(); }

  private fill(e: Extra | null): void {
    this.id = e?.id ?? crypto.randomUUID();
    this.old.set(e);
    this.day.set(e?.day ?? todayInTunis());
    this.what.set(e?.what ?? '');
    this.cause.set(e?.causeId ?? '');
    this.article.set(e?.articleId ?? '');
    this.quantity.set(e ? qty(e.quantity) : '');
    this.unit.set(e?.unit ?? '');
    this.askedBy.set(e?.askedBy ?? '');
    this.orderRef.set(e?.orderRef ?? '');
    this.place.set(e?.place ?? '');
    this.team.set(e?.partyId ?? '');
    this.note.set(e?.note ?? '');
    this.files.set([]);
    this.problem.set('');
    this.twin.set(false);
    this.dirty.set(false);
    this.open.set(true);
  }

  protected load(): void {
    this.request?.unsubscribe();
    this.start.set(null);
    this.failed.set(false);
    if (!this.site()) return;
    this.request = this.api.start(this.site()).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: s => {
        if (!s.articles.some(a => a.id === this.article())) this.article.set('');
        if (!s.teams.some(t => t.id === this.team())) this.team.set('');
        this.start.set(s);
      },
      error: () => this.failed.set(true),
    });
  }

  /** The unit of the article: with another unit its price could not be used. */
  protected pickArticle(id: string): void {
    this.article.set(id);
    const unit = this.start()?.articles.find(a => a.id === id)?.unit;
    if (unit) this.unit.set(unit);
    this.dirty.set(true);
  }

  protected async pick(e: Event): Promise<void> {
    const box = e.target as HTMLInputElement, chosen = Array.from(box.files ?? []).slice(0, MAX_FILES - this.files().length);
    box.value = '';
    const ready = await Promise.all(chosen.map(f => f.type.startsWith('image/') ? compressImage(f).catch(() => f) : f));
    this.files.update(all => [...all, ...ready].slice(0, MAX_FILES));
    this.dirty.set(true);
  }
  protected dropFile(i: number): void { this.files.update(all => all.filter((_, x) => x !== i)); }

  /** The sentence that says what is missing, or ''. */
  private missing(): string {
    const n = num(this.quantity());
    if (!this.day()) return 'Dites le jour du travail.';
    if (this.day() > todayInTunis()) return 'Le jour du travail est dans le futur.';
    if (!this.old() && this.needPhoto() && !this.files().length) return 'Ajoutez une photo du travail.';
    if (this.what().trim().length < 3) return 'Dites quel travail, en quelques mots.';
    if (!this.cause()) return 'Choisissez pourquoi ce travail n\'était pas prévu.';
    if (n == null || Number.isNaN(n) || n <= 0) return 'Écrivez la quantité.';
    if (!this.unit().trim()) return 'Écrivez l\'unité : ML, M3, heure…';
    return '';
  }

  /** On a phone the sentence is under the fold: it is brought into view. */
  private say(problem: string): void {
    this.problem.set(problem);
    if (problem) afterNextRender(() => this.alert()?.nativeElement.scrollIntoView({ block: 'nearest' }), { injector: this.injector });
  }

  protected save(sure: boolean): void {
    const problem = this.missing(), text = (s: string) => s.trim() || null;
    this.twin.set(false);
    this.say(problem);
    if (problem || this.busy()) return;
    const body: NewExtra = {
      id: this.id, projectId: this.site(), day: this.day(), causeId: this.cause(), what: this.what().trim(), place: text(this.place()), articleId: this.article() || null, quantity: num(this.quantity())!, unit: this.unit().trim(),
      askedBy: text(this.askedBy()), orderRef: text(this.orderRef()), partyId: this.team() || null, note: text(this.note()), sure, version: this.old()?.version ?? 0,
    };
    this.busy.set(true);
    (this.old() ? this.api.change(body) : this.api.create(body, this.files())).pipe(takeUntilDestroyed(this.gone)).subscribe({
      next: e => {
        try { localStorage.setItem(LAST_SITE, this.site()); } catch { /* only a comfort */ }
        this.busy.set(false);
        this.dirty.set(false);
        this.open.set(false);
        this.saved.emit(e);
      },
      error: err => {
        this.busy.set(false);
        this.twin.set(err?.error?.code === 'EXTRA_TWIN');
        this.say(serverMessage(err, 'Le travail n\'est pas enregistré. Réessayez : il ne sera pas compté deux fois.'));
      },
    });
  }
}
